package org.mcaccess.prism;

import org.mcaccess.prism.natives.prism_h;

/**
 * Forward-compatible value type representing the 64-bit feature bitmask of a PRISM backend.
 * <p>
 * Storing the raw 64-bit bitmask preserves unknown, future, and custom backend bits
 * losslessly while allowing new feature queries to be added without breaking source or
 * binary compatibility.
 *
 * @param rawBits 64-bit native PRISM feature flags bitmask
 */
public record BackendFeatures(long rawBits) {
    /** Empty feature set with no bits set. */
    public static final BackendFeatures EMPTY = new BackendFeatures(0L);

    /** Bitmask indicating the backend is supported at runtime. */
    public static final long BIT_IS_SUPPORTED_AT_RUNTIME = prism_h.PRISM_BACKEND_IS_SUPPORTED_AT_RUNTIME();
    /** Bitmask indicating the backend supports speaking aloud. */
    public static final long BIT_SUPPORTS_SPEAK = prism_h.PRISM_BACKEND_SUPPORTS_SPEAK();
    /** Bitmask indicating the backend supports synthesizing speech to memory. */
    public static final long BIT_SUPPORTS_SPEAK_TO_MEMORY = prism_h.PRISM_BACKEND_SUPPORTS_SPEAK_TO_MEMORY();
    /** Bitmask indicating the backend supports Braille output. */
    public static final long BIT_SUPPORTS_BRAILLE = prism_h.PRISM_BACKEND_SUPPORTS_BRAILLE();
    /** Bitmask indicating the backend supports combined speech and Braille output. */
    public static final long BIT_SUPPORTS_OUTPUT = prism_h.PRISM_BACKEND_SUPPORTS_OUTPUT();
    /** Bitmask indicating the backend supports querying speaking status. */
    public static final long BIT_SUPPORTS_IS_SPEAKING = prism_h.PRISM_BACKEND_SUPPORTS_IS_SPEAKING();
    /** Bitmask indicating the backend supports stopping speech. */
    public static final long BIT_SUPPORTS_STOP = prism_h.PRISM_BACKEND_SUPPORTS_STOP();
    /** Bitmask indicating the backend supports pausing speech. */
    public static final long BIT_SUPPORTS_PAUSE = prism_h.PRISM_BACKEND_SUPPORTS_PAUSE();
    /** Bitmask indicating the backend supports resuming paused speech. */
    public static final long BIT_SUPPORTS_RESUME = prism_h.PRISM_BACKEND_SUPPORTS_RESUME();
    /** Bitmask indicating the backend supports setting volume. */
    public static final long BIT_SUPPORTS_SET_VOLUME = prism_h.PRISM_BACKEND_SUPPORTS_SET_VOLUME();
    /** Bitmask indicating the backend supports getting volume. */
    public static final long BIT_SUPPORTS_GET_VOLUME = prism_h.PRISM_BACKEND_SUPPORTS_GET_VOLUME();
    /** Bitmask indicating the backend supports setting speech rate. */
    public static final long BIT_SUPPORTS_SET_RATE = prism_h.PRISM_BACKEND_SUPPORTS_SET_RATE();
    /** Bitmask indicating the backend supports getting speech rate. */
    public static final long BIT_SUPPORTS_GET_RATE = prism_h.PRISM_BACKEND_SUPPORTS_GET_RATE();
    /** Bitmask indicating the backend supports setting speech pitch. */
    public static final long BIT_SUPPORTS_SET_PITCH = prism_h.PRISM_BACKEND_SUPPORTS_SET_PITCH();
    /** Bitmask indicating the backend supports getting speech pitch. */
    public static final long BIT_SUPPORTS_GET_PITCH = prism_h.PRISM_BACKEND_SUPPORTS_GET_PITCH();
    /** Bitmask indicating the backend supports refreshing voices. */
    public static final long BIT_SUPPORTS_REFRESH_VOICES = prism_h.PRISM_BACKEND_SUPPORTS_REFRESH_VOICES();
    /** Bitmask indicating the backend supports counting voices. */
    public static final long BIT_SUPPORTS_COUNT_VOICES = prism_h.PRISM_BACKEND_SUPPORTS_COUNT_VOICES();
    /** Bitmask indicating the backend supports querying voice names. */
    public static final long BIT_SUPPORTS_GET_VOICE_NAME = prism_h.PRISM_BACKEND_SUPPORTS_GET_VOICE_NAME();
    /** Bitmask indicating the backend supports querying voice languages. */
    public static final long BIT_SUPPORTS_GET_VOICE_LANGUAGE = prism_h.PRISM_BACKEND_SUPPORTS_GET_VOICE_LANGUAGE();
    /** Bitmask indicating the backend supports getting the active voice. */
    public static final long BIT_SUPPORTS_GET_VOICE = prism_h.PRISM_BACKEND_SUPPORTS_GET_VOICE();
    /** Bitmask indicating the backend supports setting the active voice. */
    public static final long BIT_SUPPORTS_SET_VOICE = prism_h.PRISM_BACKEND_SUPPORTS_SET_VOICE();
    /** Bitmask indicating the backend supports querying audio channel count. */
    public static final long BIT_SUPPORTS_GET_CHANNELS = prism_h.PRISM_BACKEND_SUPPORTS_GET_CHANNELS();
    /** Bitmask indicating the backend supports querying audio sample rate. */
    public static final long BIT_SUPPORTS_GET_SAMPLE_RATE = prism_h.PRISM_BACKEND_SUPPORTS_GET_SAMPLE_RATE();
    /** Bitmask indicating the backend supports querying audio bit depth. */
    public static final long BIT_SUPPORTS_GET_BIT_DEPTH = prism_h.PRISM_BACKEND_SUPPORTS_GET_BIT_DEPTH();
    /** Bitmask indicating the backend trims silence when speaking aloud. */
    public static final long BIT_PERFORMS_SILENCE_TRIMMING_ON_SPEAK = prism_h.PRISM_BACKEND_PERFORMS_SILENCE_TRIMMING_ON_SPEAK();
    /** Bitmask indicating the backend trims silence when synthesizing to memory. */
    public static final long BIT_PERFORMS_SILENCE_TRIMMING_ON_SPEAK_TO_MEMORY = prism_h.PRISM_BACKEND_PERFORMS_SILENCE_TRIMMING_ON_SPEAK_TO_MEMORY();
    /** Bitmask indicating the backend supports SSML in {@code speak}. */
    public static final long BIT_SUPPORTS_SPEAK_SSML = prism_h.PRISM_BACKEND_SUPPORTS_SPEAK_SSML();
    /** Bitmask indicating the backend supports SSML in {@code speakToMemory}. */
    public static final long BIT_SUPPORTS_SPEAK_TO_MEMORY_SSML = prism_h.PRISM_BACKEND_SUPPORTS_SPEAK_TO_MEMORY_SSML();
    /** Bitmask indicating the backend sends messages to a screen reader. */
    public static final long BIT_IS_SCREEN_READER = prism_h.PRISM_BACKEND_IS_SCREEN_READER();
    /** Bitmask indicating the backend synthesizes speech without a screen reader. */
    public static final long BIT_IS_SPEECH_ENGINE = prism_h.PRISM_BACKEND_IS_SPEECH_ENGINE();
    /** Bitmask indicating the backend requires explicit selection and is excluded from automatic best-backend selection. */
    public static final long BIT_REQUIRES_EXPLICIT_SELECTION = prism_h.PRISM_BACKEND_REQUIRES_EXPLICIT_SELECTION();

    /**
     * Constructs a {@link BackendFeatures} instance from a 64-bit native feature bitmask.
     *
     * @param bits 64-bit feature flags bitmask
     * @return decoded {@link BackendFeatures}
     */
    public static BackendFeatures fromBits(long bits) {
        return bits == 0L ? EMPTY : new BackendFeatures(bits);
    }

    /**
     * Constructs a {@link BackendFeatures} instance by bitwise-ORing the given bitmasks.
     *
     * @param masks one or more {@code BIT_*} masks
     * @return combined {@link BackendFeatures}
     */
    public static BackendFeatures of(long... masks) {
        long bits = 0L;
        for (long mask : masks) {
            bits |= mask;
        }
        return fromBits(bits);
    }

    /**
     * Returns the raw 64-bit native feature bitmask.
     *
     * @return 64-bit feature flags bitmask
     */
    public long toBits() {
        return rawBits;
    }

    /**
     * Checks whether any bit in {@code mask} is set.
     *
     * @param mask bitmask to test
     * @return {@code true} if {@code (rawBits & mask) != 0}
     */
    public boolean has(long mask) {
        return (rawBits & mask) != 0L;
    }

    /**
     * Checks whether all bits in {@code mask} are set.
     *
     * @param mask bitmask to test
     * @return {@code true} if {@code (rawBits & mask) == mask}
     */
    public boolean hasAll(long mask) {
        return (rawBits & mask) == mask;
    }

    /**
     * Returns a new {@link BackendFeatures} with all bits in {@code mask} set.
     *
     * @param mask bitmask to add
     * @return updated {@link BackendFeatures}
     */
    public BackendFeatures with(long mask) {
        return fromBits(rawBits | mask);
    }

    /**
     * Returns a new {@link BackendFeatures} with all bits in {@code mask} cleared.
     *
     * @param mask bitmask to clear
     * @return updated {@link BackendFeatures}
     */
    public BackendFeatures without(long mask) {
        return fromBits(rawBits & ~mask);
    }

    /** {@return whether the backend is supported at runtime on the current platform} */
    public boolean isSupportedAtRuntime() {
        return has(BIT_IS_SUPPORTED_AT_RUNTIME);
    }

    /** {@return whether the backend supports speaking text aloud} */
    public boolean supportsSpeak() {
        return has(BIT_SUPPORTS_SPEAK);
    }

    /** {@return whether the backend supports synthesizing speech to memory PCM samples} */
    public boolean supportsSpeakToMemory() {
        return has(BIT_SUPPORTS_SPEAK_TO_MEMORY);
    }

    /** {@return whether the backend supports Braille output} */
    public boolean supportsBraille() {
        return has(BIT_SUPPORTS_BRAILLE);
    }

    /** {@return whether the backend supports combined speech and Braille output} */
    public boolean supportsOutput() {
        return has(BIT_SUPPORTS_OUTPUT);
    }

    /** {@return whether the backend supports querying speaking status} */
    public boolean supportsIsSpeaking() {
        return has(BIT_SUPPORTS_IS_SPEAKING);
    }

    /** {@return whether the backend supports stopping speech} */
    public boolean supportsStop() {
        return has(BIT_SUPPORTS_STOP);
    }

    /** {@return whether the backend supports pausing speech} */
    public boolean supportsPause() {
        return has(BIT_SUPPORTS_PAUSE);
    }

    /** {@return whether the backend supports resuming paused speech} */
    public boolean supportsResume() {
        return has(BIT_SUPPORTS_RESUME);
    }

    /** {@return whether the backend supports setting speech volume} */
    public boolean supportsSetVolume() {
        return has(BIT_SUPPORTS_SET_VOLUME);
    }

    /** {@return whether the backend supports getting speech volume} */
    public boolean supportsGetVolume() {
        return has(BIT_SUPPORTS_GET_VOLUME);
    }

    /** {@return whether the backend supports setting speech rate} */
    public boolean supportsSetRate() {
        return has(BIT_SUPPORTS_SET_RATE);
    }

    /** {@return whether the backend supports getting speech rate} */
    public boolean supportsGetRate() {
        return has(BIT_SUPPORTS_GET_RATE);
    }

    /** {@return whether the backend supports setting speech pitch} */
    public boolean supportsSetPitch() {
        return has(BIT_SUPPORTS_SET_PITCH);
    }

    /** {@return whether the backend supports getting speech pitch} */
    public boolean supportsGetPitch() {
        return has(BIT_SUPPORTS_GET_PITCH);
    }

    /** {@return whether the backend supports refreshing the voice list} */
    public boolean supportsRefreshVoices() {
        return has(BIT_SUPPORTS_REFRESH_VOICES);
    }

    /** {@return whether the backend supports counting available voices} */
    public boolean supportsCountVoices() {
        return has(BIT_SUPPORTS_COUNT_VOICES);
    }

    /** {@return whether the backend supports querying voice names} */
    public boolean supportsGetVoiceName() {
        return has(BIT_SUPPORTS_GET_VOICE_NAME);
    }

    /** {@return whether the backend supports querying voice languages} */
    public boolean supportsGetVoiceLanguage() {
        return has(BIT_SUPPORTS_GET_VOICE_LANGUAGE);
    }

    /** {@return whether the backend supports getting the active voice index} */
    public boolean supportsGetVoice() {
        return has(BIT_SUPPORTS_GET_VOICE);
    }

    /** {@return whether the backend supports setting the active voice index} */
    public boolean supportsSetVoice() {
        return has(BIT_SUPPORTS_SET_VOICE);
    }

    /** {@return whether the backend supports querying audio channel count} */
    public boolean supportsGetChannels() {
        return has(BIT_SUPPORTS_GET_CHANNELS);
    }

    /** {@return whether the backend supports querying audio sample rate} */
    public boolean supportsGetSampleRate() {
        return has(BIT_SUPPORTS_GET_SAMPLE_RATE);
    }

    /** {@return whether the backend supports querying audio bit depth} */
    public boolean supportsGetBitDepth() {
        return has(BIT_SUPPORTS_GET_BIT_DEPTH);
    }

    /** {@return whether the backend trims silence when speaking aloud} */
    public boolean performsSilenceTrimmingOnSpeak() {
        return has(BIT_PERFORMS_SILENCE_TRIMMING_ON_SPEAK);
    }

    /** {@return whether the backend trims silence when synthesizing to memory} */
    public boolean performsSilenceTrimmingOnSpeakToMemory() {
        return has(BIT_PERFORMS_SILENCE_TRIMMING_ON_SPEAK_TO_MEMORY);
    }

    /** {@return whether the backend supports SSML markup in {@code speak}} */
    public boolean supportsSpeakSsml() {
        return has(BIT_SUPPORTS_SPEAK_SSML);
    }

    /** {@return whether the backend supports SSML markup in {@code speakToMemory}} */
    public boolean supportsSpeakToMemorySsml() {
        return has(BIT_SUPPORTS_SPEAK_TO_MEMORY_SSML);
    }

    /** {@return whether the backend sends messages to a screen reader} */
    public boolean isScreenReader() {
        return has(BIT_IS_SCREEN_READER);
    }

    /** {@return whether the backend synthesizes speech without a screen reader} */
    public boolean isSpeechEngine() {
        return has(BIT_IS_SPEECH_ENGINE);
    }

    /** {@return whether the backend requires explicit selection and is excluded from automatic best-backend selection} */
    public boolean requiresExplicitSelection() {
        return has(BIT_REQUIRES_EXPLICIT_SELECTION);
    }
}
