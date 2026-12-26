package org.mcaccess.prism;

import java.util.Objects;

/**
 * Buffered PCM audio synthesized by {@link Backend#speakToMemory(String)}.
 *
 * @param samples    interleaved 32-bit floating-point PCM samples normalized to {@code [-1.0, 1.0]}
 * @param channels   number of audio channels (e.g. 1 for mono, 2 for stereo)
 * @param sampleRate audio sample rate in Hz
 */
public record AudioData(float[] samples, int channels, int sampleRate) {
    /**
     * Validates non-null sample buffer.
     */
    public AudioData {
        Objects.requireNonNull(samples, "samples must not be null");
    }

    /**
     * Returns the number of audio frames ({@code samples.length / channels}), or {@code 0} if
     * {@code channels <= 0}.
     *
     * @return frame count
     */
    public int frameCount() {
        return channels > 0 ? samples.length / channels : 0;
    }
}
