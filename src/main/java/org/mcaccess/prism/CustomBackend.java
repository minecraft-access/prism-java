package org.mcaccess.prism;

/**
 * Interface for implementing custom speech or screen reader backends in Java.
 * <p>
 * Register implementations with {@link RegistryBuilder#addBackend}, freeze the registry,
 * and bind it to a {@link Context}.
 * <p>
 * Capability bits ({@code BIT_SUPPORTS_*}) are automatically derived from the methods
 * overridden by the registered concrete class relative to {@code CustomBackend}. Non-method
 * metadata bits (such as {@link BackendFeatures#BIT_IS_SCREEN_READER},
 * {@link BackendFeatures#BIT_IS_SPEECH_ENGINE}, {@link BackendFeatures#BIT_REQUIRES_EXPLICIT_SELECTION},
 * and silence-trimming flags) may be supplied as {@code extraFeatures} at registration time.
 * <p>
 * <strong>Lifecycle &amp; threading notes:</strong>
 * <ul>
 *     <li>PRISM's background availability poll thread may construct instances of this class,
 *         call {@link #isSupported()} on that thread <em>without</em> calling {@link #initialize()},
 *         and later invoke {@link #close()} on uninitialized instances.</li>
 *     <li>Methods of a single instance are never called concurrently by PRISM, provided callers
 *         obey PRISM's single-threaded backend contract, but distinct instances may be called
 *         concurrently from different threads; any shared state must be synchronized.</li>
 * </ul>
 */
public interface CustomBackend extends AutoCloseable {
    /**
     * Reports whether this backend is supported at runtime on the current system.
     * <p>
     * May be called before {@link #initialize()} and from PRISM's background availability
     * polling thread; implementations must not assume initialization has occurred and should
     * return quickly without blocking.
     *
     * @return {@code true} if supported, {@code false} otherwise
     */
    default boolean isSupported() {
        return true;
    }

    /**
     * Initializes this backend instance before speech or query operations are called.
     * Implementations whose underlying service is unavailable should throw
     * {@link PrismException.BackendNotAvailable}.
     */
    default void initialize() {
    }

    /**
     * Synthesizes and speaks text aloud.
     *
     * @param text      text to speak
     * @param interrupt whether to interrupt ongoing speech
     */
    default void speak(String text, boolean interrupt) {
        throw new PrismException.NotImplemented("speak is not implemented");
    }

    /**
     * Synthesizes text to PCM floating-point audio samples delivered synchronously via {@code callback}.
     * <p>
     * All invocations of {@code callback} must occur before this method returns; retaining or
     * invoking {@code callback} after returning is forbidden and will throw {@link IllegalStateException}.
     *
     * @param text     text to synthesize
     * @param callback audio sample consumer
     */
    default void speakToMemory(String text, AudioCallback callback) {
        throw new PrismException.NotImplemented("speakToMemory is not implemented");
    }

    /**
     * Sends text to a Braille display.
     *
     * @param text text to display in Braille
     */
    default void braille(String text) {
        throw new PrismException.NotImplemented("braille is not implemented");
    }

    /**
     * Outputs text simultaneously to speech and Braille.
     *
     * @param text      text to output
     * @param interrupt whether to interrupt ongoing speech
     */
    default void output(String text, boolean interrupt) {
        throw new PrismException.NotImplemented("output is not implemented");
    }

    /**
     * Stops ongoing speech output.
     */
    default void stop() {
        throw new PrismException.NotImplemented("stop is not implemented");
    }

    /**
     * Pauses ongoing speech output.
     */
    default void pause() {
        throw new PrismException.NotImplemented("pause is not implemented");
    }

    /**
     * Resumes paused speech output.
     */
    default void resume() {
        throw new PrismException.NotImplemented("resume is not implemented");
    }

    /**
     * Reports whether the backend is currently speaking.
     *
     * @return {@code true} if currently speaking
     */
    default boolean isSpeaking() {
        throw new PrismException.NotImplemented("isSpeaking is not implemented");
    }

    /**
     * Sets speech volume.
     *
     * @param volume normalized volume between 0.0 and 1.0
     */
    default void setVolume(float volume) {
        throw new PrismException.NotImplemented("setVolume is not implemented");
    }

    /**
     * Gets current speech volume.
     *
     * @return normalized volume between 0.0 and 1.0
     */
    default float getVolume() {
        throw new PrismException.NotImplemented("getVolume is not implemented");
    }

    /**
     * Sets speech rate.
     *
     * @param rate normalized speech rate between 0.0 and 1.0
     */
    default void setRate(float rate) {
        throw new PrismException.NotImplemented("setRate is not implemented");
    }

    /**
     * Gets current speech rate.
     *
     * @return normalized speech rate between 0.0 and 1.0
     */
    default float getRate() {
        throw new PrismException.NotImplemented("getRate is not implemented");
    }

    /**
     * Sets speech pitch.
     *
     * @param pitch normalized speech pitch between 0.0 and 1.0
     */
    default void setPitch(float pitch) {
        throw new PrismException.NotImplemented("setPitch is not implemented");
    }

    /**
     * Gets current speech pitch.
     *
     * @return normalized speech pitch between 0.0 and 1.0
     */
    default float getPitch() {
        throw new PrismException.NotImplemented("getPitch is not implemented");
    }

    /**
     * Refreshes the list of available voices.
     */
    default void refreshVoices() {
        throw new PrismException.NotImplemented("refreshVoices is not implemented");
    }

    /**
     * Returns the number of available voices.
     *
     * @return non-negative voice count
     */
    default int getVoicesCount() {
        throw new PrismException.NotImplemented("getVoicesCount is not implemented");
    }

    /**
     * Returns the name of the voice at the given index.
     *
     * @param voiceIndex 0-based voice index
     * @return non-null voice name (must not contain NUL characters)
     */
    default String getVoiceName(int voiceIndex) {
        throw new PrismException.NotImplemented("getVoiceName is not implemented");
    }

    /**
     * Returns the BCP-47 language tag of the voice at the given index.
     *
     * @param voiceIndex 0-based voice index
     * @return non-null voice language tag (must not contain NUL characters)
     */
    default String getVoiceLanguage(int voiceIndex) {
        throw new PrismException.NotImplemented("getVoiceLanguage is not implemented");
    }

    /**
     * Selects the active voice by index.
     *
     * @param voiceIndex 0-based voice index
     */
    default void setVoice(int voiceIndex) {
        throw new PrismException.NotImplemented("setVoice is not implemented");
    }

    /**
     * Returns the index of the active voice.
     *
     * @return 0-based active voice index
     */
    default int getVoice() {
        throw new PrismException.NotImplemented("getVoice is not implemented");
    }

    /**
     * Returns the number of audio channels produced by this backend.
     *
     * @return non-negative channel count
     */
    default int getChannels() {
        throw new PrismException.NotImplemented("getChannels is not implemented");
    }

    /**
     * Returns the audio sample rate in Hz.
     *
     * @return non-negative sample rate in Hz
     */
    default int getSampleRate() {
        throw new PrismException.NotImplemented("getSampleRate is not implemented");
    }

    /**
     * Returns the native audio bit depth.
     *
     * @return non-negative bit depth
     */
    default int getBitDepth() {
        throw new PrismException.NotImplemented("getBitDepth is not implemented");
    }

    /**
     * Releases any resources held by this backend instance when destroyed by PRISM.
     * <p>
     * Note that this method may be called on an instance whose {@link #initialize()} method
     * was never called (for example, instances created by PRISM's availability poll thread).
     */
    @Override
    default void close() {
    }
}
