package org.mcaccess.prism;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
            for (BackendId id : ctx.getBackends()) {
                try (Backend backend = ctx.create(id)) {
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
                    break;
                } catch (PrismException.BackendNotAvailable ignored) {
                    // Backend is registered but not active/installed on this system
                }
            }

            if (testedAtLeastOne) {
                try (Backend best = ctx.createBest()) {
                    assertThat(best.getName()).isNotBlank();
                }
            }
        }
    }

    @Test
    void testSpeakToMemoryIfSupported() {
        try (Context ctx = new Context()) {
            for (BackendId id : ctx.getBackends()) {
                try (Backend backend = ctx.create(id)) {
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
                        break;
                    }
                } catch (PrismException.BackendNotAvailable ignored) {
                    // Backend not installed
                }
            }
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
        assertThat(Prism.getVersion()).isGreaterThan(0);
        assertThat(Prism.getVersionString()).isEqualTo("0.18.4");

        PrismVersion version = Prism.getPrismVersion();
        assertThat(version.major()).isEqualTo(0);
        assertThat(version.minor()).isEqualTo(18);
        assertThat(version.patch()).isEqualTo(4);
        assertThat(version.versionString()).isEqualTo("0.18.4");
        assertThat(version.encoded()).isEqualTo(Prism.getVersion());
        assertThat(version.toString()).isEqualTo("0.18.4");
    }

    @Test
    void testNoSpeechBackendAndFeatureFlags() {
        try (Context ctx = new Context()) {
            assertThat(ctx.exists(BackendId.NO_SPEECH)).isTrue();
            try (Backend noSpeech = ctx.create(BackendId.NO_SPEECH)) {
                assertThat(noSpeech.getName()).isEqualTo("No Speech");
                BackendFeatures features = noSpeech.getFeatures();
                assertThat(features.isSupportedAtRuntime()).isTrue();
                assertThat(features.requiresExplicitSelection()).isTrue();
                assertThat(features.supportsSpeak()).isTrue();
                noSpeech.speak("Silent test");
                noSpeech.stop();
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
        CountDownLatch baselineDone = new CountDownLatch(1);
        AtomicReference<String> callbackThreadName = new AtomicReference<>();
        AtomicReference<Context> ctxRef = new AtomicReference<>();
        AtomicInteger availabilityEvents = new AtomicInteger(0);

        Context ctx = Context.builder()
                .withPollInterval(Duration.ofMillis(100))
                .withDebounceSamples(2)
                .withBackoffMax(Duration.ofMillis(500))
                .withAutoPowerManage(false)
                .withAvailabilityListener((backend, name, available) -> availabilityEvents.incrementAndGet())
                .withBaselineCallback(() -> {
                    callbackThreadName.set(Thread.currentThread().getName());
                    Context c = ctxRef.get();
                    if (c != null) {
                        c.close();
                    }
                    baselineDone.countDown();
                })
                .build();
        ctxRef.set(ctx);

        try {
            ctx.pauseAvailabilityPolling();
            ctx.resumeAvailabilityPolling();
            assertThat(baselineDone.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(callbackThreadName.get()).isEqualTo("prism-availability-dispatch");
            assertThat(ctx.isClosed()).isTrue();
        } finally {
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
