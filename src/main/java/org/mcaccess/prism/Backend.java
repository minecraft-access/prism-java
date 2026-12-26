package org.mcaccess.prism;

import org.mcaccess.prism.natives.PrismAudioCallback;
import org.mcaccess.prism.natives.prism_h;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.ref.Cleaner;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Represents an active PRISM speech or screen reader backend instance.
 * <p>
 * Individual backend instances are not thread-safe for concurrent speech or state operations
 * in the underlying native library; callers using the same {@code Backend} from multiple
 * threads must synchronize externally. Concurrent {@link #close()} calls are guarded against
 * in-flight native calls via an internal read/write lock, and unclosed instances are also
 * registered with a {@link Cleaner} safety net.
 */
public final class Backend implements AutoCloseable {
    private final Context owner;
    private final MemorySegment handle;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Cleaner.Cleanable cleanable;
    private volatile boolean closed = false;

    private static final class NativeState implements Runnable {
        private final MemorySegment handle;
        private final AtomicBoolean freed = new AtomicBoolean(false);

        NativeState(MemorySegment handle) {
            this.handle = handle;
        }

        @Override
        public void run() {
            if (freed.compareAndSet(false, true) && !NativeUtils.isNull(handle)) {
                prism_h.prism_backend_free(handle);
            }
        }
    }

    Backend(Context owner, MemorySegment handle, boolean alreadyInitialized) {
        Objects.requireNonNull(owner, "Owning context must not be null");
        if (NativeUtils.isNull(handle)) {
            throw new IllegalArgumentException("Backend handle must not be NULL");
        }
        NativeUtils.ensureLoaded();

        if (!alreadyInitialized) {
            int res = prism_h.prism_backend_initialize(handle);
            if (res != prism_h.PRISM_OK() && res != prism_h.PRISM_ERROR_ALREADY_INITIALIZED()) {
                prism_h.prism_backend_free(handle);
                PrismException.throwIfError(res);
            }
        }

        this.owner = owner;
        this.handle = handle;
        this.cleanable = NativeUtils.CLEANER.register(this, new NativeState(handle));
        this.owner.registerChild(this);
    }

    /**
     * Gets the name of the backend.
     *
     * @return backend name
     */
    public String getName() {
        lock.readLock().lock();
        try {
            checkClosed();
            MemorySegment namePtr = prism_h.prism_backend_name(handle);
            return NativeUtils.readCString(namePtr);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the feature flags supported by this backend.
     *
     * @return backend features
     */
    public BackendFeatures getFeatures() {
        lock.readLock().lock();
        try {
            checkClosed();
            long features = prism_h.prism_backend_get_features(handle);
            return BackendFeatures.fromBits(features);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Synthesizes and speaks text out loud through the backend.
     *
     * @param text      the text to speak
     * @param interrupt whether to interrupt ongoing speech
     */
    public void speak(String text, boolean interrupt) {
        NativeUtils.validateNonEmptyCString(text, "Text");
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment textSeg = arena.allocateFrom(text);
                int res = prism_h.prism_backend_speak(handle, textSeg, interrupt);
                PrismException.throwIfError(res);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Synthesizes and speaks text out loud without interrupting ongoing speech.
     *
     * @param text the text to speak
     */
    public void speak(String text) {
        speak(text, false);
    }

    /**
     * Synthesizes text directly to memory PCM audio samples.
     *
     * @param text     the text to synthesize
     * @param callback consumer called with audio sample data
     */
    public void speakToMemory(String text, AudioCallback callback) {
        NativeUtils.validateNonEmptyCString(text, "Text");
        Objects.requireNonNull(callback, "callback must not be null");

        AtomicReference<Throwable> callbackError = new AtomicReference<>();
        lock.readLock().lock();
        try {
            checkClosed();
            // Audio callbacks may be invoked from a native worker thread, so use a shared arena.
            try (Arena arena = Arena.ofShared()) {
                MemorySegment textSeg = arena.allocateFrom(text);

                PrismAudioCallback.Function callbackFunc = (userdata, samplesPtr, sampleCount, channels, sampleRate) -> {
                    if (callbackError.get() != null) {
                        return;
                    }
                    try {
                        int count = Math.toIntExact(sampleCount);
                        float[] samples = new float[count];
                        if (count > 0 && !NativeUtils.isNull(samplesPtr)) {
                            long byteCount = (long) count * Float.BYTES;
                            MemorySegment src = samplesPtr.byteSize() >= byteCount
                                    ? samplesPtr
                                    : samplesPtr.reinterpret(byteCount);
                            MemorySegment.copy(src, ValueLayout.JAVA_FLOAT, 0, samples, 0, count);
                        }
                        callback.onAudioData(samples, Math.toIntExact(channels), Math.toIntExact(sampleRate));
                    } catch (Throwable t) {
                        callbackError.compareAndSet(null, t);
                    }
                };

                MemorySegment callbackStub = PrismAudioCallback.allocate(callbackFunc, arena);
                int res = prism_h.prism_backend_speak_to_memory(handle, textSeg, callbackStub, MemorySegment.NULL);
                Throwable error = callbackError.get();
                if (error != null) {
                    switch (error) {
                        case RuntimeException re -> throw re;
                        case Error err -> throw err;
                        default -> throw new RuntimeException(error);
                    }
                }
                PrismException.throwIfError(res);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Sends text to a connected refreshable Braille display.
     *
     * @param text the text to display in Braille
     */
    public void braille(String text) {
        NativeUtils.validateNonEmptyCString(text, "Text");
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment textSeg = arena.allocateFrom(text);
                int res = prism_h.prism_backend_braille(handle, textSeg);
                PrismException.throwIfError(res);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Outputs text simultaneously to speech and braille if supported.
     *
     * @param text      the text to output
     * @param interrupt whether to interrupt ongoing speech
     */
    public void output(String text, boolean interrupt) {
        NativeUtils.validateNonEmptyCString(text, "Text");
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment textSeg = arena.allocateFrom(text);
                int res = prism_h.prism_backend_output(handle, textSeg, interrupt);
                PrismException.throwIfError(res);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Outputs text simultaneously to speech and braille without interrupting.
     *
     * @param text the text to output
     */
    public void output(String text) {
        output(text, false);
    }

    /**
     * Stops current speech output immediately.
     */
    public void stop() {
        lock.readLock().lock();
        try {
            checkClosed();
            int res = prism_h.prism_backend_stop(handle);
            PrismException.throwIfError(res);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Pauses ongoing speech synthesis and playback.
     */
    public void pause() {
        lock.readLock().lock();
        try {
            checkClosed();
            int res = prism_h.prism_backend_pause(handle);
            PrismException.throwIfError(res);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Resumes paused speech playback.
     */
    public void resume() {
        lock.readLock().lock();
        try {
            checkClosed();
            int res = prism_h.prism_backend_resume(handle);
            PrismException.throwIfError(res);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Checks if the backend is currently speaking.
     *
     * @return {@code true} if speaking, {@code false} otherwise
     */
    public boolean isSpeaking() {
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outSpeaking = arena.allocate(ValueLayout.JAVA_BOOLEAN);
                int res = prism_h.prism_backend_is_speaking(handle, outSpeaking);
                PrismException.throwIfError(res);
                return outSpeaking.get(ValueLayout.JAVA_BOOLEAN, 0);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Sets speech volume level.
     *
     * @param volume normalized volume level between 0.0 and 1.0
     */
    public void setVolume(float volume) {
        if (!Float.isFinite(volume) || volume < 0.0f || volume > 1.0f) {
            throw new PrismException.RangeOutOfBounds("Volume must be between 0.0 and 1.0");
        }
        lock.readLock().lock();
        try {
            checkClosed();
            int res = prism_h.prism_backend_set_volume(handle, volume);
            PrismException.throwIfError(res);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets current speech volume level.
     *
     * @return current normalized volume between 0.0 and 1.0
     */
    public float getVolume() {
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outVolume = arena.allocate(ValueLayout.JAVA_FLOAT);
                int res = prism_h.prism_backend_get_volume(handle, outVolume);
                PrismException.throwIfError(res);
                return outVolume.get(ValueLayout.JAVA_FLOAT, 0);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Sets speech rate / speed.
     *
     * @param rate normalized speech rate between 0.0 and 1.0 (0.5 is normal rate)
     */
    public void setRate(float rate) {
        if (!Float.isFinite(rate) || rate < 0.0f || rate > 1.0f) {
            throw new PrismException.RangeOutOfBounds("Rate must be between 0.0 and 1.0");
        }
        lock.readLock().lock();
        try {
            checkClosed();
            int res = prism_h.prism_backend_set_rate(handle, rate);
            PrismException.throwIfError(res);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets current speech rate.
     *
     * @return current normalized speech rate between 0.0 and 1.0
     */
    public float getRate() {
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outRate = arena.allocate(ValueLayout.JAVA_FLOAT);
                int res = prism_h.prism_backend_get_rate(handle, outRate);
                PrismException.throwIfError(res);
                return outRate.get(ValueLayout.JAVA_FLOAT, 0);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Sets speech pitch.
     *
     * @param pitch normalized speech pitch between 0.0 and 1.0 (0.5 is normal pitch)
     */
    public void setPitch(float pitch) {
        if (!Float.isFinite(pitch) || pitch < 0.0f || pitch > 1.0f) {
            throw new PrismException.RangeOutOfBounds("Pitch must be between 0.0 and 1.0");
        }
        lock.readLock().lock();
        try {
            checkClosed();
            int res = prism_h.prism_backend_set_pitch(handle, pitch);
            PrismException.throwIfError(res);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets current speech pitch.
     *
     * @return current normalized speech pitch between 0.0 and 1.0
     */
    public float getPitch() {
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outPitch = arena.allocate(ValueLayout.JAVA_FLOAT);
                int res = prism_h.prism_backend_get_pitch(handle, outPitch);
                PrismException.throwIfError(res);
                return outPitch.get(ValueLayout.JAVA_FLOAT, 0);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Refreshes the list of available voices.
     */
    public void refreshVoices() {
        lock.readLock().lock();
        try {
            checkClosed();
            int res = prism_h.prism_backend_refresh_voices(handle);
            PrismException.throwIfError(res);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the number of available voices for this backend.
     *
     * @return number of voices
     */
    public int getVoicesCount() {
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outCount = arena.allocate(prism_h.C_LONG_LONG);
                int res = prism_h.prism_backend_count_voices(handle, outCount);
                PrismException.throwIfError(res);
                return Math.toIntExact(outCount.get(prism_h.C_LONG_LONG, 0));
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the human-readable name of a voice by its index.
     *
     * @param voiceIndex 0-based voice index
     * @return voice name
     */
    public String getVoiceName(int voiceIndex) {
        if (voiceIndex < 0) {
            throw new PrismException.RangeOutOfBounds("Voice index must be non-negative: " + voiceIndex);
        }
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outName = arena.allocate(prism_h.C_POINTER);
                int res = prism_h.prism_backend_get_voice_name(handle, voiceIndex, outName);
                PrismException.throwIfError(res);
                MemorySegment ptr = outName.get(prism_h.C_POINTER, 0);
                return NativeUtils.readCString(ptr);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the BCP-47 language tag of a voice by its index.
     *
     * @param voiceIndex 0-based voice index
     * @return voice language code (e.g. "en-US")
     */
    public String getVoiceLanguage(int voiceIndex) {
        if (voiceIndex < 0) {
            throw new PrismException.RangeOutOfBounds("Voice index must be non-negative: " + voiceIndex);
        }
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outLang = arena.allocate(prism_h.C_POINTER);
                int res = prism_h.prism_backend_get_voice_language(handle, voiceIndex, outLang);
                PrismException.throwIfError(res);
                MemorySegment ptr = outLang.get(prism_h.C_POINTER, 0);
                return NativeUtils.readCString(ptr);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Sets the active voice by index.
     *
     * @param voiceIndex 0-based voice index
     */
    public void setVoice(int voiceIndex) {
        if (voiceIndex < 0) {
            throw new PrismException.RangeOutOfBounds("Voice index must be non-negative: " + voiceIndex);
        }
        lock.readLock().lock();
        try {
            checkClosed();
            int res = prism_h.prism_backend_set_voice(handle, voiceIndex);
            PrismException.throwIfError(res);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the index of the currently active voice.
     *
     * @return active voice index
     */
    public int getVoice() {
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outVoice = arena.allocate(prism_h.C_LONG_LONG);
                int res = prism_h.prism_backend_get_voice(handle, outVoice);
                PrismException.throwIfError(res);
                return Math.toIntExact(outVoice.get(prism_h.C_LONG_LONG, 0));
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the number of audio channels produced by this backend.
     *
     * @return channel count (1 for mono, 2 for stereo)
     */
    public int getChannels() {
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outChannels = arena.allocate(prism_h.C_LONG_LONG);
                int res = prism_h.prism_backend_get_channels(handle, outChannels);
                PrismException.throwIfError(res);
                return Math.toIntExact(outChannels.get(prism_h.C_LONG_LONG, 0));
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the audio sample rate produced by this backend.
     *
     * @return sample rate in Hz (e.g. 44100)
     */
    public int getSampleRate() {
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outSampleRate = arena.allocate(prism_h.C_LONG_LONG);
                int res = prism_h.prism_backend_get_sample_rate(handle, outSampleRate);
                PrismException.throwIfError(res);
                return Math.toIntExact(outSampleRate.get(prism_h.C_LONG_LONG, 0));
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the bit depth of the audio produced by this backend.
     *
     * @return bit depth (e.g. 16, 32)
     */
    public int getBitDepth() {
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outBitDepth = arena.allocate(prism_h.C_LONG_LONG);
                int res = prism_h.prism_backend_get_bit_depth(handle, outBitDepth);
                PrismException.throwIfError(res);
                return Math.toIntExact(outBitDepth.get(prism_h.C_LONG_LONG, 0));
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public void close() {
        boolean shouldUnregister = false;
        lock.writeLock().lock();
        try {
            if (!closed) {
                closed = true;
                cleanable.clean();
                shouldUnregister = true;
            }
        } finally {
            lock.writeLock().unlock();
        }
        if (shouldUnregister) {
            owner.unregisterChild(this);
        }
    }

    /**
     * Checks whether this backend instance has been closed.
     *
     * @return {@code true} if closed, {@code false} otherwise
     */
    public boolean isClosed() {
        return closed;
    }

    private void checkClosed() {
        if (closed) {
            throw new IllegalStateException("Backend is already closed");
        }
    }
}
