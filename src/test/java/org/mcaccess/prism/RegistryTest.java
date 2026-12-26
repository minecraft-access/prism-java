package org.mcaccess.prism;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RegistryTest {

    @Test
    void testCustomBackendFullLifecycleAndOperations() {
        AtomicBoolean initialized = new AtomicBoolean(false);
        AtomicBoolean closed = new AtomicBoolean(false);
        List<String> spoken = new ArrayList<>();
        List<String> brailled = new ArrayList<>();
        List<String> output = new ArrayList<>();

        BackendFeatures declaredFeatures = BackendFeatures.of(
                BackendFeatures.BIT_IS_SPEECH_ENGINE,
                BackendFeatures.BIT_REQUIRES_EXPLICIT_SELECTION,
                BackendFeatures.BIT_SUPPORTS_SPEAK,
                BackendFeatures.BIT_SUPPORTS_SPEAK_TO_MEMORY,
                BackendFeatures.BIT_SUPPORTS_BRAILLE,
                BackendFeatures.BIT_SUPPORTS_OUTPUT,
                BackendFeatures.BIT_SUPPORTS_STOP,
                BackendFeatures.BIT_SUPPORTS_PAUSE,
                BackendFeatures.BIT_SUPPORTS_RESUME,
                BackendFeatures.BIT_SUPPORTS_IS_SPEAKING,
                BackendFeatures.BIT_SUPPORTS_SET_VOLUME,
                BackendFeatures.BIT_SUPPORTS_GET_VOLUME,
                BackendFeatures.BIT_SUPPORTS_SET_RATE,
                BackendFeatures.BIT_SUPPORTS_GET_RATE,
                BackendFeatures.BIT_SUPPORTS_SET_PITCH,
                BackendFeatures.BIT_SUPPORTS_GET_PITCH,
                BackendFeatures.BIT_SUPPORTS_REFRESH_VOICES,
                BackendFeatures.BIT_SUPPORTS_COUNT_VOICES,
                BackendFeatures.BIT_SUPPORTS_GET_VOICE_NAME,
                BackendFeatures.BIT_SUPPORTS_GET_VOICE_LANGUAGE,
                BackendFeatures.BIT_SUPPORTS_SET_VOICE,
                BackendFeatures.BIT_SUPPORTS_GET_VOICE,
                BackendFeatures.BIT_SUPPORTS_GET_CHANNELS,
                BackendFeatures.BIT_SUPPORTS_GET_SAMPLE_RATE,
                BackendFeatures.BIT_SUPPORTS_GET_BIT_DEPTH
        );

        BackendId customId;
        Registry registry;
        try (RegistryBuilder builder = Prism.createRegistryBuilder()) {
            customId = builder.addBackend("Java Custom Test", 42, declaredFeatures, () -> new CustomBackend() {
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
                public int countVoices() {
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
            });

            assertThat(customId.isValid()).isTrue();
            assertThat(customId.isKnown()).isFalse();

            registry = builder.freeze();
            assertThat(builder.isFrozen()).isTrue();
            assertThatThrownBy(builder::freeze).isInstanceOf(IllegalStateException.class);
        }

        // Context retains its own native reference to Registry, so closing registry early is safe.
        try (Context ctx = Prism.createContext(registry)) {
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
                assertThat(backend.getVoiceName(0)).isEqualTo("Voice Alpha");
                assertThat(backend.getVoiceName(1)).isEqualTo("Voice Beta");
                assertThat(backend.getVoiceLanguage(0)).isEqualTo("en-US");
                assertThat(backend.getVoiceLanguage(1)).isEqualTo("ja-JP");
                backend.setVoice(1);
                assertThat(backend.getVoice()).isEqualTo(1);
                assertThatThrownBy(() -> backend.getVoiceName(5))
                        .isInstanceOf(PrismException.VoiceNotFound.class);

                assertThat(backend.getChannels()).isEqualTo(1);
                assertThat(backend.getSampleRate()).isEqualTo(22050);
                assertThat(backend.getBitDepth()).isEqualTo(32);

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

                assertThatThrownBy(() -> backend.speak("fail-speak", false))
                        .isInstanceOf(PrismException.SpeakFailure.class);
            }
            assertThat(closed.get()).isTrue();
        }
    }

    @Test
    void testRegistryBuilderValidationAndLibraryErrors() {
        try (RegistryBuilder builder = Prism.createRegistryBuilder()) {
            assertThatThrownBy(() -> builder.addLibrary(Path.of("nonexistent-prism-plugin-file.dll"), -1))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> builder.addLibrary(Path.of("nonexistent-prism-plugin-file.dll")))
                    .isInstanceOf(PrismException.LibraryLoadFailed.class);

            BackendFeatures conflicting = BackendFeatures.of(
                    BackendFeatures.BIT_IS_SCREEN_READER,
                    BackendFeatures.BIT_IS_SPEECH_ENGINE
            );
            assertThatThrownBy(() -> builder.addBackend("BadBackend", 10, conflicting, () -> new CustomBackend() {}))
                    .isInstanceOf(PrismException.InvalidParam.class);
        }
    }
}
