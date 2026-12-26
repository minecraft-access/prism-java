package org.mcaccess.prism;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PrismTest {

    @Test
    void testIsAvailable() {
        assertThat(Prism.isAvailable()).isTrue();
    }

    @Test
    void testGetErrorString() {
        String okMsg = Prism.getErrorString(0);
        assertThat(okMsg).isNotNull();

        String notInitMsg = Prism.getErrorString(1);
        assertThat(notInitMsg).isNotBlank();
    }

    @Test
    void testContextLifecycle() {
        try (Context ctx = Prism.createContext()) {
            assertThat(ctx.isClosed()).isFalse();

            int backendsCount = ctx.getBackendsCount();
            List<BackendId> backends = ctx.getBackends();
            assertThat(backends).hasSize(backendsCount);

            for (int i = 0; i < backendsCount; i++) {
                BackendId id = ctx.getIdOf(i);
                assertThat(id).isEqualTo(backends.get(i));
                assertThat(id.isValid()).isTrue();
                String name = ctx.getNameOf(id);
                assertThat(name).isNotBlank();
                assertThat(ctx.findIdOf(name)).contains(id);
                assertThat(ctx.getIdOf(name)).isEqualTo(id);
                ctx.getPriorityOf(id);
                assertThat(ctx.exists(id)).isTrue();
            }

            BackendId nonexistent = BackendId.of(0x1122334455667788L);
            assertThat(ctx.exists(nonexistent)).isFalse();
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
    void testClosingContextClosesOpenChildBackends() {
        Backend child;
        try (Context ctx = Prism.createContext()) {
            child = ctx.create(BackendId.NO_SPEECH);
            assertThat(child.isClosed()).isFalse();
        }
        assertThat(child.isClosed()).isTrue();
        assertThatThrownBy(() -> child.speak("after close"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void testBackendAcquireAndCreate() {
        try (Context ctx = Prism.createContext()) {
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
                        if (voicesCount > 0 && features.supportsGetVoiceName()) {
                            String voiceName = backend.getVoiceName(0);
                            assertThat(voiceName).isNotNull();
                        }
                        if (voicesCount > 0 && features.supportsGetVoiceLanguage()) {
                            String voiceLang = backend.getVoiceLanguage(0);
                            assertThat(voiceLang).isNotNull();
                        }
                    }
                    testedAtLeastOne = true;
                    break;
                } catch (PrismException.BackendNotAvailable ignored) {
                    // Backend is registered but not active/installed on this system
                }
            }

            // Also test createBest / acquireBest if an available backend exists
            if (testedAtLeastOne) {
                try (Backend best = ctx.createBest()) {
                    assertThat(best.getName()).isNotBlank();
                }
            }
        }
    }

    @Test
    void testSpeakToMemoryIfSupported() {
        try (Context ctx = Prism.createContext()) {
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
                        break;
                    }
                } catch (PrismException.BackendNotAvailable ignored) {
                    // Backend not installed
                }
            }
        }
    }

    @Test
    void testInvalidTextInput() {
        try (Context ctx = Prism.createContext();
             Backend backend = ctx.create(BackendId.NO_SPEECH)) {
            assertThatThrownBy(() -> backend.speak(""))
                    .isInstanceOf(PrismException.InvalidParam.class);
            assertThatThrownBy(() -> backend.speak("Hello\0World"))
                    .isInstanceOf(PrismException.InvalidParam.class);
        }
    }

    @Test
    void testVersion() {
        assertThat(Prism.getVersion()).isGreaterThan(0);
        assertThat(Prism.getVersionString()).isEqualTo("0.18.4");

        assertThat(Prism.getCompileVersionMajor()).isEqualTo(0);
        assertThat(Prism.getCompileVersionMinor()).isEqualTo(18);
        assertThat(Prism.getCompileVersionPatch()).isEqualTo(4);
        assertThat(Prism.getCompileVersionPrerelease()).isEmpty();
        assertThat(Prism.getCompileVersionBuild()).isEmpty();
        assertThat(Prism.getCompileVersionString()).isEqualTo("0.18.4");
    }

    @Test
    void testNoSpeechBackendAndFeatureFlags() {
        try (Context ctx = Prism.createContext()) {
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
        boolean supported = Prism.isAvailabilityAutoPowerSupported();
        assertThat(supported).isIn(true, false);
    }

    @Test
    void testContextBuilderAndAvailability() {
        assertThatThrownBy(() -> Prism.createContext(builder -> builder.withPollIntervalMs(250)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> Prism.createContext(builder -> builder.withBaselineCallback(() -> {})))
                .isInstanceOf(IllegalStateException.class);

        AtomicBoolean baselineCalled = new AtomicBoolean(false);
        AtomicInteger availabilityEvents = new AtomicInteger(0);

        try (Context ctx = Prism.createContext(builder -> builder
                .withPollIntervalMs(250)
                .withDebounceSamples(2)
                .withBackoffMaxMs(1000)
                .withAutoPowerManage(false)
                .withAvailabilityListener((backend, name, available) -> availabilityEvents.incrementAndGet())
                .withBaselineCallback(() -> baselineCalled.set(true)))) {

            assertThat(ctx.isClosed()).isFalse();

            ctx.pauseAvailabilityPolling();
            ctx.resumeAvailabilityPolling();
        }
    }

    @Test
    void testAcquireGetAndReferenceCountRelease() {
        try (Context ctx = Prism.createContext()) {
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
        try (Context ctx = Prism.createContext();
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

            assertThatThrownBy(() -> backend.getVoiceName(-1))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);
            assertThatThrownBy(() -> backend.getVoiceLanguage(-1))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);
            assertThatThrownBy(() -> backend.setVoice(-1))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);

            assertThatThrownBy(() -> backend.speakToMemory("Test exception", (samples, ch, sr) -> {
                throw new IllegalStateException("Expected callback failure");
            }))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Expected callback failure");
        }
    }

    @Test
    void testLogging() {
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
        } finally {
            assertThat(Prism.setLogCallback(null)).isSameAs(cb);
            Prism.setLogLevel(previousLevel);
        }
    }
}
