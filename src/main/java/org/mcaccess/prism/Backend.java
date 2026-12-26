package org.mcaccess.prism;

import org.mcaccess.prism.natives.PrismNative;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.ref.Cleaner;
import java.lang.ref.Reference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Represents an initialized PRISM speech or screen reader backend instance.
 * <p>
 * {@code Backend} instances are owned independently of the {@link Context} that created or
 * acquired them and remain valid even after that {@code Context} is closed. Callers should
 * keep a reference and leave the backend open for as long as speech is expected to continue,
 * and close it via {@link #close()} (or {@code try-with-resources}) when finished.
 * <p>
 * Operations on a single {@code Backend} object are serialized via an internal lock to prevent
 * undefined behavior in the underlying non-thread-safe native backend. Note, however, that
 * multiple {@code Backend} handles obtained via {@link Context#acquire(BackendId)},
 * {@link Context#acquireBest()}, or {@link Context#get(BackendId)} share one underlying native
 * instance; callers using distinct handles to the same shared backend concurrently from multiple
 * threads must synchronize externally.
 */
public final class Backend implements AutoCloseable {
    private final MemorySegment handle;
    private final ReentrantLock lock = new ReentrantLock();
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
                PrismNative.prismBackendFree(handle);
            }
        }
    }

    Backend(MemorySegment handle, boolean alreadyInitialized) {
        if (NativeUtils.isNull(handle)) {
            throw new IllegalArgumentException("Backend handle must not be NULL");
        }
        NativeUtils.ensureLoaded();

        boolean freed = false;
        try {
            if (!alreadyInitialized) {
                int res = PrismNative.prismBackendInitialize(handle);
                if (res != PrismError.OK.code() && res != PrismError.ALREADY_INITIALIZED.code()) {
                    freed = true;
                    PrismNative.prismBackendFree(handle);
                    PrismException.throwIfError(res);
                }
            }

            this.handle = handle;
            this.cleanable = NativeUtils.CLEANER.register(this, new NativeState(handle));
        } catch (Throwable t) {
            if (!freed) {
                PrismNative.prismBackendFree(handle);
            }
            throw t;
        }
    }

    /**
     * Gets the name of the backend.
     *
     * @return backend name
     */
    public String getName() {
        lock.lock();
        try {
            checkClosed();
            MemorySegment namePtr = PrismNative.prismBackendName(handle);
            return NativeUtils.readCString(namePtr);
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Gets the feature flags supported by this backend.
     * <p>
     * Note that querying features may perform lightweight runtime availability probes; callers
     * should cache the result if only static capability flags are needed.
     *
     * @return backend features
     */
    public BackendFeatures getFeatures() {
        lock.lock();
        try {
            checkClosed();
            long features = PrismNative.prismBackendGetFeatures(handle);
            return BackendFeatures.fromBits(features);
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Synthesizes and speaks text out loud through the backend.
     *
     * @param text      the text to speak
     * @param interrupt whether to interrupt ongoing speech
     */
    public void speak(String text, boolean interrupt) {
        lock.lock();
        try {
            checkClosed();
            NativeUtils.validateNonEmptyCString(text, "Text");
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment textSeg = arena.allocateFrom(text);
                int res = PrismNative.prismBackendSpeak(handle, textSeg, interrupt);
                PrismException.throwIfError(res);
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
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
     * Synthesizes text directly to memory PCM audio samples delivered incrementally to {@code callback}.
     * <p>
     * This method is synchronous and returns only after all audio has been delivered. The callback
     * may be invoked from a native worker thread and must not call methods on this {@code Backend}.
     *
     * @param text     the text to synthesize
     * @param callback consumer called with audio sample chunks
     */
    public void speakToMemory(String text, AudioCallback callback) {
        AtomicReference<Throwable> callbackError = new AtomicReference<>();

        lock.lock();
        try {
            checkClosed();
            Objects.requireNonNull(callback, "callback must not be null");
            NativeUtils.validateNonEmptyCString(text, "Text");

            // Use an automatic arena for the upcall stub so native worker threads can invoke it
            // without incurring the JVM-wide handshake of closing a shared arena on every utterance.
            Arena callbackArena = Arena.ofAuto();
            try (Arena textArena = Arena.ofConfined()) {
                MemorySegment textSeg = textArena.allocateFrom(text);
                MemorySegment callbackStub = PrismNative.allocateAudioCallback(
                        (userdata, samplesPtr, sampleCount, channels, sampleRate) -> {
                            if (callbackError.get() != null) {
                                return;
                            }
                            try {
                                if (sampleCount < 0L || sampleCount > Integer.MAX_VALUE) {
                                    throw new PrismException.InvalidAudioFormat(
                                            "Audio chunk sample count out of range: " + Long.toUnsignedString(sampleCount)
                                    );
                                }
                                if (channels < 0L || channels > Integer.MAX_VALUE) {
                                    throw new PrismException.InvalidAudioFormat(
                                            "Audio channel count out of range: " + Long.toUnsignedString(channels)
                                    );
                                }
                                if (sampleRate < 0L || sampleRate > Integer.MAX_VALUE) {
                                    throw new PrismException.InvalidAudioFormat(
                                            "Audio sample rate out of range: " + Long.toUnsignedString(sampleRate)
                                    );
                                }
                                int count = (int) sampleCount;
                                float[] samples = new float[count];
                                if (count > 0) {
                                    if (NativeUtils.isNull(samplesPtr)) {
                                        throw new PrismException.InvalidAudioFormat(
                                                "Native backend delivered null audio buffer with non-zero sample count"
                                        );
                                    }
                                    long byteCount = (long) count * Float.BYTES;
                                    MemorySegment src = samplesPtr.byteSize() >= byteCount
                                            ? samplesPtr
                                            : samplesPtr.reinterpret(byteCount);
                                    MemorySegment.copy(src, ValueLayout.JAVA_FLOAT, 0, samples, 0, count);
                                }
                                callback.onAudioData(samples, (int) channels, (int) sampleRate);
                            } catch (Throwable t) {
                                callbackError.compareAndSet(null, t);
                            }
                        },
                        callbackArena
                );

                int res;
                try {
                    res = PrismNative.prismBackendSpeakToMemory(handle, textSeg, callbackStub, MemorySegment.NULL);
                } finally {
                    Reference.reachabilityFence(callbackArena);
                    Reference.reachabilityFence(callbackStub);
                }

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
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Synthesizes text to memory and returns all accumulated PCM audio samples in an {@link AudioData} record.
     *
     * @param text the text to synthesize
     * @return synthesized PCM audio buffer and format metadata
     */
    public AudioData speakToMemory(String text) {
        List<float[]> chunks = new ArrayList<>();
        long[] meta = new long[3]; // [0] totalSamples, [1] channels, [2] sampleRate
        Object chunkLock = new Object();

        speakToMemory(text, (samples, channels, sampleRate) -> {
            synchronized (chunkLock) {
                meta[1] = channels;
                meta[2] = sampleRate;
                if (samples.length > 0) {
                    chunks.add(samples);
                    meta[0] += samples.length;
                }
            }
        });

        synchronized (chunkLock) {
            int total = Math.toIntExact(meta[0]);
            float[] combined = total == 0 ? new float[0] : new float[total];
            int offset = 0;
            for (float[] chunk : chunks) {
                System.arraycopy(chunk, 0, combined, offset, chunk.length);
                offset += chunk.length;
            }
            return new AudioData(combined, (int) meta[1], (int) meta[2]);
        }
    }

    /**
     * Sends text to a connected refreshable Braille display.
     *
     * @param text the text to display in Braille
     */
    public void braille(String text) {
        lock.lock();
        try {
            checkClosed();
            NativeUtils.validateNonEmptyCString(text, "Text");
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment textSeg = arena.allocateFrom(text);
                int res = PrismNative.prismBackendBraille(handle, textSeg);
                PrismException.throwIfError(res);
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Outputs text simultaneously to speech and braille if supported.
     *
     * @param text      the text to output
     * @param interrupt whether to interrupt ongoing speech
     */
    public void output(String text, boolean interrupt) {
        lock.lock();
        try {
            checkClosed();
            NativeUtils.validateNonEmptyCString(text, "Text");
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment textSeg = arena.allocateFrom(text);
                int res = PrismNative.prismBackendOutput(handle, textSeg, interrupt);
                PrismException.throwIfError(res);
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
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
        lock.lock();
        try {
            checkClosed();
            int res = PrismNative.prismBackendStop(handle);
            PrismException.throwIfError(res);
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Pauses ongoing speech synthesis and playback.
     */
    public void pause() {
        lock.lock();
        try {
            checkClosed();
            int res = PrismNative.prismBackendPause(handle);
            PrismException.throwIfError(res);
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Resumes paused speech playback.
     */
    public void resume() {
        lock.lock();
        try {
            checkClosed();
            int res = PrismNative.prismBackendResume(handle);
            PrismException.throwIfError(res);
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Checks if the backend is currently speaking.
     *
     * @return {@code true} if speaking, {@code false} otherwise
     */
    public boolean isSpeaking() {
        lock.lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outSpeaking = arena.allocate(PrismNative.C_BOOL);
                int res = PrismNative.prismBackendIsSpeaking(handle, outSpeaking);
                PrismException.throwIfError(res);
                return outSpeaking.get(PrismNative.C_BOOL, 0);
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Sets speech volume level.
     *
     * @param volume normalized volume level between 0.0 and 1.0
     */
    public void setVolume(float volume) {
        lock.lock();
        try {
            checkClosed();
            if (!Float.isFinite(volume) || volume < 0.0f || volume > 1.0f) {
                throw new PrismException.RangeOutOfBounds("Volume must be between 0.0 and 1.0");
            }
            int res = PrismNative.prismBackendSetVolume(handle, volume);
            PrismException.throwIfError(res);
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Gets current speech volume level.
     *
     * @return current normalized volume between 0.0 and 1.0
     */
    public float getVolume() {
        lock.lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outVolume = arena.allocate(PrismNative.C_FLOAT);
                int res = PrismNative.prismBackendGetVolume(handle, outVolume);
                PrismException.throwIfError(res);
                return outVolume.get(PrismNative.C_FLOAT, 0);
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Sets speech rate / speed.
     *
     * @param rate normalized speech rate between 0.0 and 1.0 (0.5 is normal rate)
     */
    public void setRate(float rate) {
        lock.lock();
        try {
            checkClosed();
            if (!Float.isFinite(rate) || rate < 0.0f || rate > 1.0f) {
                throw new PrismException.RangeOutOfBounds("Rate must be between 0.0 and 1.0");
            }
            int res = PrismNative.prismBackendSetRate(handle, rate);
            PrismException.throwIfError(res);
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Gets current speech rate.
     *
     * @return current normalized speech rate between 0.0 and 1.0
     */
    public float getRate() {
        lock.lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outRate = arena.allocate(PrismNative.C_FLOAT);
                int res = PrismNative.prismBackendGetRate(handle, outRate);
                PrismException.throwIfError(res);
                return outRate.get(PrismNative.C_FLOAT, 0);
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Sets speech pitch.
     *
     * @param pitch normalized speech pitch between 0.0 and 1.0 (0.5 is normal pitch)
     */
    public void setPitch(float pitch) {
        lock.lock();
        try {
            checkClosed();
            if (!Float.isFinite(pitch) || pitch < 0.0f || pitch > 1.0f) {
                throw new PrismException.RangeOutOfBounds("Pitch must be between 0.0 and 1.0");
            }
            int res = PrismNative.prismBackendSetPitch(handle, pitch);
            PrismException.throwIfError(res);
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Gets current speech pitch.
     *
     * @return current normalized speech pitch between 0.0 and 1.0
     */
    public float getPitch() {
        lock.lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outPitch = arena.allocate(PrismNative.C_FLOAT);
                int res = PrismNative.prismBackendGetPitch(handle, outPitch);
                PrismException.throwIfError(res);
                return outPitch.get(PrismNative.C_FLOAT, 0);
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Refreshes the list of available voices.
     */
    public void refreshVoices() {
        lock.lock();
        try {
            checkClosed();
            int res = PrismNative.prismBackendRefreshVoices(handle);
            PrismException.throwIfError(res);
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Gets the number of available voices for this backend.
     *
     * @return number of voices
     */
    public int getVoicesCount() {
        lock.lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outCount = arena.allocate(PrismNative.C_SIZE_T);
                int res = PrismNative.prismBackendCountVoices(handle, outCount);
                PrismException.throwIfError(res);
                return Math.toIntExact(PrismNative.readSizeT(outCount, 0));
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Gets the human-readable name of a voice by its index.
     *
     * @param voiceIndex 0-based voice index
     * @return voice name
     */
    public String getVoiceName(int voiceIndex) {
        lock.lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outName = arena.allocate(PrismNative.C_POINTER);
                long nativeIndex = voiceIndex < 0 ? -1L : voiceIndex;
                int res = PrismNative.prismBackendGetVoiceName(handle, nativeIndex, outName);
                PrismException.throwIfError(res);
                MemorySegment ptr = outName.get(PrismNative.C_POINTER, 0);
                return NativeUtils.readCString(ptr);
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Gets the BCP-47 language tag of a voice by its index.
     *
     * @param voiceIndex 0-based voice index
     * @return voice language code (e.g. "en-US")
     */
    public String getVoiceLanguage(int voiceIndex) {
        lock.lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outLang = arena.allocate(PrismNative.C_POINTER);
                long nativeIndex = voiceIndex < 0 ? -1L : voiceIndex;
                int res = PrismNative.prismBackendGetVoiceLanguage(handle, nativeIndex, outLang);
                PrismException.throwIfError(res);
                MemorySegment ptr = outLang.get(PrismNative.C_POINTER, 0);
                return NativeUtils.readCString(ptr);
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Enumerates all available voices on this backend.
     *
     * @return unmodifiable list of {@link Voice} descriptors
     */
    public List<Voice> getVoices() {
        lock.lock();
        try {
            checkClosed();
            int count = getVoicesCount();
            List<Voice> voices = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                voices.add(new Voice(i, getVoiceName(i), getVoiceLanguage(i)));
            }
            return List.copyOf(voices);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Finds the first voice whose name contains {@code pattern} (case-insensitive).
     *
     * @param pattern non-empty substring to match against voice names
     * @return optional containing the first matching {@link Voice}
     */
    public Optional<Voice> findVoice(String pattern) {
        lock.lock();
        try {
            checkClosed();
            Objects.requireNonNull(pattern, "pattern must not be null");
            if (pattern.isEmpty()) {
                return Optional.empty();
            }
            String lower = pattern.toLowerCase(Locale.ROOT);
            int count = getVoicesCount();
            for (int i = 0; i < count; i++) {
                String name = getVoiceName(i);
                if (name.toLowerCase(Locale.ROOT).contains(lower)) {
                    return Optional.of(new Voice(i, name, getVoiceLanguage(i)));
                }
            }
            return Optional.empty();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Finds the first voice whose language tag starts with {@code languagePrefix} (case-insensitive).
     *
     * @param languagePrefix non-empty language prefix (e.g. {@code "en"} or {@code "en-US"})
     * @return optional containing the first matching {@link Voice}
     */
    public Optional<Voice> findVoiceByLanguage(String languagePrefix) {
        lock.lock();
        try {
            checkClosed();
            Objects.requireNonNull(languagePrefix, "languagePrefix must not be null");
            if (languagePrefix.isEmpty()) {
                return Optional.empty();
            }
            String lower = languagePrefix.toLowerCase(Locale.ROOT);
            int count = getVoicesCount();
            for (int i = 0; i < count; i++) {
                String lang = getVoiceLanguage(i);
                if (lang.toLowerCase(Locale.ROOT).startsWith(lower)) {
                    return Optional.of(new Voice(i, getVoiceName(i), lang));
                }
            }
            return Optional.empty();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Sets the active voice by index.
     *
     * @param voiceIndex 0-based voice index
     */
    public void setVoice(int voiceIndex) {
        lock.lock();
        try {
            checkClosed();
            long nativeIndex = voiceIndex < 0 ? -1L : voiceIndex;
            int res = PrismNative.prismBackendSetVoice(handle, nativeIndex);
            PrismException.throwIfError(res);
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Gets the index of the currently active voice.
     *
     * @return active voice index
     */
    public int getVoice() {
        lock.lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outVoice = arena.allocate(PrismNative.C_SIZE_T);
                int res = PrismNative.prismBackendGetVoice(handle, outVoice);
                PrismException.throwIfError(res);
                return Math.toIntExact(PrismNative.readSizeT(outVoice, 0));
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Gets the number of audio channels produced by this backend.
     *
     * @return channel count (1 for mono, 2 for stereo)
     */
    public int getChannels() {
        lock.lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outChannels = arena.allocate(PrismNative.C_SIZE_T);
                int res = PrismNative.prismBackendGetChannels(handle, outChannels);
                PrismException.throwIfError(res);
                return Math.toIntExact(PrismNative.readSizeT(outChannels, 0));
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Gets the audio sample rate produced by this backend.
     *
     * @return sample rate in Hz (e.g. 44100)
     */
    public int getSampleRate() {
        lock.lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outSampleRate = arena.allocate(PrismNative.C_SIZE_T);
                int res = PrismNative.prismBackendGetSampleRate(handle, outSampleRate);
                PrismException.throwIfError(res);
                return Math.toIntExact(PrismNative.readSizeT(outSampleRate, 0));
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Gets the native bit depth of the audio produced by this backend.
     *
     * @return bit depth (e.g. 16, 32)
     */
    public int getBitDepth() {
        lock.lock();
        try {
            checkClosed();
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment outBitDepth = arena.allocate(PrismNative.C_SIZE_T);
                int res = PrismNative.prismBackendGetBitDepth(handle, outBitDepth);
                PrismException.throwIfError(res);
                return Math.toIntExact(PrismNative.readSizeT(outBitDepth, 0));
            }
        } finally {
            Reference.reachabilityFence(this);
            lock.unlock();
        }
    }

    /**
     * Gets the combined audio format (channels, sample rate, and native bit depth) for this backend.
     *
     * @return audio format metadata
     */
    public AudioFormat getAudioFormat() {
        lock.lock();
        try {
            checkClosed();
            return new AudioFormat(getChannels(), getSampleRate(), getBitDepth());
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void close() {
        lock.lock();
        try {
            if (!closed) {
                closed = true;
                cleanable.clean();
            }
        } finally {
            lock.unlock();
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
