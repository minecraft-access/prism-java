package org.mcaccess.prism;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RegistryTest {

    public static final class MinimalSpeakBackend implements CustomBackend {
        @Override
        public void speak(String text, boolean interrupt) {
        }
    }

    static final class PackagePrivateBackend implements CustomBackend {
        public PackagePrivateBackend() {
        }

        @Override
        public void speak(String text, boolean interrupt) {
        }
    }

    public abstract static class AbstractSpeakBackend implements CustomBackend {
        @Override
        public void speak(String text, boolean interrupt) {
        }
    }

    @Test
    void testCustomBackendAutoDerivedFeaturesAndFullLifecycle() {
        AtomicBoolean initialized = new AtomicBoolean(false);
        AtomicBoolean closed = new AtomicBoolean(false);
        List<String> spoken = new ArrayList<>();
        List<String> brailled = new ArrayList<>();
        List<String> output = new ArrayList<>();

        class FullTestBackend implements CustomBackend {
            private boolean speaking = false;
            private boolean paused = false;
            private float volume = 0.75f;
            private float rate = 0.5f;
            private float pitch = 0.5f;
            private int voice = 0;

            @Override
            public void initialize() {
                initialized.set(true);
            }

            @Override
            public void speak(String text, boolean interrupt) {
                if ("fail-speak".equals(text)) {
                    throw new PrismException.SpeakFailure("simulated speak error");
                }
                spoken.add(text + ":" + interrupt);
                speaking = true;
                paused = false;
            }

            @Override
            public void speakToMemory(String text, AudioCallback callback) {
                callback.onAudioData(new float[]{0.25f, -0.5f, 0.75f}, 1, 22050);
            }

            @Override
            public void braille(String text) {
                brailled.add(text);
            }

            @Override
            public void output(String text, boolean interrupt) {
                output.add(text + ":" + interrupt);
            }

            @Override
            public void stop() {
                speaking = false;
                paused = false;
            }

            @Override
            public void pause() {
                paused = true;
            }

            @Override
            public void resume() {
                paused = false;
            }

            @Override
            public boolean isSpeaking() {
                return speaking && !paused;
            }

            @Override
            public void setVolume(float volume) {
                this.volume = volume;
            }

            @Override
            public float getVolume() {
                return volume;
            }

            @Override
            public void setRate(float rate) {
                this.rate = rate;
            }

            @Override
            public float getRate() {
                return rate;
            }

            @Override
            public void setPitch(float pitch) {
                this.pitch = pitch;
            }

            @Override
            public float getPitch() {
                return pitch;
            }

            @Override
            public void refreshVoices() {
            }

            @Override
            public int getVoicesCount() {
                return 2;
            }

            @Override
            public String getVoiceName(int voiceIndex) {
                return switch (voiceIndex) {
                    case 0 -> "Voice Alpha";
                    case 1 -> "Voice Beta";
                    default -> throw new PrismException.VoiceNotFound("Unknown voice " + voiceIndex);
                };
            }

            @Override
            public String getVoiceLanguage(int voiceIndex) {
                return switch (voiceIndex) {
                    case 0 -> "en-US";
                    case 1 -> "ja-JP";
                    default -> throw new PrismException.VoiceNotFound("Unknown voice " + voiceIndex);
                };
            }

            @Override
            public void setVoice(int voiceIndex) {
                if (voiceIndex < 0 || voiceIndex >= 2) {
                    throw new PrismException.VoiceNotFound("Unknown voice " + voiceIndex);
                }
                this.voice = voiceIndex;
            }

            @Override
            public int getVoice() {
                return voice;
            }

            @Override
            public int getChannels() {
                return 1;
            }

            @Override
            public int getSampleRate() {
                return 22050;
            }

            @Override
            public int getBitDepth() {
                return 32;
            }

            @Override
            public void close() {
                closed.set(true);
            }
        }

        BackendFeatures extraFeatures = BackendFeatures.of(
                BackendFeatures.BIT_IS_SPEECH_ENGINE,
                BackendFeatures.BIT_REQUIRES_EXPLICIT_SELECTION
        );

        BackendId customId;
        Registry registry;
        try (RegistryBuilder builder = new RegistryBuilder()) {
            customId = builder.addBackend(
                    "Java Custom Test",
                    42,
                    FullTestBackend.class,
                    extraFeatures,
                    FullTestBackend::new
            );

            assertThat(customId.isValid()).isTrue();
            assertThat(customId.isKnown()).isFalse();

            registry = builder.freeze();
            assertThat(builder.isFrozen()).isTrue();
            assertThatThrownBy(builder::freeze).isInstanceOf(IllegalStateException.class);
        }

        try (Context ctx = new Context(registry)) {
            registry.close();
            assertThat(registry.isClosed()).isTrue();

            assertThat(ctx.exists(customId)).isTrue();
            assertThat(ctx.getNameOf(customId)).isEqualTo("Java Custom Test");
            assertThat(ctx.getPriorityOf(customId)).isEqualTo(42);
            assertThat(ctx.findIdOf("Java Custom Test")).contains(customId);

            try (Backend backend = ctx.create(customId)) {
                assertThat(initialized.get()).isTrue();
                assertThat(backend.getName()).isEqualTo("Java Custom Test");

                BackendFeatures actualFeatures = backend.getFeatures();
                assertThat(actualFeatures.isSupportedAtRuntime()).isTrue();
                assertThat(actualFeatures.isSpeechEngine()).isTrue();
                assertThat(actualFeatures.requiresExplicitSelection()).isTrue();
                assertThat(actualFeatures.supportsSpeak()).isTrue();
                assertThat(actualFeatures.supportsSpeakToMemory()).isTrue();

                backend.speak("hello", true);
                assertThat(spoken).containsExactly("hello:true");
                assertThat(backend.isSpeaking()).isTrue();

                backend.pause();
                assertThat(backend.isSpeaking()).isFalse();
                backend.resume();
                assertThat(backend.isSpeaking()).isTrue();
                backend.stop();
                assertThat(backend.isSpeaking()).isFalse();

                backend.braille("dots");
                assertThat(brailled).containsExactly("dots");
                backend.output("both", false);
                assertThat(output).containsExactly("both:false");

                backend.setVolume(0.4f);
                assertThat(backend.getVolume()).isEqualTo(0.4f);
                backend.setRate(0.6f);
                assertThat(backend.getRate()).isEqualTo(0.6f);
                backend.setPitch(0.8f);
                assertThat(backend.getPitch()).isEqualTo(0.8f);

                backend.refreshVoices();
                assertThat(backend.getVoicesCount()).isEqualTo(2);
                assertThat(backend.getVoices()).containsExactly(
                        new Voice(0, "Voice Alpha", "en-US"),
                        new Voice(1, "Voice Beta", "ja-JP")
                );
                assertThat(backend.findVoice("beta")).contains(new Voice(1, "Voice Beta", "ja-JP"));
                assertThat(backend.findVoiceByLanguage("ja")).contains(new Voice(1, "Voice Beta", "ja-JP"));
                backend.setVoice(1);
                assertThat(backend.getVoice()).isEqualTo(1);
                assertThatThrownBy(() -> backend.getVoiceName(5))
                        .isInstanceOf(PrismException.VoiceNotFound.class);
                assertThatThrownBy(() -> backend.getVoiceName(-1))
                        .isInstanceOf(PrismException.RangeOutOfBounds.class);

                assertThat(backend.getAudioFormat()).isEqualTo(new AudioFormat(1, 22050, 32));

                AtomicInteger receivedSamples = new AtomicInteger();
                List<Float> pcm = new ArrayList<>();
                backend.speakToMemory("wave", (samples, channels, sampleRate) -> {
                    assertThat(channels).isEqualTo(1);
                    assertThat(sampleRate).isEqualTo(22050);
                    receivedSamples.addAndGet(samples.length);
                    for (float s : samples) {
                        pcm.add(s);
                    }
                });
                assertThat(receivedSamples.get()).isEqualTo(3);
                assertThat(pcm).containsExactly(0.25f, -0.5f, 0.75f);

                AudioData buffered = backend.speakToMemory("wave");
                assertThat(buffered.samples()).containsExactly(0.25f, -0.5f, 0.75f);
                assertThat(buffered.channels()).isEqualTo(1);
                assertThat(buffered.sampleRate()).isEqualTo(22050);

                assertThatThrownBy(() -> backend.speak("fail-speak", false))
                        .isInstanceOf(PrismException.SpeakFailure.class);
            }
            assertThat(closed.get()).isTrue();
        }
    }

    @Test
    void testNoArgConstructorAndPartialFeatureDerivation() {
        BackendId id;
        Registry registry;
        try (RegistryBuilder builder = new RegistryBuilder()) {
            id = builder.addBackend(
                    "Minimal Java Backend",
                    5,
                    MinimalSpeakBackend.class,
                    BackendFeatures.of(BackendFeatures.BIT_REQUIRES_EXPLICIT_SELECTION)
            );
            registry = builder.freeze();
        }

        try (registry; Context ctx = new Context(registry); Backend backend = ctx.create(id)) {
            BackendFeatures features = backend.getFeatures();
            assertThat(features.supportsSpeak()).isTrue();
            assertThat(features.supportsBraille()).isFalse();
            assertThat(features.supportsStop()).isFalse();
            assertThat(features.requiresExplicitSelection()).isTrue();

            backend.speak("ok");
            assertThatThrownBy(() -> backend.braille("unsupported"))
                    .isInstanceOf(PrismException.NotImplemented.class);
            assertThatThrownBy(() -> backend.setVoice(-1))
                    .isInstanceOf(PrismException.NotImplemented.class);
            assertThatThrownBy(() -> backend.getVoiceName(-1))
                    .isInstanceOf(PrismException.NotImplemented.class);
        }
    }

    @Test
    void testPostReturnAudioCallbackAndDefectiveBackendGuard() {
        AtomicReference<AudioCallback> leakedCallback = new AtomicReference<>();

        class LeakyBackend implements CustomBackend {
            @Override
            public void speakToMemory(String text, AudioCallback callback) {
                leakedCallback.set(callback);
            }

            @Override
            public int getVoicesCount() {
                return -5;
            }
        }

        BackendId id;
        Registry registry;
        try (RegistryBuilder builder = new RegistryBuilder()) {
            id = builder.addBackend(
                    "Leaky Backend",
                    5,
                    LeakyBackend.class,
                    BackendFeatures.of(BackendFeatures.BIT_REQUIRES_EXPLICIT_SELECTION),
                    LeakyBackend::new
            );
            registry = builder.freeze();
        }

        try (registry; Context ctx = new Context(registry); Backend backend = ctx.create(id)) {
            backend.speakToMemory("hello", (s, ch, sr) -> {});
            assertThat(leakedCallback.get()).isNotNull();
            assertThatThrownBy(() -> leakedCallback.get().onAudioData(new float[]{0.0f}, 1, 16000))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(backend::getVoicesCount)
                    .isInstanceOf(PrismException.Internal.class);
        }
    }

    @Test
    void testRegistryBuilderValidationAndLibraryErrors() {
        try (RegistryBuilder builder = new RegistryBuilder()) {
            assertThatThrownBy(() -> builder.addLibrary(Path.of("nonexistent-prism-plugin-file.dll"), -1))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> builder.addLibrary(Path.of("nonexistent-prism-plugin-file.dll")))
                    .isInstanceOf(PrismException.LibraryLoadFailed.class);

            assertThatThrownBy(() -> builder.addBackend("NegPriority", -1, MinimalSpeakBackend.class))
                    .isInstanceOf(IllegalArgumentException.class);

            // Method-derived bits must not be passed in extraFeatures
            assertThatThrownBy(() -> builder.addBackend(
                    "ManualMethodBit",
                    10,
                    MinimalSpeakBackend.class,
                    BackendFeatures.of(BackendFeatures.BIT_SUPPORTS_SPEAK)
            )).isInstanceOf(IllegalArgumentException.class);

            assertThatThrownBy(() -> builder.addBackend(
                    "ManualRuntimeBit",
                    10,
                    MinimalSpeakBackend.class,
                    BackendFeatures.of(BackendFeatures.BIT_IS_SUPPORTED_AT_RUNTIME)
            )).isInstanceOf(IllegalArgumentException.class);

            BackendFeatures conflicting = BackendFeatures.of(
                    BackendFeatures.BIT_IS_SCREEN_READER,
                    BackendFeatures.BIT_IS_SPEECH_ENGINE
            );
            assertThatThrownBy(() -> builder.addBackend("BadBackend", 10, MinimalSpeakBackend.class, conflicting))
                    .isInstanceOf(PrismException.InvalidParam.class);

            // Non-public class rejected upfront for no-arg constructor overload
            assertThatThrownBy(() -> builder.addBackend("NonPublic", 10, PackagePrivateBackend.class))
                    .isInstanceOf(IllegalArgumentException.class);

            // Abstract class rejected even with Supplier factory
            assertThatThrownBy(() -> builder.addBackend("Abstract", 10, AbstractSpeakBackend.class, () -> new AbstractSpeakBackend() {}))
                    .isInstanceOf(IllegalArgumentException.class);

            // Duplicate backend name throws InvalidOperation
            builder.addBackend("UniqueBackend", 10, MinimalSpeakBackend.class);
            assertThatThrownBy(() -> builder.addBackend("UniqueBackend", 10, MinimalSpeakBackend.class))
                    .isInstanceOf(PrismException.InvalidOperation.class);
        }

        // Closing builder without freezing leaves it closed; closed-state takes precedence over invalid args
        RegistryBuilder closedBuilder = new RegistryBuilder();
        closedBuilder.close();
        assertThat(closedBuilder.isClosed()).isTrue();
        assertThat(closedBuilder.isFrozen()).isFalse();
        assertThatThrownBy(() -> closedBuilder.addBackend("", -1, MinimalSpeakBackend.class))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> closedBuilder.addLibrary(Path.of("missing"), -1))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(closedBuilder::freeze)
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void testCustomBackendExceptionMappingAndDefectiveStrings() {
        class FaultyBackend implements CustomBackend {
            @Override
            public void speak(String text, boolean interrupt) {
                switch (text) {
                    case "iae" -> throw new IllegalArgumentException("bad arg");
                    case "oob" -> throw new IndexOutOfBoundsException("bad index");
                    case "uoe" -> throw new UnsupportedOperationException("unsupported");
                    default -> {
                    }
                }
            }

            @Override
            public String getVoiceName(int voiceIndex) {
                return switch (voiceIndex) {
                    case 0 -> null;
                    case 1 -> "bad\0name";
                    default -> "ok";
                };
            }
        }

        BackendId id;
        Registry registry;
        try (RegistryBuilder builder = new RegistryBuilder()) {
            id = builder.addBackend(
                    "Faulty Backend",
                    5,
                    FaultyBackend.class,
                    BackendFeatures.of(BackendFeatures.BIT_REQUIRES_EXPLICIT_SELECTION),
                    FaultyBackend::new
            );
            registry = builder.freeze();
        }

        try (registry; Context ctx = new Context(registry); Backend backend = ctx.create(id)) {
            assertThatThrownBy(() -> backend.speak("iae"))
                    .isInstanceOf(PrismException.InvalidParam.class);
            assertThatThrownBy(() -> backend.speak("oob"))
                    .isInstanceOf(PrismException.RangeOutOfBounds.class);
            assertThatThrownBy(() -> backend.speak("uoe"))
                    .isInstanceOf(PrismException.NotImplemented.class);
            assertThatThrownBy(() -> backend.getVoiceName(0))
                    .isInstanceOf(PrismException.Internal.class);
            assertThatThrownBy(() -> backend.getVoiceName(1))
                    .isInstanceOf(PrismException.Internal.class);
            assertThat(backend.getVoiceName(2)).isEqualTo("ok");
        }
    }

    @Test
    void testCustomBackendFactoryFailureInitFailureNaNAndInvalidAudioFormat() {
        AtomicBoolean initFailClosed = new AtomicBoolean(false);

        class InitFailBackend implements CustomBackend {
            @Override
            public void initialize() {
                throw new PrismException.BackendNotAvailable("unavailable");
            }

            @Override
            public void speak(String text, boolean interrupt) {
            }

            @Override
            public void close() {
                initFailClosed.set(true);
            }
        }

        class BadOutputsBackend implements CustomBackend {
            @Override
            public float getVolume() {
                return Float.NaN;
            }

            @Override
            public void speakToMemory(String text, AudioCallback callback) {
                if ("bad-ch".equals(text)) {
                    callback.onAudioData(new float[]{0.0f}, 0, 22050);
                } else {
                    callback.onAudioData(new float[]{0.0f}, 1, 0);
                }
            }
        }

        BackendId nullFactoryId;
        BackendId throwingFactoryId;
        BackendId initFailId;
        BackendId badOutputsId;
        Registry registry;
        try (RegistryBuilder builder = new RegistryBuilder()) {
            BackendFeatures explicit = BackendFeatures.of(BackendFeatures.BIT_REQUIRES_EXPLICIT_SELECTION);
            nullFactoryId = builder.addBackend("Null Factory", 5, MinimalSpeakBackend.class, explicit, () -> null);
            throwingFactoryId = builder.addBackend("Throwing Factory", 5, MinimalSpeakBackend.class, explicit, () -> {
                throw new IllegalStateException("factory boom");
            });
            initFailId = builder.addBackend("Init Fail", 5, InitFailBackend.class, explicit, InitFailBackend::new);
            badOutputsId = builder.addBackend("Bad Outputs", 5, BadOutputsBackend.class, explicit, BadOutputsBackend::new);
            registry = builder.freeze();
        }

        try (registry; Context ctx = new Context(registry)) {
            assertThatThrownBy(() -> ctx.create(nullFactoryId))
                    .isInstanceOf(PrismException.Internal.class);
            assertThatThrownBy(() -> ctx.create(throwingFactoryId))
                    .isInstanceOf(PrismException.Internal.class);

            assertThatThrownBy(() -> ctx.create(initFailId))
                    .isInstanceOf(PrismException.BackendNotAvailable.class);
            assertThat(initFailClosed.get()).isTrue();

            try (Backend bad = ctx.create(badOutputsId)) {
                assertThatThrownBy(bad::getVolume)
                        .isInstanceOf(PrismException.BackendEnteredUndefinedState.class);
                assertThatThrownBy(() -> bad.speakToMemory("bad-ch", (s, ch, sr) -> {}))
                        .isInstanceOf(PrismException.InvalidAudioFormat.class);
                assertThatThrownBy(() -> bad.speakToMemory("bad-sr", (s, ch, sr) -> {}))
                        .isInstanceOf(PrismException.InvalidAudioFormat.class);
            }
        }

        // Closing an unfrozen builder with custom backends cleans up registrations cleanly
        try (RegistryBuilder unfrozen = new RegistryBuilder()) {
            unfrozen.addBackend("Discarded Backend", 5, MinimalSpeakBackend.class);
            assertThat(unfrozen.isFrozen()).isFalse();
        }
    }
}
