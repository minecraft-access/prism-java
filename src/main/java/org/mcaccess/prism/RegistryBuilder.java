package org.mcaccess.prism;

import org.mcaccess.prism.natives.PrismAudioCallback;
import org.mcaccess.prism.natives.PrismBackendVTable;
import org.mcaccess.prism.natives.prism_h;
import org.mcaccess.prism.natives.prism_registry_builder_add_backend$userdata_free;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.ref.Cleaner;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;

/**
 * Builder for creating a custom {@link Registry} containing compiled-in backends,
 * custom Java {@link CustomBackend} implementations, and native PRISM plugin shared libraries.
 */
public final class RegistryBuilder implements AutoCloseable {
    private static final AtomicLong NEXT_REGISTRATION_ID = new AtomicLong(1L);
    private static final AtomicLong NEXT_INSTANCE_ID = new AtomicLong(1L);
    private static final ConcurrentHashMap<Long, CustomRegistration> LIVE_REGISTRATIONS = new ConcurrentHashMap<>();
    private static final MemorySegment USERDATA_FREE_STUB = prism_registry_builder_add_backend$userdata_free.allocate(
            userdata -> {
                try {
                    if (!NativeUtils.isNull(userdata)) {
                        CustomRegistration reg = LIVE_REGISTRATIONS.remove(userdata.address());
                        if (reg != null) {
                            reg.close();
                        }
                    }
                } catch (Throwable ignored) {
                    // Never allow exceptions to escape an FFM upcall stub into native code
                }
            },
            Arena.global()
    );

    private final MemorySegment handle;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Cleaner.Cleanable cleanable;
    private volatile boolean closed = false;
    private volatile boolean frozen = false;

    private static final class NativeState implements Runnable {
        private final MemorySegment handle;
        private final AtomicBoolean freed = new AtomicBoolean(false);

        NativeState(MemorySegment handle) {
            this.handle = handle;
        }

        @Override
        public void run() {
            if (freed.compareAndSet(false, true) && !NativeUtils.isNull(handle)) {
                prism_h.prism_registry_builder_free(handle);
            }
        }
    }

    /**
     * Creates a new registry builder initialized with all compiled-in PRISM backends.
     */
    public RegistryBuilder() {
        NativeUtils.ensureLoaded();
        MemorySegment ptr = prism_h.prism_registry_builder_new();
        if (NativeUtils.isNull(ptr)) {
            throw new PrismException.MemoryFailure("Failed to allocate PRISM registry builder");
        }
        this.handle = ptr;
        this.cleanable = NativeUtils.CLEANER.register(this, new NativeState(ptr));
    }

    /**
     * Registers a custom Java backend with this registry builder.
     *
     * @param name     unique human-readable backend name
     * @param priority selection priority (higher values are preferred)
     * @param features feature flags declaring which {@link CustomBackend} operations are supported
     * @param factory  factory invoked by PRISM to construct each backend instance
     * @return the deterministic {@link BackendId} assigned to this backend
     */
    public BackendId addBackend(
            String name,
            int priority,
            BackendFeatures features,
            Supplier<? extends CustomBackend> factory
    ) {
        NativeUtils.validateNonEmptyCString(name, "Backend name");
        Objects.requireNonNull(features, "features must not be null");
        Objects.requireNonNull(factory, "factory must not be null");

        lock.writeLock().lock();
        try {
            checkUsable();

            long regId = NEXT_REGISTRATION_ID.getAndIncrement();
            CustomRegistration registration = new CustomRegistration(factory);
            LIVE_REGISTRATIONS.put(regId, registration);

            try (Arena callArena = Arena.ofConfined()) {
                // Allocate the vtable struct in callArena (not registration.arena) because PRISM copies
                // the struct by value and may invoke userdata_free synchronously on failure during this call.
                MemorySegment vtable = registration.populateVTable(callArena, features);
                MemorySegment nameSeg = callArena.allocateFrom(name);
                MemorySegment outId = callArena.allocate(prism_h.C_LONG_LONG);
                MemorySegment userdata = MemorySegment.ofAddress(regId);

                int res = prism_h.prism_registry_builder_add_backend(
                        handle,
                        nameSeg,
                        priority,
                        features.toBits(),
                        vtable,
                        userdata,
                        USERDATA_FREE_STUB,
                        outId
                );
                if (res != prism_h.PRISM_OK()) {
                    // PRISM invokes userdata_free on failure, but remove defensively if still present.
                    CustomRegistration leftover = LIVE_REGISTRATIONS.remove(regId);
                    if (leftover != null) {
                        leftover.close();
                    }
                    PrismException.throwIfError(res);
                }

                return BackendId.of(outId.get(prism_h.C_LONG_LONG, 0));
            } catch (Throwable t) {
                CustomRegistration leftover = LIVE_REGISTRATIONS.remove(regId);
                if (leftover != null) {
                    leftover.close();
                }
                throw t;
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Loads all PRISM plugin backends exported by the shared library at {@code path},
     * honoring the priorities declared by the plugin.
     *
     * @param path path to the native PRISM plugin library
     * @return number of backends loaded from the library
     */
    public int addLibrary(Path path) {
        return addLibraryInternal(path, -1);
    }

    /**
     * Loads all PRISM plugin backends exported by the shared library at {@code path},
     * overriding every backend's priority with {@code priorityOverride}.
     *
     * @param path             path to the native PRISM plugin library
     * @param priorityOverride non-negative priority override applied to all loaded backends
     * @return number of backends loaded from the library
     */
    public int addLibrary(Path path, int priorityOverride) {
        if (priorityOverride < 0) {
            throw new IllegalArgumentException("priorityOverride must be non-negative: " + priorityOverride);
        }
        return addLibraryInternal(path, priorityOverride);
    }

    private int addLibraryInternal(Path path, int priorityOverride) {
        Objects.requireNonNull(path, "path must not be null");
        String rawPath = path.toString();
        NativeUtils.validateNonEmptyCString(rawPath, "Library path");

        lock.writeLock().lock();
        try {
            checkUsable();
            try (Arena callArena = Arena.ofConfined()) {
                MemorySegment pathSeg = callArena.allocateFrom(rawPath);
                MemorySegment outCount = callArena.allocate(prism_h.C_LONG_LONG);
                int res = prism_h.prism_registry_builder_add_library(handle, pathSeg, priorityOverride, outCount);
                PrismException.throwIfError(res);
                return Math.toIntExact(outCount.get(prism_h.C_LONG_LONG, 0));
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Freezes this builder into an immutable {@link Registry}.
     * <p>
     * After calling {@code freeze()}, this builder is spent and cannot be modified or frozen again.
     *
     * @return newly frozen {@link Registry}
     */
    public Registry freeze() {
        lock.writeLock().lock();
        try {
            checkUsable();
            frozen = true;
            MemorySegment registryPtr = prism_h.prism_registry_freeze(handle);
            if (NativeUtils.isNull(registryPtr)) {
                throw new PrismException.MemoryFailure("Failed to freeze PRISM registry");
            }
            return new Registry(registryPtr);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Checks whether this builder has been closed.
     *
     * @return {@code true} if closed, {@code false} otherwise
     */
    public boolean isClosed() {
        return closed;
    }

    /**
     * Checks whether this builder has already been frozen.
     *
     * @return {@code true} if frozen, {@code false} otherwise
     */
    public boolean isFrozen() {
        return frozen;
    }

    /**
     * Releases native resources held by this builder.
     */
    @Override
    public void close() {
        lock.writeLock().lock();
        try {
            if (!closed) {
                closed = true;
                cleanable.clean();
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    private void checkUsable() {
        if (closed) {
            throw new IllegalStateException("RegistryBuilder is already closed");
        }
        if (frozen) {
            throw new IllegalStateException("RegistryBuilder has already been frozen");
        }
    }

    private static final class InstanceState {
        final CustomBackend backend;
        private Arena stringArena;

        InstanceState(CustomBackend backend) {
            this.backend = backend;
        }

        synchronized MemorySegment allocateTransientCString(String value) {
            if (value == null) {
                throw new PrismException.InvalidParam("Returned string must not be null");
            }
            if (value.indexOf('\0') >= 0) {
                throw new PrismException.InvalidParam("Returned string must not contain embedded null characters");
            }
            if (stringArena != null) {
                stringArena.close();
            }
            stringArena = Arena.ofShared();
            return stringArena.allocateFrom(value);
        }

        synchronized void close() {
            try {
                backend.close();
            } catch (Throwable ignored) {
                // Never propagate exceptions from native destroy callback
            } finally {
                if (stringArena != null) {
                    stringArena.close();
                    stringArena = null;
                }
            }
        }
    }

    private static final class CustomRegistration {
        final Arena arena;
        final Supplier<? extends CustomBackend> factory;
        final ConcurrentHashMap<Long, InstanceState> instances = new ConcurrentHashMap<>();
        final AtomicBoolean closed = new AtomicBoolean(false);

        CustomRegistration(Supplier<? extends CustomBackend> factory) {
            this.factory = factory;
            this.arena = Arena.ofShared();
        }

        MemorySegment populateVTable(Arena vtableArena, BackendFeatures features) {
            MemorySegment vtable = PrismBackendVTable.allocate(vtableArena);
            PrismBackendVTable.size(vtable, PrismBackendVTable.layout().byteSize());

            PrismBackendVTable.create(vtable, PrismBackendVTable.create.allocate(this::onCreate, arena));
            PrismBackendVTable.destroy(vtable, PrismBackendVTable.destroy.allocate(this::onDestroy, arena));
            PrismBackendVTable.is_supported(vtable, PrismBackendVTable.is_supported.allocate(this::onIsSupported, arena));
            PrismBackendVTable.initialize(vtable, PrismBackendVTable.initialize.allocate(this::onInitialize, arena));

            if (features.supportsSpeak()) {
                PrismBackendVTable.speak(vtable, PrismBackendVTable.speak.allocate(this::onSpeak, arena));
            }
            if (features.supportsSpeakToMemory()) {
                PrismBackendVTable.speak_to_memory(vtable, PrismBackendVTable.speak_to_memory.allocate(this::onSpeakToMemory, arena));
            }
            if (features.supportsBraille()) {
                PrismBackendVTable.braille(vtable, PrismBackendVTable.braille.allocate(this::onBraille, arena));
            }
            if (features.supportsOutput()) {
                PrismBackendVTable.output(vtable, PrismBackendVTable.output.allocate(this::onOutput, arena));
            }
            if (features.supportsStop()) {
                PrismBackendVTable.stop(vtable, PrismBackendVTable.stop.allocate(this::onStop, arena));
            }
            if (features.supportsPause()) {
                PrismBackendVTable.pause(vtable, PrismBackendVTable.pause.allocate(this::onPause, arena));
            }
            if (features.supportsResume()) {
                PrismBackendVTable.resume(vtable, PrismBackendVTable.resume.allocate(this::onResume, arena));
            }
            if (features.supportsIsSpeaking()) {
                PrismBackendVTable.is_speaking(vtable, PrismBackendVTable.is_speaking.allocate(this::onIsSpeaking, arena));
            }
            if (features.supportsSetVolume()) {
                PrismBackendVTable.set_volume(vtable, PrismBackendVTable.set_volume.allocate(this::onSetVolume, arena));
            }
            if (features.supportsGetVolume()) {
                PrismBackendVTable.get_volume(vtable, PrismBackendVTable.get_volume.allocate(this::onGetVolume, arena));
            }
            if (features.supportsSetRate()) {
                PrismBackendVTable.set_rate(vtable, PrismBackendVTable.set_rate.allocate(this::onSetRate, arena));
            }
            if (features.supportsGetRate()) {
                PrismBackendVTable.get_rate(vtable, PrismBackendVTable.get_rate.allocate(this::onGetRate, arena));
            }
            if (features.supportsSetPitch()) {
                PrismBackendVTable.set_pitch(vtable, PrismBackendVTable.set_pitch.allocate(this::onSetPitch, arena));
            }
            if (features.supportsGetPitch()) {
                PrismBackendVTable.get_pitch(vtable, PrismBackendVTable.get_pitch.allocate(this::onGetPitch, arena));
            }
            if (features.supportsRefreshVoices()) {
                PrismBackendVTable.refresh_voices(vtable, PrismBackendVTable.refresh_voices.allocate(this::onRefreshVoices, arena));
            }
            if (features.supportsCountVoices()) {
                PrismBackendVTable.count_voices(vtable, PrismBackendVTable.count_voices.allocate(this::onCountVoices, arena));
            }
            if (features.supportsGetVoiceName()) {
                PrismBackendVTable.get_voice_name(vtable, PrismBackendVTable.get_voice_name.allocate(this::onGetVoiceName, arena));
            }
            if (features.supportsGetVoiceLanguage()) {
                PrismBackendVTable.get_voice_language(vtable, PrismBackendVTable.get_voice_language.allocate(this::onGetVoiceLanguage, arena));
            }
            if (features.supportsSetVoice()) {
                PrismBackendVTable.set_voice(vtable, PrismBackendVTable.set_voice.allocate(this::onSetVoice, arena));
            }
            if (features.supportsGetVoice()) {
                PrismBackendVTable.get_voice(vtable, PrismBackendVTable.get_voice.allocate(this::onGetVoice, arena));
            }
            if (features.supportsGetChannels()) {
                PrismBackendVTable.get_channels(vtable, PrismBackendVTable.get_channels.allocate(this::onGetChannels, arena));
            }
            if (features.supportsGetSampleRate()) {
                PrismBackendVTable.get_sample_rate(vtable, PrismBackendVTable.get_sample_rate.allocate(this::onGetSampleRate, arena));
            }
            if (features.supportsGetBitDepth()) {
                PrismBackendVTable.get_bit_depth(vtable, PrismBackendVTable.get_bit_depth.allocate(this::onGetBitDepth, arena));
            }
            return vtable;
        }

        private InstanceState requireInstance(MemorySegment instancePtr) {
            if (NativeUtils.isNull(instancePtr)) {
                throw new PrismException.InvalidParam("Null custom backend instance");
            }
            InstanceState state = instances.get(instancePtr.address());
            if (state == null) {
                throw new PrismException.InvalidParam("Unknown custom backend instance");
            }
            return state;
        }

        private MemorySegment onCreate(MemorySegment userdata) {
            try {
                CustomBackend backend = factory.get();
                if (backend == null) {
                    return MemorySegment.NULL;
                }
                long id = NEXT_INSTANCE_ID.getAndIncrement();
                instances.put(id, new InstanceState(backend));
                return MemorySegment.ofAddress(id);
            } catch (Throwable ignored) {
                return MemorySegment.NULL;
            }
        }

        private void onDestroy(MemorySegment instancePtr) {
            if (!NativeUtils.isNull(instancePtr)) {
                InstanceState state = instances.remove(instancePtr.address());
                if (state != null) {
                    state.close();
                }
            }
        }

        private boolean onIsSupported(MemorySegment instancePtr) {
            try {
                return requireInstance(instancePtr).backend.isSupported();
            } catch (Throwable ignored) {
                return false;
            }
        }

        private int onInitialize(MemorySegment instancePtr) {
            return runGuarded(() -> requireInstance(instancePtr).backend.initialize());
        }

        private int onSpeak(MemorySegment instancePtr, MemorySegment textPtr, boolean interrupt) {
            return runGuarded(() -> requireInstance(instancePtr).backend.speak(NativeUtils.readCString(textPtr), interrupt));
        }

        private int onSpeakToMemory(
                MemorySegment instancePtr,
                MemorySegment textPtr,
                MemorySegment callbackPtr,
                MemorySegment userdataPtr
        ) {
            return runGuarded(() -> {
                CustomBackend backend = requireInstance(instancePtr).backend;
                String text = NativeUtils.readCString(textPtr);
                backend.speakToMemory(text, (samples, channels, sampleRate) -> {
                    Objects.requireNonNull(samples, "samples must not be null");
                    try (Arena sampleArena = Arena.ofConfined()) {
                        MemorySegment buf = samples.length == 0
                                ? MemorySegment.NULL
                                : sampleArena.allocateFrom(ValueLayout.JAVA_FLOAT, samples);
                        PrismAudioCallback.invoke(callbackPtr, userdataPtr, buf, samples.length, channels, sampleRate);
                    }
                });
            });
        }

        private int onBraille(MemorySegment instancePtr, MemorySegment textPtr) {
            return runGuarded(() -> requireInstance(instancePtr).backend.braille(NativeUtils.readCString(textPtr)));
        }

        private int onOutput(MemorySegment instancePtr, MemorySegment textPtr, boolean interrupt) {
            return runGuarded(() -> requireInstance(instancePtr).backend.output(NativeUtils.readCString(textPtr), interrupt));
        }

        private int onStop(MemorySegment instancePtr) {
            return runGuarded(() -> requireInstance(instancePtr).backend.stop());
        }

        private int onPause(MemorySegment instancePtr) {
            return runGuarded(() -> requireInstance(instancePtr).backend.pause());
        }

        private int onResume(MemorySegment instancePtr) {
            return runGuarded(() -> requireInstance(instancePtr).backend.resume());
        }

        private int onIsSpeaking(MemorySegment instancePtr, MemorySegment outSpeaking) {
            return runGuarded(() -> {
                boolean speaking = requireInstance(instancePtr).backend.isSpeaking();
                outSpeaking.reinterpret(ValueLayout.JAVA_BOOLEAN.byteSize()).set(ValueLayout.JAVA_BOOLEAN, 0, speaking);
            });
        }

        private int onSetVolume(MemorySegment instancePtr, float volume) {
            return runGuarded(() -> requireInstance(instancePtr).backend.setVolume(volume));
        }

        private int onGetVolume(MemorySegment instancePtr, MemorySegment outVolume) {
            return runGuarded(() -> {
                float value = requireInstance(instancePtr).backend.getVolume();
                outVolume.reinterpret(ValueLayout.JAVA_FLOAT.byteSize()).set(ValueLayout.JAVA_FLOAT, 0, value);
            });
        }

        private int onSetRate(MemorySegment instancePtr, float rate) {
            return runGuarded(() -> requireInstance(instancePtr).backend.setRate(rate));
        }

        private int onGetRate(MemorySegment instancePtr, MemorySegment outRate) {
            return runGuarded(() -> {
                float value = requireInstance(instancePtr).backend.getRate();
                outRate.reinterpret(ValueLayout.JAVA_FLOAT.byteSize()).set(ValueLayout.JAVA_FLOAT, 0, value);
            });
        }

        private int onSetPitch(MemorySegment instancePtr, float pitch) {
            return runGuarded(() -> requireInstance(instancePtr).backend.setPitch(pitch));
        }

        private int onGetPitch(MemorySegment instancePtr, MemorySegment outPitch) {
            return runGuarded(() -> {
                float value = requireInstance(instancePtr).backend.getPitch();
                outPitch.reinterpret(ValueLayout.JAVA_FLOAT.byteSize()).set(ValueLayout.JAVA_FLOAT, 0, value);
            });
        }

        private int onRefreshVoices(MemorySegment instancePtr) {
            return runGuarded(() -> requireInstance(instancePtr).backend.refreshVoices());
        }

        private int onCountVoices(MemorySegment instancePtr, MemorySegment outCount) {
            return runGuarded(() -> {
                int count = requireInstance(instancePtr).backend.countVoices();
                if (count < 0) {
                    throw new PrismException.RangeOutOfBounds("Voice count must be non-negative: " + count);
                }
                outCount.reinterpret(prism_h.C_LONG_LONG.byteSize()).set(prism_h.C_LONG_LONG, 0, count);
            });
        }

        private int onGetVoiceName(MemorySegment instancePtr, long voiceId, MemorySegment outName) {
            return runGuarded(() -> {
                InstanceState state = requireInstance(instancePtr);
                String name = state.backend.getVoiceName(Math.toIntExact(voiceId));
                MemorySegment strSeg = state.allocateTransientCString(name);
                outName.reinterpret(prism_h.C_POINTER.byteSize()).set(prism_h.C_POINTER, 0, strSeg);
            });
        }

        private int onGetVoiceLanguage(MemorySegment instancePtr, long voiceId, MemorySegment outLang) {
            return runGuarded(() -> {
                InstanceState state = requireInstance(instancePtr);
                String lang = state.backend.getVoiceLanguage(Math.toIntExact(voiceId));
                MemorySegment strSeg = state.allocateTransientCString(lang);
                outLang.reinterpret(prism_h.C_POINTER.byteSize()).set(prism_h.C_POINTER, 0, strSeg);
            });
        }

        private int onSetVoice(MemorySegment instancePtr, long voiceId) {
            return runGuarded(() -> requireInstance(instancePtr).backend.setVoice(Math.toIntExact(voiceId)));
        }

        private int onGetVoice(MemorySegment instancePtr, MemorySegment outVoiceId) {
            return runGuarded(() -> {
                int voiceId = requireInstance(instancePtr).backend.getVoice();
                if (voiceId < 0) {
                    throw new PrismException.RangeOutOfBounds("Voice index must be non-negative: " + voiceId);
                }
                outVoiceId.reinterpret(prism_h.C_LONG_LONG.byteSize()).set(prism_h.C_LONG_LONG, 0, voiceId);
            });
        }

        private int onGetChannels(MemorySegment instancePtr, MemorySegment outChannels) {
            return runGuarded(() -> {
                int channels = requireInstance(instancePtr).backend.getChannels();
                if (channels < 0) {
                    throw new PrismException.RangeOutOfBounds("Channels must be non-negative: " + channels);
                }
                outChannels.reinterpret(prism_h.C_LONG_LONG.byteSize()).set(prism_h.C_LONG_LONG, 0, channels);
            });
        }

        private int onGetSampleRate(MemorySegment instancePtr, MemorySegment outSampleRate) {
            return runGuarded(() -> {
                int sampleRate = requireInstance(instancePtr).backend.getSampleRate();
                if (sampleRate < 0) {
                    throw new PrismException.RangeOutOfBounds("Sample rate must be non-negative: " + sampleRate);
                }
                outSampleRate.reinterpret(prism_h.C_LONG_LONG.byteSize()).set(prism_h.C_LONG_LONG, 0, sampleRate);
            });
        }

        private int onGetBitDepth(MemorySegment instancePtr, MemorySegment outBitDepth) {
            return runGuarded(() -> {
                int bitDepth = requireInstance(instancePtr).backend.getBitDepth();
                if (bitDepth < 0) {
                    throw new PrismException.RangeOutOfBounds("Bit depth must be non-negative: " + bitDepth);
                }
                outBitDepth.reinterpret(prism_h.C_LONG_LONG.byteSize()).set(prism_h.C_LONG_LONG, 0, bitDepth);
            });
        }

        private static int runGuarded(Runnable action) {
            try {
                action.run();
                return prism_h.PRISM_OK();
            } catch (PrismException pe) {
                return pe.getCode();
            } catch (UnsupportedOperationException e) {
                return prism_h.PRISM_ERROR_NOT_IMPLEMENTED();
            } catch (IndexOutOfBoundsException | ArithmeticException e) {
                return prism_h.PRISM_ERROR_RANGE_OUT_OF_BOUNDS();
            } catch (IllegalArgumentException e) {
                return prism_h.PRISM_ERROR_INVALID_PARAM();
            } catch (Throwable ignored) {
                return prism_h.PRISM_ERROR_INTERNAL();
            }
        }

        void close() {
            if (closed.compareAndSet(false, true)) {
                for (InstanceState state : instances.values()) {
                    state.close();
                }
                instances.clear();
                arena.close();
            }
        }
    }
}
