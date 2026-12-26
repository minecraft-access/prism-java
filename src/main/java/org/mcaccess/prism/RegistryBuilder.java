package org.mcaccess.prism;

import org.mcaccess.prism.natives.PrismNative;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.ref.Cleaner;
import java.lang.ref.Reference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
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
    private static final System.Logger LOG = System.getLogger("org.mcaccess.prism.custom");

    private static final AtomicLong NEXT_REGISTRATION_ID = new AtomicLong(1L);
    private static final AtomicLong NEXT_INSTANCE_ID = new AtomicLong(1L);
    private static final ConcurrentHashMap<Long, CustomRegistration> LIVE_REGISTRATIONS = new ConcurrentHashMap<>();
    private static final MemorySegment USERDATA_FREE_STUB = PrismNative.allocateUserdataFree(
            userdata -> {
                try {
                    if (!NativeUtils.isNull(userdata)) {
                        CustomRegistration reg = LIVE_REGISTRATIONS.remove(userdata.address());
                        if (reg != null) {
                            reg.close();
                        }
                    }
                } catch (Throwable t) {
                    LOG.log(System.Logger.Level.ERROR, "Uncaught exception in custom backend userdata_free", t);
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
                PrismNative.prismRegistryBuilderFree(handle);
            }
        }
    }

    /**
     * Creates a new registry builder initialized with all compiled-in PRISM backends.
     */
    public RegistryBuilder() {
        NativeUtils.ensureLoaded();
        MemorySegment ptr = PrismNative.prismRegistryBuilderNew();
        if (NativeUtils.isNull(ptr)) {
            throw new PrismException.MemoryFailure("Failed to allocate PRISM registry builder");
        }
        try {
            this.handle = ptr;
            this.cleanable = NativeUtils.CLEANER.register(this, new NativeState(ptr));
        } catch (Throwable t) {
            PrismNative.prismRegistryBuilderFree(ptr);
            throw t;
        }
    }

    /**
     * Registers a custom Java backend with a public no-argument constructor and no extra feature flags.
     *
     * @param name         unique human-readable backend name
     * @param priority     non-negative selection priority (higher values are preferred)
     * @param backendClass concrete {@link CustomBackend} implementation class with a public no-arg constructor
     * @param <T>          custom backend type
     * @return the deterministic {@link BackendId} assigned to this backend
     */
    public <T extends CustomBackend> BackendId addBackend(
            String name,
            int priority,
            Class<T> backendClass
    ) {
        return addBackend(name, priority, backendClass, BackendFeatures.EMPTY);
    }

    /**
     * Registers a custom Java backend with a public no-argument constructor and non-method extra features.
     *
     * @param name          unique human-readable backend name
     * @param priority      non-negative selection priority (higher values are preferred)
     * @param backendClass  concrete {@link CustomBackend} implementation class with a public no-arg constructor
     * @param extraFeatures non-method feature flags (classification, explicit selection, silence trimming)
     * @param <T>           custom backend type
     * @return the deterministic {@link BackendId} assigned to this backend
     */
    public <T extends CustomBackend> BackendId addBackend(
            String name,
            int priority,
            Class<T> backendClass,
            BackendFeatures extraFeatures
    ) {
        checkUsable();
        Objects.requireNonNull(backendClass, "backendClass must not be null");
        if (!CustomBackend.class.isAssignableFrom(backendClass)
                || backendClass == CustomBackend.class
                || backendClass.isInterface()
                || Modifier.isAbstract(backendClass.getModifiers())) {
            throw new IllegalArgumentException("backendClass must be a concrete CustomBackend class: " + backendClass.getName());
        }
        Constructor<T> ctor;
        try {
            ctor = backendClass.getConstructor();
        } catch (NoSuchMethodException e) {
            throw new IllegalArgumentException(
                    "backendClass must have a public no-argument constructor, or supply a factory Supplier: "
                            + backendClass.getName(), e);
        }
        MethodHandle ctorHandle;
        try {
            ctorHandle = MethodHandles.publicLookup().unreflectConstructor(ctor);
        } catch (IllegalAccessException e) {
            throw new IllegalArgumentException(
                    "backendClass and its no-argument constructor must be publicly accessible (and exported), or supply a factory Supplier: "
                            + backendClass.getName(), e);
        }
        Supplier<T> factory = () -> {
            try {
                @SuppressWarnings("unchecked")
                T instance = (T) ctorHandle.invoke();
                return instance;
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new RuntimeException("Failed to instantiate custom backend " + backendClass.getName(), e);
            }
        };
        return addBackend(name, priority, backendClass, extraFeatures, factory);
    }

    /**
     * Registers a custom Java backend using an explicit factory and no extra feature flags.
     * <p>
     * Capability bits ({@code BIT_SUPPORTS_*}) are automatically derived from the methods
     * overridden by {@code backendClass}.
     *
     * @param name         unique human-readable backend name
     * @param priority     non-negative selection priority (higher values are preferred)
     * @param backendClass concrete {@link CustomBackend} implementation class whose overrides determine capabilities
     * @param factory      factory invoked by PRISM to construct each backend instance
     * @param <T>          custom backend type
     * @return the deterministic {@link BackendId} assigned to this backend
     */
    public <T extends CustomBackend> BackendId addBackend(
            String name,
            int priority,
            Class<T> backendClass,
            Supplier<? extends T> factory
    ) {
        return addBackend(name, priority, backendClass, BackendFeatures.EMPTY, factory);
    }

    /**
     * Registers a custom Java backend using an explicit factory and optional non-method feature flags.
     * <p>
     * All operation capability bits ({@code BIT_SUPPORTS_*}) are automatically derived from the
     * methods overridden by {@code backendClass} relative to {@link CustomBackend}, guaranteeing
     * consistency between declared features and the native vtable. {@code extraFeatures} may only
     * declare non-method metadata bits (such as {@link BackendFeatures#BIT_IS_SCREEN_READER},
     * {@link BackendFeatures#BIT_IS_SPEECH_ENGINE}, {@link BackendFeatures#BIT_REQUIRES_EXPLICIT_SELECTION},
     * or silence-trimming flags).
     *
     * @param name          unique human-readable backend name
     * @param priority      non-negative selection priority (higher values are preferred)
     * @param backendClass  concrete {@link CustomBackend} implementation class whose overrides determine capabilities
     * @param extraFeatures non-method feature flags (must not declare method-derived {@code BIT_SUPPORTS_*} bits)
     * @param factory       factory invoked by PRISM to construct each backend instance
     * @param <T>           custom backend type
     * @return the deterministic {@link BackendId} assigned to this backend
     */
    public <T extends CustomBackend> BackendId addBackend(
            String name,
            int priority,
            Class<T> backendClass,
            BackendFeatures extraFeatures,
            Supplier<? extends T> factory
    ) {
        checkUsable();
        NativeUtils.validateNonEmptyCString(name, "Backend name");
        if (priority < 0) {
            throw new IllegalArgumentException("priority must be non-negative: " + priority);
        }
        Objects.requireNonNull(backendClass, "backendClass must not be null");
        if (!CustomBackend.class.isAssignableFrom(backendClass)
                || backendClass == CustomBackend.class
                || backendClass.isInterface()
                || Modifier.isAbstract(backendClass.getModifiers())) {
            throw new IllegalArgumentException("backendClass must be a concrete CustomBackend class: " + backendClass.getName());
        }
        Objects.requireNonNull(extraFeatures, "extraFeatures must not be null");
        Objects.requireNonNull(factory, "factory must not be null");

        long offendingMethodBits = extraFeatures.bits() & BackendFeatures.METHOD_DERIVED_MASK;
        if (offendingMethodBits != 0L) {
            throw new IllegalArgumentException(
                    String.format("extraFeatures must not declare method-derived capability bits (0x%x); override the corresponding CustomBackend methods instead", offendingMethodBits)
            );
        }
        if (extraFeatures.has(BackendFeatures.BIT_IS_SUPPORTED_AT_RUNTIME)) {
            throw new IllegalArgumentException(
                    "extraFeatures must not declare BIT_IS_SUPPORTED_AT_RUNTIME; override CustomBackend.isSupported() instead"
            );
        }

        long derivedMethodBits = deriveMethodFeatureBits(backendClass);
        long combinedFeatures = derivedMethodBits | extraFeatures.bits();

        lock.writeLock().lock();
        try {
            checkUsable();

            long regId = NEXT_REGISTRATION_ID.getAndIncrement();
            CustomRegistration registration = new CustomRegistration(factory);
            LIVE_REGISTRATIONS.put(regId, registration);

            long assignedId;
            boolean registered = false;
            try (Arena callArena = Arena.ofConfined()) {
                // Allocate the vtable struct in callArena (not registration.arena) because PRISM copies
                // the struct by value and may invoke userdata_free synchronously on failure during this call.
                MemorySegment vtable = registration.populateVTable(callArena, derivedMethodBits);
                MemorySegment nameSeg = callArena.allocateFrom(name);
                MemorySegment outId = callArena.allocate(PrismNative.C_UINT64);
                MemorySegment userdata = MemorySegment.ofAddress(regId);

                int res = PrismNative.prismRegistryBuilderAddBackend(
                        handle,
                        nameSeg,
                        priority,
                        combinedFeatures,
                        vtable,
                        userdata,
                        USERDATA_FREE_STUB,
                        outId
                );
                if (res != PrismError.OK.code()) {
                    CustomRegistration leftover = LIVE_REGISTRATIONS.remove(regId);
                    if (leftover != null) {
                        leftover.close();
                    }
                    PrismException.throwIfError(res);
                }
                registered = true;
                assignedId = outId.get(PrismNative.C_UINT64, 0);
            } catch (Throwable t) {
                if (!registered) {
                    CustomRegistration leftover = LIVE_REGISTRATIONS.remove(regId);
                    if (leftover != null) {
                        leftover.close();
                    }
                }
                throw t;
            }
            return BackendId.of(assignedId);
        } finally {
            Reference.reachabilityFence(this);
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
        checkUsable();
        if (priorityOverride < 0) {
            throw new IllegalArgumentException("priorityOverride must be non-negative: " + priorityOverride);
        }
        return addLibraryInternal(path, priorityOverride);
    }

    private int addLibraryInternal(Path path, int priorityOverride) {
        checkUsable();
        Objects.requireNonNull(path, "path must not be null");
        String rawPath = path.toString();
        NativeUtils.validateNonEmptyCString(rawPath, "Library path");

        lock.writeLock().lock();
        try {
            checkUsable();
            try (Arena callArena = Arena.ofConfined()) {
                MemorySegment pathSeg = callArena.allocateFrom(rawPath);
                MemorySegment outCount = callArena.allocate(PrismNative.C_SIZE_T);
                int res = PrismNative.prismRegistryBuilderAddLibrary(handle, pathSeg, priorityOverride, outCount);
                PrismException.throwIfError(res);
                return Math.toIntExact(PrismNative.readSizeT(outCount, 0));
            }
        } finally {
            Reference.reachabilityFence(this);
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
            MemorySegment registryPtr = PrismNative.prismRegistryFreeze(handle);
            if (NativeUtils.isNull(registryPtr)) {
                throw new PrismException.MemoryFailure("Failed to freeze PRISM registry");
            }
            return new Registry(registryPtr);
        } finally {
            Reference.reachabilityFence(this);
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

    private static long deriveMethodFeatureBits(Class<?> backendClass) {
        long bits = 0L;
        if (isOverridden(backendClass, "speak", String.class, boolean.class)) bits |= BackendFeatures.BIT_SUPPORTS_SPEAK;
        if (isOverridden(backendClass, "speakToMemory", String.class, AudioCallback.class)) bits |= BackendFeatures.BIT_SUPPORTS_SPEAK_TO_MEMORY;
        if (isOverridden(backendClass, "braille", String.class)) bits |= BackendFeatures.BIT_SUPPORTS_BRAILLE;
        if (isOverridden(backendClass, "output", String.class, boolean.class)) bits |= BackendFeatures.BIT_SUPPORTS_OUTPUT;
        if (isOverridden(backendClass, "stop")) bits |= BackendFeatures.BIT_SUPPORTS_STOP;
        if (isOverridden(backendClass, "pause")) bits |= BackendFeatures.BIT_SUPPORTS_PAUSE;
        if (isOverridden(backendClass, "resume")) bits |= BackendFeatures.BIT_SUPPORTS_RESUME;
        if (isOverridden(backendClass, "isSpeaking")) bits |= BackendFeatures.BIT_SUPPORTS_IS_SPEAKING;
        if (isOverridden(backendClass, "setVolume", float.class)) bits |= BackendFeatures.BIT_SUPPORTS_SET_VOLUME;
        if (isOverridden(backendClass, "getVolume")) bits |= BackendFeatures.BIT_SUPPORTS_GET_VOLUME;
        if (isOverridden(backendClass, "setRate", float.class)) bits |= BackendFeatures.BIT_SUPPORTS_SET_RATE;
        if (isOverridden(backendClass, "getRate")) bits |= BackendFeatures.BIT_SUPPORTS_GET_RATE;
        if (isOverridden(backendClass, "setPitch", float.class)) bits |= BackendFeatures.BIT_SUPPORTS_SET_PITCH;
        if (isOverridden(backendClass, "getPitch")) bits |= BackendFeatures.BIT_SUPPORTS_GET_PITCH;
        if (isOverridden(backendClass, "refreshVoices")) bits |= BackendFeatures.BIT_SUPPORTS_REFRESH_VOICES;
        if (isOverridden(backendClass, "getVoicesCount")) bits |= BackendFeatures.BIT_SUPPORTS_COUNT_VOICES;
        if (isOverridden(backendClass, "getVoiceName", int.class)) bits |= BackendFeatures.BIT_SUPPORTS_GET_VOICE_NAME;
        if (isOverridden(backendClass, "getVoiceLanguage", int.class)) bits |= BackendFeatures.BIT_SUPPORTS_GET_VOICE_LANGUAGE;
        if (isOverridden(backendClass, "setVoice", int.class)) bits |= BackendFeatures.BIT_SUPPORTS_SET_VOICE;
        if (isOverridden(backendClass, "getVoice")) bits |= BackendFeatures.BIT_SUPPORTS_GET_VOICE;
        if (isOverridden(backendClass, "getChannels")) bits |= BackendFeatures.BIT_SUPPORTS_GET_CHANNELS;
        if (isOverridden(backendClass, "getSampleRate")) bits |= BackendFeatures.BIT_SUPPORTS_GET_SAMPLE_RATE;
        if (isOverridden(backendClass, "getBitDepth")) bits |= BackendFeatures.BIT_SUPPORTS_GET_BIT_DEPTH;
        return bits;
    }

    private static boolean isOverridden(Class<?> backendClass, String methodName, Class<?>... paramTypes) {
        try {
            Method method = backendClass.getMethod(methodName, paramTypes);
            return method.getDeclaringClass() != CustomBackend.class;
        } catch (NoSuchMethodException e) {
            throw new AssertionError("Missing CustomBackend method " + methodName, e);
        }
    }

    private static final class InstanceState {
        final CustomBackend backend;
        // Retain the latest returned transient C string until the next voice query or destroy,
        // using an automatic arena to avoid shared-arena close handshakes on every query.
        private MemorySegment transientString;

        InstanceState(CustomBackend backend) {
            this.backend = backend;
        }

        synchronized MemorySegment allocateTransientCString(String value) {
            if (value == null) {
                throw new PrismException.Internal("CustomBackend returned a null string");
            }
            if (value.indexOf('\0') >= 0) {
                throw new PrismException.Internal("CustomBackend returned a string containing embedded NUL characters");
            }
            MemorySegment seg = Arena.ofAuto().allocateFrom(value);
            this.transientString = seg;
            return seg;
        }

        synchronized void close() {
            try {
                backend.close();
            } catch (Throwable t) {
                LOG.log(System.Logger.Level.ERROR, "Uncaught exception in CustomBackend.close()", t);
            } finally {
                transientString = null;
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

        MemorySegment populateVTable(Arena vtableArena, long methodBits) {
            MemorySegment vtable = vtableArena.allocate(PrismNative.PRISM_BACKEND_VTABLE_LAYOUT);
            PrismNative.writeSizeT(vtable, PrismNative.VT_SIZE_OFFSET, PrismNative.PRISM_BACKEND_VTABLE_LAYOUT.byteSize());

            vtable.set(PrismNative.C_POINTER, PrismNative.VT_CREATE_OFFSET, PrismNative.allocateVtCreate(this::onCreate, arena));
            vtable.set(PrismNative.C_POINTER, PrismNative.VT_DESTROY_OFFSET, PrismNative.allocateVtDestroy(this::onDestroy, arena));
            vtable.set(PrismNative.C_POINTER, PrismNative.VT_IS_SUPPORTED_OFFSET, PrismNative.allocateVtIsSupported(this::onIsSupported, arena));
            vtable.set(PrismNative.C_POINTER, PrismNative.VT_INITIALIZE_OFFSET, PrismNative.allocateVtNoArgs(this::onInitialize, arena));

            if ((methodBits & BackendFeatures.BIT_SUPPORTS_SPEAK) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_SPEAK_OFFSET, PrismNative.allocateVtTextBool(this::onSpeak, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_SPEAK_TO_MEMORY) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_SPEAK_TO_MEMORY_OFFSET, PrismNative.allocateVtSpeakToMemory(this::onSpeakToMemory, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_BRAILLE) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_BRAILLE_OFFSET, PrismNative.allocateVtPtrArg(this::onBraille, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_OUTPUT) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_OUTPUT_OFFSET, PrismNative.allocateVtTextBool(this::onOutput, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_STOP) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_STOP_OFFSET, PrismNative.allocateVtNoArgs(this::onStop, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_PAUSE) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_PAUSE_OFFSET, PrismNative.allocateVtNoArgs(this::onPause, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_RESUME) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_RESUME_OFFSET, PrismNative.allocateVtNoArgs(this::onResume, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_IS_SPEAKING) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_IS_SPEAKING_OFFSET, PrismNative.allocateVtPtrArg(this::onIsSpeaking, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_SET_VOLUME) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_SET_VOLUME_OFFSET, PrismNative.allocateVtFloatArg(this::onSetVolume, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_GET_VOLUME) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_GET_VOLUME_OFFSET, PrismNative.allocateVtPtrArg(this::onGetVolume, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_SET_RATE) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_SET_RATE_OFFSET, PrismNative.allocateVtFloatArg(this::onSetRate, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_GET_RATE) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_GET_RATE_OFFSET, PrismNative.allocateVtPtrArg(this::onGetRate, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_SET_PITCH) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_SET_PITCH_OFFSET, PrismNative.allocateVtFloatArg(this::onSetPitch, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_GET_PITCH) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_GET_PITCH_OFFSET, PrismNative.allocateVtPtrArg(this::onGetPitch, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_REFRESH_VOICES) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_REFRESH_VOICES_OFFSET, PrismNative.allocateVtNoArgs(this::onRefreshVoices, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_COUNT_VOICES) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_COUNT_VOICES_OFFSET, PrismNative.allocateVtPtrArg(this::onCountVoices, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_GET_VOICE_NAME) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_GET_VOICE_NAME_OFFSET, PrismNative.allocateVtSizeTPtrArg(this::onGetVoiceName, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_GET_VOICE_LANGUAGE) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_GET_VOICE_LANGUAGE_OFFSET, PrismNative.allocateVtSizeTPtrArg(this::onGetVoiceLanguage, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_SET_VOICE) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_SET_VOICE_OFFSET, PrismNative.allocateVtSizeTArg(this::onSetVoice, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_GET_VOICE) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_GET_VOICE_OFFSET, PrismNative.allocateVtPtrArg(this::onGetVoice, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_GET_CHANNELS) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_GET_CHANNELS_OFFSET, PrismNative.allocateVtPtrArg(this::onGetChannels, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_GET_SAMPLE_RATE) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_GET_SAMPLE_RATE_OFFSET, PrismNative.allocateVtPtrArg(this::onGetSampleRate, arena));
            }
            if ((methodBits & BackendFeatures.BIT_SUPPORTS_GET_BIT_DEPTH) != 0L) {
                vtable.set(PrismNative.C_POINTER, PrismNative.VT_GET_BIT_DEPTH_OFFSET, PrismNative.allocateVtPtrArg(this::onGetBitDepth, arena));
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
            } catch (Throwable t) {
                LOG.log(System.Logger.Level.ERROR, "Custom backend factory threw an exception", t);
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
            } catch (Throwable t) {
                LOG.log(System.Logger.Level.ERROR, "CustomBackend.isSupported() threw an exception", t);
                return false;
            }
        }

        private int onInitialize(MemorySegment instancePtr) {
            return runGuarded("initialize", () -> requireInstance(instancePtr).backend.initialize());
        }

        private int onSpeak(MemorySegment instancePtr, MemorySegment textPtr, boolean interrupt) {
            return runGuarded("speak", () -> requireInstance(instancePtr).backend.speak(NativeUtils.readCString(textPtr), interrupt));
        }

        private int onSpeakToMemory(
                MemorySegment instancePtr,
                MemorySegment textPtr,
                MemorySegment callbackPtr,
                MemorySegment userdataPtr
        ) {
            return runGuarded("speakToMemory", () -> {
                CustomBackend backend = requireInstance(instancePtr).backend;
                String text = NativeUtils.readCString(textPtr);
                Object callbackLock = new Object();
                boolean[] active = {true};
                try {
                    backend.speakToMemory(text, (samples, channels, sampleRate) -> {
                        synchronized (callbackLock) {
                            if (!active[0]) {
                                throw new IllegalStateException(
                                        "AudioCallback must not be invoked after CustomBackend.speakToMemory() has returned"
                                );
                            }
                            Objects.requireNonNull(samples, "samples must not be null");
                            if (channels <= 0) {
                                throw new PrismException.InvalidAudioFormat("channels must be positive: " + channels);
                            }
                            if (sampleRate <= 0) {
                                throw new PrismException.InvalidAudioFormat("sampleRate must be positive: " + sampleRate);
                            }
                            try (Arena sampleArena = Arena.ofConfined()) {
                                MemorySegment buf = samples.length == 0
                                        ? MemorySegment.NULL
                                        : sampleArena.allocateFrom(ValueLayout.JAVA_FLOAT, samples);
                                PrismNative.invokeAudioCallback(callbackPtr, userdataPtr, buf, samples.length, channels, sampleRate);
                            }
                        }
                    });
                } finally {
                    synchronized (callbackLock) {
                        active[0] = false;
                    }
                }
            });
        }

        private int onBraille(MemorySegment instancePtr, MemorySegment textPtr) {
            return runGuarded("braille", () -> requireInstance(instancePtr).backend.braille(NativeUtils.readCString(textPtr)));
        }

        private int onOutput(MemorySegment instancePtr, MemorySegment textPtr, boolean interrupt) {
            return runGuarded("output", () -> requireInstance(instancePtr).backend.output(NativeUtils.readCString(textPtr), interrupt));
        }

        private int onStop(MemorySegment instancePtr) {
            return runGuarded("stop", () -> requireInstance(instancePtr).backend.stop());
        }

        private int onPause(MemorySegment instancePtr) {
            return runGuarded("pause", () -> requireInstance(instancePtr).backend.pause());
        }

        private int onResume(MemorySegment instancePtr) {
            return runGuarded("resume", () -> requireInstance(instancePtr).backend.resume());
        }

        private int onIsSpeaking(MemorySegment instancePtr, MemorySegment outSpeaking) {
            return runGuarded("isSpeaking", () -> {
                boolean speaking = requireInstance(instancePtr).backend.isSpeaking();
                outSpeaking.reinterpret(PrismNative.C_BOOL.byteSize()).set(PrismNative.C_BOOL, 0, speaking);
            });
        }

        private int onSetVolume(MemorySegment instancePtr, float volume) {
            return runGuarded("setVolume", () -> requireInstance(instancePtr).backend.setVolume(volume));
        }

        private int onGetVolume(MemorySegment instancePtr, MemorySegment outVolume) {
            return runGuarded("getVolume", () -> {
                float value = requireInstance(instancePtr).backend.getVolume();
                outVolume.reinterpret(PrismNative.C_FLOAT.byteSize()).set(PrismNative.C_FLOAT, 0, value);
            });
        }

        private int onSetRate(MemorySegment instancePtr, float rate) {
            return runGuarded("setRate", () -> requireInstance(instancePtr).backend.setRate(rate));
        }

        private int onGetRate(MemorySegment instancePtr, MemorySegment outRate) {
            return runGuarded("getRate", () -> {
                float value = requireInstance(instancePtr).backend.getRate();
                outRate.reinterpret(PrismNative.C_FLOAT.byteSize()).set(PrismNative.C_FLOAT, 0, value);
            });
        }

        private int onSetPitch(MemorySegment instancePtr, float pitch) {
            return runGuarded("setPitch", () -> requireInstance(instancePtr).backend.setPitch(pitch));
        }

        private int onGetPitch(MemorySegment instancePtr, MemorySegment outPitch) {
            return runGuarded("getPitch", () -> {
                float value = requireInstance(instancePtr).backend.getPitch();
                outPitch.reinterpret(PrismNative.C_FLOAT.byteSize()).set(PrismNative.C_FLOAT, 0, value);
            });
        }

        private int onRefreshVoices(MemorySegment instancePtr) {
            return runGuarded("refreshVoices", () -> requireInstance(instancePtr).backend.refreshVoices());
        }

        private int onCountVoices(MemorySegment instancePtr, MemorySegment outCount) {
            return runGuarded("getVoicesCount", () -> {
                int count = requireInstance(instancePtr).backend.getVoicesCount();
                if (count < 0) {
                    throw new PrismException.Internal("CustomBackend.getVoicesCount() returned negative count: " + count);
                }
                PrismNative.writeSizeT(outCount.reinterpret(PrismNative.C_SIZE_T.byteSize()), 0, count);
            });
        }

        private int onGetVoiceName(MemorySegment instancePtr, long voiceId, MemorySegment outName) {
            return runGuarded("getVoiceName", () -> {
                InstanceState state = requireInstance(instancePtr);
                int idx = toVoiceIndex(voiceId);
                String name = state.backend.getVoiceName(idx);
                MemorySegment strSeg = state.allocateTransientCString(name);
                outName.reinterpret(PrismNative.C_POINTER.byteSize()).set(PrismNative.C_POINTER, 0, strSeg);
            });
        }

        private int onGetVoiceLanguage(MemorySegment instancePtr, long voiceId, MemorySegment outLang) {
            return runGuarded("getVoiceLanguage", () -> {
                InstanceState state = requireInstance(instancePtr);
                int idx = toVoiceIndex(voiceId);
                String lang = state.backend.getVoiceLanguage(idx);
                MemorySegment strSeg = state.allocateTransientCString(lang);
                outLang.reinterpret(PrismNative.C_POINTER.byteSize()).set(PrismNative.C_POINTER, 0, strSeg);
            });
        }

        private int onSetVoice(MemorySegment instancePtr, long voiceId) {
            return runGuarded("setVoice", () -> requireInstance(instancePtr).backend.setVoice(toVoiceIndex(voiceId)));
        }

        private int onGetVoice(MemorySegment instancePtr, MemorySegment outVoiceId) {
            return runGuarded("getVoice", () -> {
                int voiceId = requireInstance(instancePtr).backend.getVoice();
                if (voiceId < 0) {
                    throw new PrismException.Internal("CustomBackend.getVoice() returned negative index: " + voiceId);
                }
                PrismNative.writeSizeT(outVoiceId.reinterpret(PrismNative.C_SIZE_T.byteSize()), 0, voiceId);
            });
        }

        private int onGetChannels(MemorySegment instancePtr, MemorySegment outChannels) {
            return runGuarded("getChannels", () -> {
                int channels = requireInstance(instancePtr).backend.getChannels();
                if (channels < 0) {
                    throw new PrismException.Internal("CustomBackend.getChannels() returned negative value: " + channels);
                }
                PrismNative.writeSizeT(outChannels.reinterpret(PrismNative.C_SIZE_T.byteSize()), 0, channels);
            });
        }

        private int onGetSampleRate(MemorySegment instancePtr, MemorySegment outSampleRate) {
            return runGuarded("getSampleRate", () -> {
                int sampleRate = requireInstance(instancePtr).backend.getSampleRate();
                if (sampleRate < 0) {
                    throw new PrismException.Internal("CustomBackend.getSampleRate() returned negative value: " + sampleRate);
                }
                PrismNative.writeSizeT(outSampleRate.reinterpret(PrismNative.C_SIZE_T.byteSize()), 0, sampleRate);
            });
        }

        private int onGetBitDepth(MemorySegment instancePtr, MemorySegment outBitDepth) {
            return runGuarded("getBitDepth", () -> {
                int bitDepth = requireInstance(instancePtr).backend.getBitDepth();
                if (bitDepth < 0) {
                    throw new PrismException.Internal("CustomBackend.getBitDepth() returned negative value: " + bitDepth);
                }
                PrismNative.writeSizeT(outBitDepth.reinterpret(PrismNative.C_SIZE_T.byteSize()), 0, bitDepth);
            });
        }

        private static int toVoiceIndex(long voiceId) {
            if (voiceId < 0L || voiceId > Integer.MAX_VALUE) {
                throw new PrismException.RangeOutOfBounds("Voice index out of range: " + Long.toUnsignedString(voiceId));
            }
            return (int) voiceId;
        }

        private static int runGuarded(String operation, Runnable action) {
            try {
                action.run();
                return PrismError.OK.code();
            } catch (PrismException pe) {
                int code = pe.getCode();
                return code == PrismError.OK.code() ? PrismError.UNKNOWN.code() : code;
            } catch (UnsupportedOperationException e) {
                return PrismError.NOT_IMPLEMENTED.code();
            } catch (IndexOutOfBoundsException e) {
                return PrismError.RANGE_OUT_OF_BOUNDS.code();
            } catch (IllegalArgumentException e) {
                return PrismError.INVALID_PARAM.code();
            } catch (OutOfMemoryError oom) {
                LOG.log(System.Logger.Level.ERROR, "CustomBackend." + operation + "() ran out of memory", oom);
                return PrismError.MEMORY_FAILURE.code();
            } catch (Throwable t) {
                LOG.log(System.Logger.Level.ERROR, "Uncaught exception in CustomBackend." + operation + "()", t);
                return PrismError.INTERNAL.code();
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
