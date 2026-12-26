package org.mcaccess.prism;

import java.util.Arrays;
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
     * Validates non-null sample buffer and non-negative format parameters.
     */
    public AudioData {
        Objects.requireNonNull(samples, "samples must not be null");
        if (channels < 0) {
            throw new IllegalArgumentException("channels must be non-negative: " + channels);
        }
        if (sampleRate < 0) {
            throw new IllegalArgumentException("sampleRate must be non-negative: " + sampleRate);
        }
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

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        return obj instanceof AudioData other
                && channels == other.channels
                && sampleRate == other.sampleRate
                && Arrays.equals(samples, other.samples);
    }

    @Override
    public int hashCode() {
        int result = Arrays.hashCode(samples);
        result = 31 * result + Integer.hashCode(channels);
        result = 31 * result + Integer.hashCode(sampleRate);
        return result;
    }

    @Override
    public String toString() {
        return "AudioData[samplesLength=" + samples.length
                + ", channels=" + channels
                + ", sampleRate=" + sampleRate + "]";
    }
}
