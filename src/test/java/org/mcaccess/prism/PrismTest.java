package org.mcaccess.prism;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PrismTest {

    @Test
    void testIsAvailable() {
        assertThat(Prism.isAvailable()).isTrue();
    }

    @Test
    void testGetErrorString() {
        assertThat(Prism.getErrorString(PrismError.OK)).isNotBlank();
        assertThat(Prism.getErrorString(PrismError.NOT_INITIALIZED)).isNotBlank();
        assertThat(Prism.getErrorString(0)).isEqualTo(PrismError.OK.getMessage());
        assertThat(Prism.getErrorString(1)).isEqualTo(PrismError.NOT_INITIALIZED.getMessage());
    }

    @Test
    void testContextLifecycleAndQueries() {
        try (Context ctx = new Context()) {
            assertThat(ctx.isClosed()).isFalse();

            int backendsCount = ctx.getBackendsCount();
            List<BackendId> backends = ctx.getBackends();
            List<BackendInfo> infos = ctx.getBackendInfos();
            assertThat(backends).hasSize(backendsCount);
            assertThat(infos).hasSize(backendsCount);

            for (int i = 0; i < backendsCount; i++) {
                BackendId id = ctx.getIdOf(i);
                assertThat(id).isEqualTo(backends.get(i));
                assertThat(id.isValid()).isTrue();
                String name = ctx.getNameOf(id);
                assertThat(name).isNotBlank();
                assertThat(ctx.findNameOf(id)).contains(name);
                assertThat(ctx.findIdOf(name)).contains(id);
                assertThat(ctx.getIdOf(name)).isEqualTo(id);
                int priority = ctx.getPriorityOf(id);
                assertThat(priority).isGreaterThanOrEqualTo(0);
                assertThat(ctx.findPriorityOf(id)).hasValue(priority);
                assertThat(ctx.exists(id)).isTrue();
                assertThat(infos.get(i)).isEqualTo(new BackendInfo(id, name, priority));
            }

            BackendId nonexistent = BackendId.of(0x1122334455667788L);
            assertThat(ctx.exists(nonexistent)).isFalse();
            assertThat(ctx.isBackendAvailable(nonexistent)).isFalse();
            assertThat(ctx.findNameOf(nonexistent)).isEmpty();
            assertThat(ctx.findPriorityOf(nonexistent)).isEmpty();
            assertThatThrownBy(() -> ctx.getNameOf(nonexistent))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> ctx.getPriorityOf(nonexistent))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> ctx.create(nonexistent))
                    .isInstanceOf(PrismException.InvalidParam.class);
            assertThatThrownBy(() -> ctx.acquire(nonexistent))
                    .isInstanceOf(PrismException.InvalidParam.class);
        }
    }

    @Test
    void testBackendsOutliveClosingContext() {
        Backend backend;
        try (Context ctx = new Context()) {
            assertThat(ctx.isBackendAvailable(BackendId.NO_SPEECH)).isTrue();
            backend = ctx.create(BackendId.NO_SPEECH);
            assertThat(backend.isClosed()).isFalse();
        }
        // Prism guarantees backends are owned independently of the Context that created them.
        try (backend) {
            assertThat(backend.isClosed()).isFalse();
            assertThat(backend.getName()).isEqualTo("No Speech");
            backend.speak("Still usable after Context.close()");
            backend.stop();
        }
        assertThat(backend.isClosed()).isTrue();
    }

    @Test
    void testBackendAcquireAndCreate() {
        try (Context ctx = new Context()) {
            boolean testedAtLeastOne = false;
            boolean hasAutoSelectableBackend = false;
            for (BackendId id : ctx.getBackends()) {
                Backend backend;
                try {
                    backend = ctx.create(id);
                } catch (PrismException ignored) {
                    // System backends may fail to initialize on headless runners (e.g. UIA
                    // returns InvalidParam without a process window; SAPI may return NoVoices).
                    continue;
                }
                try (backend) {
                    assertThat(backend.getName()).isNotBlank();
                    BackendFeatures features = backend.getFeatures();
                    assertThat(features).isNotNull();

                    if (features.supportsGetVolume()) {
                        float volume = backend.getVolume();
                        assertThat(volume).isBetween(0.0f, 1.0f);
                    }

                    if (features.supportsCountVoices()) {
                        int voicesCount = backend.getVoicesCount();
                        assertThat(voicesCount).isGreaterThanOrEqualTo(0);
                        if (voicesCount > 0 && features.supportsGetVoiceName() && features.supportsGetVoiceLanguage()) {
                            List<Voice> voices = backend.getVoices();
                            assertThat(voices).hasSize(voicesCount);
                            assertThat(backend.findVoice(voices.getFirst().name())).contains(voices.getFirst());
                            if (!voices.getFirst().language().isEmpty()) {
                                assertThat(backend.findVoiceByLanguage(voices.getFirst().language())).isPresent();
                            }
                        }
                    }
                    testedAtLeastOne = true;
                    if (!features.requiresExplicitSelection()) {
                        hasAutoSelectableBackend = true;
                        break;
                    }
                }
            }

            assertThat(testedAtLeastOne).isTrue();
            if (hasAutoSelectableBackend) {
                try (Backend best = ctx.createBest()) {
                    assertThat(best.getName()).isNotBlank();
                }
            } else {
                assertThatThrownBy(ctx::createBest)
                        .isInstanceOf(PrismException.BackendNotAvailable.class);
            }
        }
    }

    @Test
    void testSpeakToMemoryIfSupported() {
        try (Context ctx = new Context()) {
            boolean tested = false;
            for (BackendId id : ctx.getBackends()) {
                Backend backend;
                try {
                    backend = ctx.create(id);
                } catch (PrismException ignored) {
                    // Backend unavailable or unusable in this environment
                    continue;
                }
                try (backend) {
                    BackendFeatures features = backend.getFeatures();
                    if (features.supportsSpeakToMemory()) {
                        AtomicBoolean received = new AtomicBoolean(false);
                        AtomicInteger totalSamples = new AtomicInteger(0);

                        backend.speakToMemory("Hello from Java PRISM bindings", (samples, channels, sampleRate) -> {
                            received.set(true);
                            totalSamples.addAndGet(samples.length);
                            assertThat(channels).isGreaterThan(0);
                            assertThat(sampleRate).isGreaterThan(0);
                        });

                        assertThat(received.get()).isTrue();
                        assertThat(totalSamples.get()).isGreaterThan(0);

                        AudioData buffered = backend.speakToMemory("Buffered synthesis test");
                        assertThat(buffered.samples().length).isGreaterThan(0);
                        assertThat(buffered.channels()).isGreaterThan(0);
                        assertThat(buffered.sampleRate()).isGreaterThan(0);
                        assertThat(buffered.frameCount()).isEqualTo(buffered.samples().length / buffered.channels());
                        tested = true;
                        break;
                    }
                }
            }
            // No Speech always supports speakToMemory on every platform.
            assertThat(tested).isTrue();
        }
    }

    @Test
    void testInvalidTextInputAndClosedStatePrecedence() {
        Backend backend;
        try (Context ctx = new Context()) {
            backend = ctx.create(BackendId.NO_SPEECH);
        }
        try (backend) {
            assertThatThrownBy(() -> backend.speak(""))
                    .isInstanceOf(PrismException.InvalidParam.class);
            assertThatThrownBy(() -> backend.speak("Hello\0World"))
                    .isInstanceOf(PrismException.InvalidParam.class);
            // No Speech implements voices (1 voice at index 0), so negative index yields RangeOutOfBounds.
            assertThatThrownBy(() -> backend.setVoice(-1))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);
            assertThatThrownBy(() -> backend.getVoiceName(-1))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);
        }
        // Closed backend must always fail with IllegalStateException before parameter validation.
        assertThatThrownBy(() -> backend.speak(""))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> backend.speakToMemory("text", null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> backend.findVoice(null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> backend.findVoiceByLanguage(null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> backend.setVolume(-1.0f))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> backend.setVoice(-1))
                .isInstanceOf(IllegalStateException.class);

        Context closedCtx = new Context();
        closedCtx.close();
        assertThatThrownBy(() -> closedCtx.findIdOf(null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> closedCtx.create(null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> closedCtx.acquire(null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> closedCtx.exists(null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void testVersion() {
        int rawVersion = Prism.getVersion();
        String versionString = Prism.getVersionString();
        assertThat(rawVersion).isGreaterThan(0);
        assertThat(versionString).isNotBlank();

        PrismVersion version = Prism.getPrismVersion();
        assertThat(version.encoded()).isEqualTo(rawVersion);
        assertThat(version.versionString()).isEqualTo(versionString);
        assertThat(version.toString()).isEqualTo(versionString);
        String expectedPrefix = version.major() + "." + version.minor() + "." + version.patch();
        assertThat(versionString).startsWith(expectedPrefix);
        assertThat(version).isGreaterThanOrEqualTo(new PrismVersion(0, 18, 4, "0.18.4"));
    }

    @Test
    void testNoSpeechBackendFullFeatureSurface() {
        try (Context ctx = new Context()) {
            assertThat(ctx.exists(BackendId.NO_SPEECH)).isTrue();
            try (Backend noSpeech = ctx.create(BackendId.NO_SPEECH)) {
                assertThat(noSpeech.getName()).isEqualTo("No Speech");
                BackendFeatures features = noSpeech.getFeatures();
                assertThat(features.isSupportedAtRuntime()).isTrue();
                assertThat(features.requiresExplicitSelection()).isTrue();
                assertThat(features.supportsSpeak()).isTrue();
                assertThat(features.supportsSpeakToMemory()).isTrue();
                assertThat(features.supportsBraille()).isTrue();
                assertThat(features.supportsOutput()).isTrue();
                assertThat(features.supportsPause()).isTrue();
                assertThat(features.supportsResume()).isTrue();

                // Volume, rate, pitch round-trip
                noSpeech.setVolume(0.25f);
                assertThat(noSpeech.getVolume()).isEqualTo(0.25f);
                noSpeech.setRate(0.5f);
                assertThat(noSpeech.getRate()).isEqualTo(0.5f);
                noSpeech.setPitch(0.75f);
                assertThat(noSpeech.getPitch()).isEqualTo(0.75f);

                // Braille & output
                noSpeech.braille("Braille test");
                noSpeech.output("Output test", true);
                noSpeech.stop();

                // Speaking, pause, resume, error state transitions
                assertThat(noSpeech.isSpeaking()).isFalse();
                assertThatThrownBy(noSpeech::pause).isInstanceOf(PrismException.NotSpeaking.class);
                assertThatThrownBy(noSpeech::resume).isInstanceOf(PrismException.NotPaused.class);

                noSpeech.speak("A sufficiently long utterance so No Speech remains speaking while paused and resumed", true);
                assertThat(noSpeech.isSpeaking()).isTrue();
                noSpeech.pause();
                assertThat(noSpeech.isSpeaking()).isFalse();
                assertThatThrownBy(noSpeech::pause).isInstanceOf(PrismException.AlreadyPaused.class);
                noSpeech.resume();
                assertThat(noSpeech.isSpeaking()).isTrue();
                noSpeech.stop();
                assertThat(noSpeech.isSpeaking()).isFalse();

                // Voices & audio format
                noSpeech.refreshVoices();
                assertThat(noSpeech.getVoicesCount()).isEqualTo(1);
                assertThat(noSpeech.getVoices()).containsExactly(new Voice(0, "No Speech", "und"));
                assertThat(noSpeech.getVoice()).isEqualTo(0);
                noSpeech.setVoice(0);
                assertThat(noSpeech.findVoice("speech")).contains(new Voice(0, "No Speech", "und"));
                assertThat(noSpeech.findVoiceByLanguage("und")).contains(new Voice(0, "No Speech", "und"));
                assertThat(noSpeech.getAudioFormat()).isEqualTo(new AudioFormat(1, 22050, 16));

                // Speak to memory (streaming + buffered)
                AtomicInteger streamedSamples = new AtomicInteger();
                noSpeech.speakToMemory("Streaming synthesis", (samples, channels, sampleRate) -> {
                    assertThat(channels).isEqualTo(1);
                    assertThat(sampleRate).isEqualTo(22050);
                    streamedSamples.addAndGet(samples.length);
                });
                assertThat(streamedSamples.get()).isGreaterThan(0);

                AudioData audio = noSpeech.speakToMemory("Buffered synthesis");
                assertThat(audio.channels()).isEqualTo(1);
                assertThat(audio.sampleRate()).isEqualTo(22050);
                assertThat(audio.samples().length).isGreaterThan(0);
                assertThat(audio.frameCount()).isEqualTo(audio.samples().length);
            }
        }
    }

    @Test
    void testAvailabilityAutoPower() {
        boolean supported = Context.isAutoPowerSupported();
        assertThat(supported).isIn(true, false);
    }

    @Test
    void testContextBuilderAvailabilityAndCloseFromCallbackDoesNotDeadlock() throws InterruptedException {
        // Polling options without a listener are silently ignored (matching C and Python).
        try (Context ignoredOpts = Context.builder()
                .withPollInterval(Duration.ofMillis(250))
                .withDebounceSamples(2)
                .withBackoffMax(Duration.ofSeconds(1))
                .withAutoPowerManage(false)
                .withBaselineCallback(() -> {})
                .build()) {
            assertThat(ignoredOpts.isClosed()).isFalse();
        }

        // Baseline callback runs on the Java dispatcher thread (off the C++ poll thread)
        // and may safely invoke ctx.close() without deadlocking.
        CountDownLatch readyToClose = new CountDownLatch(1);
        CountDownLatch baselineDone = new CountDownLatch(1);
        AtomicReference<String> callbackThreadName = new AtomicReference<>();
        AtomicReference<Context> ctxRef = new AtomicReference<>();
        AtomicReference<Throwable> callbackError = new AtomicReference<>();
        AtomicInteger availabilityEvents = new AtomicInteger(0);

        Context ctx = Context.builder()
                .withPollInterval(Duration.ofMillis(100))
                .withDebounceSamples(2)
                .withBackoffMax(Duration.ofMillis(500))
                .withAutoPowerManage(false)
                .withAvailabilityListener((backend, name, available) -> availabilityEvents.incrementAndGet())
                .withBaselineCallback(() -> {
                    try {
                        callbackThreadName.set(Thread.currentThread().getName());
                        if (!readyToClose.await(5, TimeUnit.SECONDS)) {
                            throw new AssertionError("Timed out waiting for test thread to publish ctx");
                        }
                        ctxRef.get().close();
                    } catch (Throwable t) {
                        callbackError.set(t);
                    } finally {
                        baselineDone.countDown();
                    }
                })
                .build();
        ctxRef.set(ctx);

        try {
            ctx.pauseAvailabilityPolling();
            ctx.resumeAvailabilityPolling();
            readyToClose.countDown();
            assertThat(baselineDone.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(callbackError.get()).isNull();
            assertThat(callbackThreadName.get()).isEqualTo("prism-availability-dispatch");
            assertThat(ctx.isClosed()).isTrue();
        } finally {
            readyToClose.countDown();
            ctx.close();
        }
    }

    @Test
    void testAcquireGetAndReferenceCountRelease() {
        try (Context ctx = new Context()) {
            assertThatThrownBy(() -> ctx.getIdOf(-1))
                    .isInstanceOf(IndexOutOfBoundsException.class);
            assertThat(ctx.findIdOf("nonexistent\0backend")).isEmpty();

            BackendId id = BackendId.NO_SPEECH;
            String name = ctx.getNameOf(id);
            assertThat(ctx.findIdOf(name)).contains(id);

            assertThat(ctx.get(id)).isEmpty();
            try (Backend acquired = ctx.acquire(id)) {
                assertThat(acquired.getName()).isEqualTo(name);
                try (Backend cached = ctx.get(id).orElseThrow()) {
                    assertThat(cached.getName()).isEqualTo(name);
                }
                assertThat(ctx.get(id)).isPresent().get().satisfies(Backend::close);
            }
            assertThat(ctx.get(id)).isEmpty();
        }
    }

    @Test
    void testParameterValidationAndCallbackExceptionSafety() {
        try (Context ctx = new Context();
             Backend backend = ctx.create(BackendId.NO_SPEECH)) {
            assertThatThrownBy(() -> backend.setVolume(-0.1f))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);
            assertThatThrownBy(() -> backend.setVolume(1.1f))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);
            assertThatThrownBy(() -> backend.setVolume(Float.NaN))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);

            assertThatThrownBy(() -> backend.setRate(-0.1f))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);
            assertThatThrownBy(() -> backend.setRate(1.1f))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);
            assertThatThrownBy(() -> backend.setRate(Float.NaN))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);

            assertThatThrownBy(() -> backend.setPitch(-0.1f))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);
            assertThatThrownBy(() -> backend.setPitch(1.1f))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);
            assertThatThrownBy(() -> backend.setPitch(Float.NaN))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);

            assertThatThrownBy(() -> backend.speakToMemory("Test exception", (samples, ch, sr) -> {
                throw new IllegalStateException("Expected callback failure");
            }))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Expected callback failure");
        }
    }

    @Test
    void testLoggingAndSystemLogger() {
        AtomicBoolean logReceived = new AtomicBoolean(false);
        LogLevel previousLevel = Prism.setLogLevel(LogLevel.DEBUG);
        LogCallback cb = (level, source, message) -> {
            if ("java-test".equals(source) && "hello prism log".equals(message) && level == LogLevel.INFO) {
                logReceived.set(true);
            }
        };
        try {
            assertThat(Prism.setLogCallback(cb)).isNull();
            assertThat(Prism.setLogCallback(cb)).isSameAs(cb);

            assertThatThrownBy(() -> Prism.log(LogLevel.NONE, "java-test", "should fail"))
                    .isInstanceOf(PrismException.InvalidParam.class);

            Prism.log(LogLevel.INFO, "java-test", "hello prism log");
            Prism.flushLog();
            assertThat(logReceived.get()).isTrue();

            assertThat(Prism.installSystemLogger()).isSameAs(cb);
            Prism.log(LogLevel.INFO, "java-test", "forwarded to System.Logger");
            Prism.flushLog();
        } finally {
            Prism.uninstallLogging();
            Prism.setLogLevel(previousLevel);
        }
    }

    @Test
    void testLogCallbackExceptionResilienceAndReentrancyGuard() {
        LogLevel previousLevel = Prism.setLogLevel(LogLevel.INFO);
        AtomicInteger delivered = new AtomicInteger();
        List<Throwable> reentrancyErrors = new CopyOnWriteArrayList<>();

        // Uninstalling when nothing is installed must be a clean no-op
        Prism.uninstallLogging();
        assertThat(Prism.setLogCallback(null)).isNull();

        try {
            Prism.setLogCallback((level, source, message) -> {
                if ("reenter".equals(source)) {
                    for (Runnable illegal : List.<Runnable>of(
                            () -> Prism.log(LogLevel.INFO, "nested", "bad"),
                            Prism::flushLog,
                            () -> Prism.setLogCallback(null),
                            Prism::uninstallLogging
                    )) {
                        try {
                            illegal.run();
                        } catch (Throwable t) {
                            reentrancyErrors.add(t);
                        }
                    }
                    return;
                }
                if ("throw".equals(source)) {
                    throw new RuntimeException("simulated callback failure");
                }
                if ("after".equals(source)) {
                    delivered.incrementAndGet();
                }
            });

            Prism.log(LogLevel.INFO, "reenter", "check reentrancy");
            Prism.log(LogLevel.INFO, "throw", "check exception isolation");
            Prism.log(LogLevel.INFO, "after", "still delivered");
            Prism.flushLog();

            assertThat(reentrancyErrors).hasSize(4)
                    .allSatisfy(t -> assertThat(t).isInstanceOf(IllegalStateException.class));
            assertThat(delivered.get()).isEqualTo(1);
        } finally {
            Prism.uninstallLogging();
            Prism.setLogLevel(previousLevel);
        }
    }

    @Test
    void testAvailabilityDispatcherCoalescingExceptionIsolationAndExecutorRecovery() throws Exception {
        // 1. Built-in dispatcher: coalescing + exception isolation
        CountDownLatch enteredFirst = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch receivedFinal = new CountDownLatch(1);
        List<String> observed = new CopyOnWriteArrayList<>();

        AvailabilityDispatcher dispatcher = new AvailabilityDispatcher(null);
        try {
            dispatcher.submitBaseline(() -> {
                throw new RuntimeException("baseline failure should not kill dispatcher");
            });
            AvailabilityListener listener = (id, name, avail) -> {
                observed.add(name + ":" + avail);
                if ("first".equals(name)) {
                    enteredFirst.countDown();
                    try {
                        releaseFirst.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    throw new RuntimeException("listener failure should not kill dispatcher");
                }
                if ("coalesced".equals(name) && !avail) {
                    receivedFinal.countDown();
                }
            };

            dispatcher.submitAvailability(listener, BackendId.of(1L), "first", true);
            assertThat(enteredFirst.await(5, TimeUnit.SECONDS)).isTrue();

            // Queue multiple transitions for the same BackendId while dispatcher is busy:
            // they must coalesce to the latest state (false).
            BackendId coalescedId = BackendId.of(2L);
            dispatcher.submitAvailability(listener, coalescedId, "coalesced", true);
            dispatcher.submitAvailability(listener, coalescedId, "coalesced", false);
            dispatcher.submitAvailability(listener, coalescedId, "coalesced", true);
            dispatcher.submitAvailability(listener, coalescedId, "coalesced", false);
            releaseFirst.countDown();

            assertThat(receivedFinal.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(observed).containsExactly("first:true", "coalesced:false");
        } finally {
            dispatcher.close();
        }

        // 2. External executor: RejectedExecutionException resets drainScheduled so later events run
        AtomicBoolean rejectNext = new AtomicBoolean(true);
        CountDownLatch recovered = new CountDownLatch(1);
        Executor flakyExecutor = command -> {
            if (rejectNext.compareAndSet(true, false)) {
                throw new RejectedExecutionException("transient rejection");
            }
            command.run();
        };

        AvailabilityDispatcher externalDispatcher = new AvailabilityDispatcher(flakyExecutor);
        try {
            AvailabilityListener listener = (id, name, avail) -> {
                if (avail) {
                    recovered.countDown();
                }
            };
            externalDispatcher.submitAvailability(listener, BackendId.of(10L), "dropped-or-queued", false);
            externalDispatcher.submitAvailability(listener, BackendId.of(10L), "recovered", true);
            assertThat(recovered.await(2, TimeUnit.SECONDS)).isTrue();
        } finally {
            externalDispatcher.close();
        }
    }

    @Test
    void testAudioDataAndAudioFormatValueSemantics() {
        AudioData a = new AudioData(new float[]{0.25f, -0.5f}, 1, 22050);
        AudioData b = new AudioData(new float[]{0.25f, -0.5f}, 1, 22050);
        AudioData c = new AudioData(new float[]{0.25f, 0.5f}, 1, 22050);

        assertThat(a).isEqualTo(b);
        assertThat(a.hashCode()).isEqualTo(b.hashCode());
        assertThat(a).isNotEqualTo(c);
        assertThat(a.toString()).contains("samplesLength=2").contains("channels=1").contains("sampleRate=22050");

        assertThatThrownBy(() -> new AudioData(new float[0], -1, 22050))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AudioData(new float[0], 1, -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AudioFormat(-1, 22050, 16))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AudioFormat(1, -1, 16))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AudioFormat(1, 22050, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void testPrismVersionValidationAndComparison() {
        PrismVersion v018 = new PrismVersion(0, 18, 4, "0.18.4");
        PrismVersion v100rc = new PrismVersion(1, 0, 0, "1.0.0-rc.1");
        PrismVersion v100 = new PrismVersion(1, 0, 0, "1.0.0");

        assertThat(v018).isLessThan(v100rc);
        assertThat(v100rc.compareTo(v100)).isZero();
        assertThat(v100rc).isNotEqualTo(v100);
        assertThat(new PrismVersion(255, 255, 255, "255.255.255").encoded()).isEqualTo(0x00FF_FFFF);

        assertThatThrownBy(() -> new PrismVersion(-1, 0, 0, "-1.0.0"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PrismVersion(256, 0, 0, "256.0.0"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PrismVersion(0, 256, 0, "0.256.0"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PrismVersion(0, 0, 256, "0.0.256"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void testContextBuilderDurationValidation() {
        Context.Builder builder = Context.builder();
        assertThatThrownBy(() -> builder.withPollInterval(Duration.ofMillis(-1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> builder.withPollInterval(Duration.ofSeconds(Long.MAX_VALUE)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> builder.withPollInterval(Duration.ofNanos(500_000)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> builder.withBackoffMax(Duration.ofNanos(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> builder.withBackoffMax(Duration.ofMillis(0x1_0000_0000L)))
                .isInstanceOf(IllegalArgumentException.class);

        // Zero and valid uint32 millisecond durations must succeed
        builder.withPollInterval(Duration.ZERO);
        builder.withBackoffMax(Duration.ofMillis(0xFFFF_FFFFL));
    }

    @Test
    void testContextCloseDoesNotDeadlockWhenCallbackInvokesContext() throws Exception {
        CountDownLatch callbackEntered = new CountDownLatch(1);
        CountDownLatch allowCallbackToQuery = new CountDownLatch(1);
        CountDownLatch callbackFinished = new CountDownLatch(1);
        AtomicReference<Context> ctxRef = new AtomicReference<>();
        AtomicReference<Throwable> queryError = new AtomicReference<>();

        Context ctx = Context.builder()
                .withPollInterval(Duration.ofMillis(50))
                .withAutoPowerManage(false)
                .withAvailabilityListener((id, name, avail) -> {})
                .withBaselineCallback(() -> {
                    callbackEntered.countDown();
                    try {
                        allowCallbackToQuery.await(2, TimeUnit.SECONDS);
                        Context c = ctxRef.get();
                        if (c != null) {
                            c.getBackendsCount();
                        }
                    } catch (Throwable t) {
                        queryError.set(t);
                    } finally {
                        callbackFinished.countDown();
                    }
                })
                .build();
        ctxRef.set(ctx);

        assertThat(callbackEntered.await(5, TimeUnit.SECONDS)).isTrue();
        Thread closer = new Thread(() -> {
            // Release the callback right as close() starts so it races into Context.getBackendsCount().
            allowCallbackToQuery.countDown();
            ctx.close();
        }, "test-context-closer");

        long startNanos = System.nanoTime();
        closer.start();
        closer.join(3_000L);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        assertThat(closer.isAlive()).isFalse();
        assertThat(callbackFinished.await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(elapsedMs).isLessThan(3_000L);
        assertThat(ctx.isClosed()).isTrue();
        // Either callback ran before close or immediately observed IllegalStateException without deadlocking.
        if (queryError.get() != null) {
            assertThat(queryError.get()).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void testAvailabilityTransitionsAndMultiThreadedExecutorOrdering() throws Exception {
        AtomicBoolean supported = new AtomicBoolean(false);
        class DynamicAvailabilityBackend implements CustomBackend {
            @Override
            public boolean isSupported() {
                return supported.get();
            }

            @Override
            public void speak(String text, boolean interrupt) {
            }
        }

        BackendId dynamicId;
        Registry registry;
        try (RegistryBuilder builder = new RegistryBuilder()) {
            dynamicId = builder.addBackend(
                    "Dynamic Availability Test",
                    10,
                    DynamicAvailabilityBackend.class,
                    BackendFeatures.of(BackendFeatures.BIT_REQUIRES_EXPLICIT_SELECTION),
                    DynamicAvailabilityBackend::new
            );
            registry = builder.freeze();
        }

        ExecutorService pool = Executors.newFixedThreadPool(4);
        List<String> events = new CopyOnWriteArrayList<>();
        AtomicInteger concurrentCallbacks = new AtomicInteger();
        AtomicBoolean overlapDetected = new AtomicBoolean(false);
        CountDownLatch baselineLatch = new CountDownLatch(1);
        CountDownLatch becameAvailable = new CountDownLatch(1);
        CountDownLatch becameUnavailable = new CountDownLatch(1);

        try (registry; Context ctx = Context.builder()
                .withRegistry(registry)
                .withPollInterval(Duration.ofMillis(25))
                .withDebounceSamples(1)
                .withAutoPowerManage(false)
                .withAvailabilityExecutor(pool)
                .withBaselineCallback(() -> {
                    if (concurrentCallbacks.incrementAndGet() > 1) {
                        overlapDetected.set(true);
                    }
                    try {
                        events.add("baseline");
                        baselineLatch.countDown();
                    } finally {
                        concurrentCallbacks.decrementAndGet();
                    }
                })
                .withAvailabilityListener((id, name, avail) -> {
                    if (!id.equals(dynamicId)) {
                        return;
                    }
                    if (concurrentCallbacks.incrementAndGet() > 1) {
                        overlapDetected.set(true);
                    }
                    try {
                        events.add("avail:" + avail);
                        if (avail) {
                            becameAvailable.countDown();
                        } else {
                            becameUnavailable.countDown();
                        }
                    } finally {
                        concurrentCallbacks.decrementAndGet();
                    }
                })
                .build()) {
            assertThat(baselineLatch.await(5, TimeUnit.SECONDS)).isTrue();
            supported.set(true);
            assertThat(becameAvailable.await(5, TimeUnit.SECONDS)).isTrue();
            supported.set(false);
            assertThat(becameUnavailable.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdown();
            assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(overlapDetected.get()).isFalse();
        assertThat(events).containsExactly("baseline", "avail:true", "avail:false");
    }
}
