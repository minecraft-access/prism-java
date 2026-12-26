package org.mcaccess.prism;

/**
 * Forward-compatible value type representing the 64-bit feature bitmask of a PRISM backend.
 * <p>
 * Storing the raw 64-bit bitmask preserves unknown, future, and custom backend bits
 * losslessly while allowing new feature queries to be added without breaking source or
 * binary compatibility.
 *
 * @param bits 64-bit native PRISM feature flags bitmask
 */
public record BackendFeatures(long bits) {
    /** Empty feature set with no bits set. */
    public static final BackendFeatures EMPTY = new BackendFeatures(0L);

    /** Bitmask indicating the backend is supported at runtime. */
    public static final long BIT_IS_SUPPORTED_AT_RUNTIME = 1L << 0;
    /** Bitmask indicating the backend supports speaking aloud. */
    public static final long BIT_SUPPORTS_SPEAK = 1L << 2;
    /** Bitmask indicating the backend supports synthesizing speech to memory. */
    public static final long BIT_SUPPORTS_SPEAK_TO_MEMORY = 1L << 3;
    /** Bitmask indicating the backend supports Braille output. */
    public static final long BIT_SUPPORTS_BRAILLE = 1L << 4;
    /** Bitmask indicating the backend supports combined speech and Braille output. */
    public static final long BIT_SUPPORTS_OUTPUT = 1L << 5;
    /** Bitmask indicating the backend supports querying speaking status. */
    public static final long BIT_SUPPORTS_IS_SPEAKING = 1L << 6;
    /** Bitmask indicating the backend supports stopping speech. */
    public static final long BIT_SUPPORTS_STOP = 1L << 7;
    /** Bitmask indicating the backend supports pausing speech. */
    public static final long BIT_SUPPORTS_PAUSE = 1L << 8;
    /** Bitmask indicating the backend supports resuming paused speech. */
    public static final long BIT_SUPPORTS_RESUME = 1L << 9;
    /** Bitmask indicating the backend supports setting volume. */
    public static final long BIT_SUPPORTS_SET_VOLUME = 1L << 10;
    /** Bitmask indicating the backend supports getting volume. */
    public static final long BIT_SUPPORTS_GET_VOLUME = 1L << 11;
    /** Bitmask indicating the backend supports setting speech rate. */
    public static final long BIT_SUPPORTS_SET_RATE = 1L << 12;
    /** Bitmask indicating the backend supports getting speech rate. */
    public static final long BIT_SUPPORTS_GET_RATE = 1L << 13;
    /** Bitmask indicating the backend supports setting speech pitch. */
    public static final long BIT_SUPPORTS_SET_PITCH = 1L << 14;
    /** Bitmask indicating the backend supports getting speech pitch. */
    public static final long BIT_SUPPORTS_GET_PITCH = 1L << 15;
    /** Bitmask indicating the backend supports refreshing voices. */
    public static final long BIT_SUPPORTS_REFRESH_VOICES = 1L << 16;
    /** Bitmask indicating the backend supports counting voices. */
    public static final long BIT_SUPPORTS_COUNT_VOICES = 1L << 17;
    /** Bitmask indicating the backend supports querying voice names. */
    public static final long BIT_SUPPORTS_GET_VOICE_NAME = 1L << 18;
    /** Bitmask indicating the backend supports querying voice languages. */
    public static final long BIT_SUPPORTS_GET_VOICE_LANGUAGE = 1L << 19;
    /** Bitmask indicating the backend supports getting the active voice. */
    public static final long BIT_SUPPORTS_GET_VOICE = 1L << 20;
    /** Bitmask indicating the backend supports setting the active voice. */
    public static final long BIT_SUPPORTS_SET_VOICE = 1L << 21;
    /** Bitmask indicating the backend supports querying audio channel count. */
    public static final long BIT_SUPPORTS_GET_CHANNELS = 1L << 22;
    /** Bitmask indicating the backend supports querying audio sample rate. */
    public static final long BIT_SUPPORTS_GET_SAMPLE_RATE = 1L << 23;
    /** Bitmask indicating the backend supports querying audio bit depth. */
    public static final long BIT_SUPPORTS_GET_BIT_DEPTH = 1L << 24;
    /** Bitmask indicating the backend trims silence when speaking aloud. */
    public static final long BIT_PERFORMS_SILENCE_TRIMMING_ON_SPEAK = 1L << 25;
    /** Bitmask indicating the backend trims silence when synthesizing to memory. */
    public static final long BIT_PERFORMS_SILENCE_TRIMMING_ON_SPEAK_TO_MEMORY = 1L << 26;
    /** Reserved: bitmask indicating the backend supports SSML in {@code speak}. */
    public static final long BIT_SUPPORTS_SPEAK_SSML = 1L << 27;
    /** Reserved: bitmask indicating the backend supports SSML in {@code speakToMemory}. */
    public static final long BIT_SUPPORTS_SPEAK_TO_MEMORY_SSML = 1L << 28;
    /** Bitmask indicating the backend sends messages to a screen reader. */
    public static final long BIT_IS_SCREEN_READER = 1L << 56;
    /** Bitmask indicating the backend synthesizes speech without a screen reader. */
    public static final long BIT_IS_SPEECH_ENGINE = 1L << 57;
    /** Bitmask indicating the backend requires explicit selection and is excluded from automatic best-backend selection. */
    public static final long BIT_REQUIRES_EXPLICIT_SELECTION = 1L << 58;

    static final long METHOD_DERIVED_MASK =
            BIT_SUPPORTS_SPEAK
                    | BIT_SUPPORTS_SPEAK_TO_MEMORY
                    | BIT_SUPPORTS_BRAILLE
                    | BIT_SUPPORTS_OUTPUT
                    | BIT_SUPPORTS_IS_SPEAKING
                    | BIT_SUPPORTS_STOP
                    | BIT_SUPPORTS_PAUSE
                    | BIT_SUPPORTS_RESUME
                    | BIT_SUPPORTS_SET_VOLUME
                    | BIT_SUPPORTS_GET_VOLUME
                    | BIT_SUPPORTS_SET_RATE
                    | BIT_SUPPORTS_GET_RATE
                    | BIT_SUPPORTS_SET_PITCH
                    | BIT_SUPPORTS_GET_PITCH
                    | BIT_SUPPORTS_REFRESH_VOICES
                    | BIT_SUPPORTS_COUNT_VOICES
                    | BIT_SUPPORTS_GET_VOICE_NAME
                    | BIT_SUPPORTS_GET_VOICE_LANGUAGE
                    | BIT_SUPPORTS_GET_VOICE
                    | BIT_SUPPORTS_SET_VOICE
                    | BIT_SUPPORTS_GET_CHANNELS
                    | BIT_SUPPORTS_GET_SAMPLE_RATE
                    | BIT_SUPPORTS_GET_BIT_DEPTH;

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
        long combined = 0L;
        for (long mask : masks) {
            combined |= mask;
        }
        return fromBits(combined);
    }

    /**
     * Checks whether <strong>all</strong> bits in {@code mask} are set.
     *
     * @param mask single bit or combined bitmask to test
     * @return {@code true} if {@code (bits & mask) == mask}
     */
    public boolean has(long mask) {
        return (bits & mask) == mask;
    }

    /**
     * Checks whether <strong>any</strong> bit in {@code mask} is set.
     *
     * @param mask bitmask to test
     * @return {@code true} if {@code (bits & mask) != 0}
     */
    public boolean hasAny(long mask) {
        return (bits & mask) != 0L;
    }

    /**
     * Returns a new {@link BackendFeatures} with all bits in {@code mask} set.
     *
     * @param mask bitmask to add
     * @return updated {@link BackendFeatures}
     */
    public BackendFeatures with(long mask) {
        return fromBits(bits | mask);
    }

    /**
     * Returns a new {@link BackendFeatures} with all bits in {@code mask} cleared.
     *
     * @param mask bitmask to clear
     * @return updated {@link BackendFeatures}
     */
    public BackendFeatures without(long mask) {
        return fromBits(bits & ~mask);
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

    /** {@return reserved: whether the backend supports SSML markup in {@code speak}} */
    public boolean supportsSpeakSsml() {
        return has(BIT_SUPPORTS_SPEAK_SSML);
    }

    /** {@return reserved: whether the backend supports SSML markup in {@code speakToMemory}} */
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
