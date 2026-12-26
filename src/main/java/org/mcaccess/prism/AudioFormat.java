package org.mcaccess.prism;

/**
 * Audio format parameters reported by a speech synthesis {@link Backend}.
 * <p>
 * Note that {@code bitDepth} reflects the backend's native synthesis format; samples delivered
 * by {@link Backend#speakToMemory(String, AudioCallback)} are always normalized 32-bit floats
 * in {@code [-1.0, 1.0]}.
 *
 * @param channels   number of audio channels (typically 1 for mono or 2 for stereo)
 * @param sampleRate audio sample rate in Hz (e.g. 22050, 44100)
 * @param bitDepth   native audio bit depth (e.g. 16)
 */
public record AudioFormat(int channels, int sampleRate, int bitDepth) {
    /**
     * Validates non-negative audio format parameters.
     */
    public AudioFormat {
        if (channels < 0) {
            throw new IllegalArgumentException("channels must be non-negative: " + channels);
        }
        if (sampleRate < 0) {
            throw new IllegalArgumentException("sampleRate must be non-negative: " + sampleRate);
        }
        if (bitDepth < 0) {
            throw new IllegalArgumentException("bitDepth must be non-negative: " + bitDepth);
        }
    }
}
