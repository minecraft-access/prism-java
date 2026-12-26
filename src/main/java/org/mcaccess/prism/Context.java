package org.mcaccess.prism;

import org.mcaccess.prism.natives.PrismNative;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.ref.Cleaner;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * A PRISM context bound to a backend registry.
 * <p>
 * Context methods are thread-safe and may be invoked concurrently from multiple threads
 * (except that no other thread may be actively using the context while {@link #close()} runs,
 * which is guarded internally).
 * <p>
 * Contexts do <strong>not</strong> own {@link Backend} instances obtained from them: closing a
 * {@code Context} shuts down its registry handle and any availability polling thread, while
 * previously obtained {@link Backend} instances remain valid until independently closed.
 * <p>
 * When availability monitoring is configured, callbacks are dispatched off Prism's native
 * sampling thread (either on a dedicated coalescing daemon thread or a caller-supplied
 * {@link Executor}), so callbacks may safely block or call {@link #close()}. Contexts with
 * active availability monitoring should always be closed explicitly (e.g. via
 * {@code try-with-resources}).
 */
public final class Context implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger("org.mcaccess.prism.dispatch");
    private static final long MAX_UINT32 = 0xFFFF_FFFFL;

    private final MemorySegment handle;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Cleaner.Cleanable cleanable;
    private volatile boolean closed = false;

    private static final class NativeState implements Runnable {
        private final MemorySegment handle;
        private final Arena callbackArena;
        private final AvailabilityDispatcher dispatcher;
        private final AtomicBoolean freed = new AtomicBoolean(false);

        NativeState(MemorySegment handle, Arena callbackArena, AvailabilityDispatcher dispatcher) {
            this.handle = handle;
            this.callbackArena = callbackArena;
            this.dispatcher = dispatcher;
        }

        @Override
        public void run() {
            if (freed.compareAndSet(false, true)) {
                try {
                    if (!NativeUtils.isNull(handle)) {
                        // Shut down native context first so the C++ poll thread stops and joins
                        // before closing the upcall stub arena and stopping the Java dispatcher.
                        PrismNative.prismShutdown(handle);
                    }
                } finally {
                    try {
                        if (callbackArena != null) {
                            callbackArena.close();
                        }
                    } finally {
                        if (dispatcher != null) {
                            dispatcher.close();
                        }
                    }
                }
            }
        }
    }

    /**
     * Initializes a new default PRISM context bound to the global backend registry.
     */
    public Context() {
        this(new Builder());
    }

    /**
     * Initializes a new PRISM context bound to the given frozen {@link Registry}.
     *
     * @param registry frozen registry to bind to this context
     */
    public Context(Registry registry) {
        this(new Builder().withRegistry(Objects.requireNonNull(registry, "registry must not be null")));
    }

    private Context(Builder builder) {
        NativeUtils.ensureLoaded();

        boolean needsConfig = builder.registry != null || builder.availabilityListener != null;
        if (!needsConfig) {
            MemorySegment ptr = PrismNative.prismInit(MemorySegment.NULL);
            if (NativeUtils.isNull(ptr)) {
                throw new PrismException.Internal("PRISM context could not be initialized");
            }
            this.handle = ptr;
            this.cleanable = NativeUtils.CLEANER.register(this, new NativeState(ptr, null, null));
            return;
        }

        Arena callbackArena = builder.availabilityListener != null ? Arena.ofShared() : null;
        AvailabilityDispatcher dispatcher = builder.availabilityListener != null
                ? new AvailabilityDispatcher(builder.availabilityExecutor)
                : null;
        try (Arena configArena = Arena.ofConfined()) {
            MemorySegment configSeg = PrismNative.prismConfigInit(configArena);

            if (builder.availabilityListener != null) {
                AvailabilityListener listener = builder.availabilityListener;
                AvailabilityDispatcher disp = dispatcher;
                MemorySegment availStub = PrismNative.allocateAvailabilityCallback((userdata, backendId, nameSeg, available) -> {
                    try {
                        String name = NativeUtils.readCString(nameSeg);
                        BackendId id = BackendId.of(backendId);
                        disp.submitAvailability(listener, id, name, available);
                    } catch (Throwable t) {
                        LOG.log(System.Logger.Level.ERROR, "Availability trampoline failed", t);
                    }
                }, callbackArena);
                configSeg.set(PrismNative.C_POINTER, PrismNative.CFG_AVAILABILITY_CB_OFFSET, availStub);
                configSeg.set(PrismNative.C_POINTER, PrismNative.CFG_AVAILABILITY_USERDATA_OFFSET, MemorySegment.NULL);
                configSeg.set(PrismNative.C_INT, PrismNative.CFG_POLL_INTERVAL_MS_OFFSET, builder.pollIntervalMs);
                configSeg.set(PrismNative.C_INT, PrismNative.CFG_DEBOUNCE_SAMPLES_OFFSET, builder.debounceSamples);
                configSeg.set(PrismNative.C_INT, PrismNative.CFG_BACKOFF_MAX_MS_OFFSET, builder.backoffMaxMs);
                configSeg.set(PrismNative.C_BOOL, PrismNative.CFG_AUTO_POWER_MANAGE_OFFSET, builder.autoPowerManage);

                if (builder.baselineCallback != null) {
                    Runnable baseline = builder.baselineCallback;
                    MemorySegment baselineStub = PrismNative.allocateBaselineCallback(userdata -> {
                        try {
                            disp.submitBaseline(baseline);
                        } catch (Throwable t) {
                            LOG.log(System.Logger.Level.ERROR, "Baseline trampoline failed", t);
                        }
                    }, callbackArena);
                    configSeg.set(PrismNative.C_POINTER, PrismNative.CFG_BASELINE_CB_OFFSET, baselineStub);
                }
            }

            MemorySegment ptr;
            if (builder.registry != null) {
                ptr = builder.registry.withNativeHandle(regHandle -> {
                    configSeg.set(PrismNative.C_POINTER, PrismNative.CFG_REGISTRY_OFFSET, regHandle);
                    return PrismNative.prismInit(configSeg);
                });
            } else {
                ptr = PrismNative.prismInit(configSeg);
            }

            if (NativeUtils.isNull(ptr)) {
                throw new PrismException.Internal("PRISM context could not be initialized");
            }

            this.handle = ptr;
            this.cleanable = NativeUtils.CLEANER.register(this, new NativeState(ptr, callbackArena, dispatcher));
        } catch (Throwable t) {
            if (callbackArena != null) {
                callbackArena.close();
            }
            if (dispatcher != null) {
                dispatcher.close();
            }
            throw t;
        }
    }

    /**
     * Creates a new {@link Builder} for configuring a {@link Context}.
     *
     * @return new context builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Checks whether automatic power management for availability polling is supported on this
     * platform and build of PRISM.
     *
     * @return {@code true} if supported, {@code false} otherwise
     */
    public static boolean isAutoPowerSupported() {
        NativeUtils.ensureLoaded();
        return PrismNative.prismAvailabilityAutoPowerSupported();
    }

    /**
     * Gets the number of registered backends in this context.
     *
     * @return count of backends
     */
    public int getBackendsCount() {
        lock.readLock().lock();
        try {
            checkClosed();
            return Math.toIntExact(PrismNative.prismRegistryCount(handle));
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Returns an unmodifiable list of all registered backend identifiers in descending priority order.
     *
     * @return list of registered backend IDs
     */
    public List<BackendId> getBackends() {
        lock.readLock().lock();
        try {
            checkClosed();
            int count = Math.toIntExact(PrismNative.prismRegistryCount(handle));
            List<BackendId> ids = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                ids.add(BackendId.of(PrismNative.prismRegistryIdAt(handle, i)));
            }
            return List.copyOf(ids);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Returns an unmodifiable list of metadata records for all registered backends in descending
     * priority order.
     *
     * @return list of {@link BackendInfo} records
     */
    public List<BackendInfo> getBackendInfos() {
        lock.readLock().lock();
        try {
            checkClosed();
            int count = Math.toIntExact(PrismNative.prismRegistryCount(handle));
            List<BackendInfo> infos = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                long rawId = PrismNative.prismRegistryIdAt(handle, i);
                BackendId id = BackendId.of(rawId);
                String name = NativeUtils.readCString(PrismNative.prismRegistryName(handle, rawId));
                int priority = PrismNative.prismRegistryPriority(handle, rawId);
                infos.add(new BackendInfo(id, name, priority));
            }
            return List.copyOf(infos);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the backend ID for the backend at the specified index (in descending priority order).
     *
     * @param index 0-based index in the backend registry
     * @return backend ID
     * @throws IndexOutOfBoundsException if {@code index} is out of range
     */
    public BackendId getIdOf(int index) {
        lock.readLock().lock();
        try {
            checkClosed();
            if (index < 0) {
                throw new IndexOutOfBoundsException("Invalid backend index: " + index);
            }
            long id = PrismNative.prismRegistryIdAt(handle, index);
            if (id == 0L) {
                throw new IndexOutOfBoundsException("Invalid backend index: " + index);
            }
            return BackendId.of(id);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the backend ID for the backend with the given exact name.
     *
     * @param name backend name (case-sensitive)
     * @return backend ID
     * @throws IllegalArgumentException if no backend with that name exists
     */
    public BackendId getIdOf(String name) {
        return findIdOf(name).orElseThrow(() -> new IllegalArgumentException("No backend named '" + name + "'"));
    }

    /**
     * Finds the backend ID for the backend with the given exact name.
     *
     * @param name backend name (case-sensitive)
     * @return optional containing the backend ID if found
     */
    public Optional<BackendId> findIdOf(String name) {
        Objects.requireNonNull(name, "name must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            if (name.isEmpty() || name.indexOf('\0') >= 0) {
                return Optional.empty();
            }
            try (Arena localArena = Arena.ofConfined()) {
                MemorySegment nameSeg = localArena.allocateFrom(name);
                long id = PrismNative.prismRegistryId(handle, nameSeg);
                return id == 0L ? Optional.empty() : Optional.of(BackendId.of(id));
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the name of the backend identified by the given backend ID.
     *
     * @param id backend ID
     * @return backend name
     * @throws IllegalArgumentException if the backend ID is not present in the registry
     */
    public String getNameOf(BackendId id) {
        return findNameOf(id).orElseThrow(() -> new IllegalArgumentException("Backend ID not found: " + id));
    }

    /**
     * Finds the name of the backend identified by the given backend ID.
     *
     * @param id backend ID
     * @return optional containing the backend name if present in the registry
     */
    public Optional<String> findNameOf(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            MemorySegment ptr = PrismNative.prismRegistryName(handle, id.id());
            if (NativeUtils.isNull(ptr)) {
                return Optional.empty();
            }
            return Optional.of(NativeUtils.readCString(ptr));
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the priority of the backend with the given ID.
     *
     * @param id backend ID
     * @return non-negative priority integer (higher means preferred)
     * @throws IllegalArgumentException if the backend ID is not present in the registry
     */
    public int getPriorityOf(BackendId id) {
        return findPriorityOf(id).orElseThrow(() -> new IllegalArgumentException("Backend ID not found: " + id));
    }

    /**
     * Finds the priority of the backend with the given ID.
     *
     * @param id backend ID
     * @return optional containing the priority if present in the registry
     */
    public OptionalInt findPriorityOf(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            int priority = PrismNative.prismRegistryPriority(handle, id.id());
            return priority < 0 ? OptionalInt.empty() : OptionalInt.of(priority);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Checks if a backend with the given ID exists in the registry.
     *
     * @param id backend ID
     * @return {@code true} if registered, {@code false} otherwise
     */
    public boolean exists(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            return PrismNative.prismRegistryExists(handle, id.id());
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Probes whether the backend with the given ID is currently supported at runtime without
     * fully initializing it.
     * <p>
     * This is an advisory probe (equivalent to querying
     * {@link BackendFeatures#isSupportedAtRuntime()} on an uninitialized backend instance);
     * subsequent initialization may still fail.
     *
     * @param id backend ID to probe
     * @return {@code true} if the backend exists and reports runtime availability, {@code false} otherwise
     */
    public boolean isBackendAvailable(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            MemorySegment candidate = PrismNative.prismRegistryCreate(handle, id.id());
            if (NativeUtils.isNull(candidate)) {
                return false;
            }
            try {
                long features = PrismNative.prismBackendGetFeatures(candidate);
                return (features & BackendFeatures.BIT_IS_SUPPORTED_AT_RUNTIME) != 0L;
            } finally {
                PrismNative.prismBackendFree(candidate);
            }
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Retrieves an existing shared backend instance if one is currently alive in the registry cache.
     * Unlike {@link #acquire(BackendId)}, this does not create a new backend if none is active.
     * If the cached instance has not yet been initialized, it is initialized before returning.
     *
     * @param id backend ID
     * @return optional containing the active shared {@link Backend} instance if present
     */
    public Optional<Backend> get(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            MemorySegment ptr = PrismNative.prismRegistryGet(handle, id.id());
            if (NativeUtils.isNull(ptr)) {
                return Optional.empty();
            }
            return Optional.of(new Backend(ptr, false));
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Creates and initializes a new owned instance of the backend with the specified ID.
     *
     * @param id backend ID
     * @return newly created and initialized {@link Backend} instance
     */
    public Backend create(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            if (!PrismNative.prismRegistryExists(handle, id.id())) {
                throw new PrismException.InvalidParam("Unknown backend: " + id);
            }
            MemorySegment ptr = PrismNative.prismRegistryCreate(handle, id.id());
            if (NativeUtils.isNull(ptr)) {
                throw new PrismException.Internal("Failed to create backend: " + id);
            }
            return new Backend(ptr, false);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Creates and initializes a new owned instance of the highest-priority available backend.
     *
     * @return newly created {@link Backend} instance
     */
    public Backend createBest() {
        lock.readLock().lock();
        try {
            checkClosed();
            MemorySegment ptr = PrismNative.prismRegistryCreateBest(handle);
            if (NativeUtils.isNull(ptr)) {
                throw new PrismException.BackendNotAvailable("No suitable PRISM backend available on this system");
            }
            return new Backend(ptr, true);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Acquires and initializes a shared instance of the backend with the specified ID.
     *
     * @param id backend ID
     * @return acquired {@link Backend} instance
     */
    public Backend acquire(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            if (!PrismNative.prismRegistryExists(handle, id.id())) {
                throw new PrismException.InvalidParam("Unknown backend: " + id);
            }
            MemorySegment ptr = PrismNative.prismRegistryAcquire(handle, id.id());
            if (NativeUtils.isNull(ptr)) {
                throw new PrismException.Internal("Failed to acquire backend: " + id);
            }
            return new Backend(ptr, false);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Acquires a shared instance of the highest-priority available backend.
     *
     * @return acquired {@link Backend} instance
     */
    public Backend acquireBest() {
        lock.readLock().lock();
        try {
            checkClosed();
            MemorySegment ptr = PrismNative.prismRegistryAcquireBest(handle);
            if (NativeUtils.isNull(ptr)) {
                throw new PrismException.BackendNotAvailable("No suitable PRISM backend available on this system");
            }
            return new Backend(ptr, true);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Pauses background availability polling for this context.
     * No-op if availability monitoring is not enabled or already paused.
     */
    public void pauseAvailabilityPolling() {
        lock.readLock().lock();
        try {
            checkClosed();
            PrismNative.prismAvailabilityPollPause(handle);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Resumes background availability polling for this context.
     * No-op if availability monitoring is not enabled or not paused.
     */
    public void resumeAvailabilityPolling() {
        lock.readLock().lock();
        try {
            checkClosed();
            PrismNative.prismAvailabilityPollResume(handle);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Shuts down this PRISM context and stops any background availability polling.
     * <p>
     * Any {@link Backend} instances previously obtained from this context remain valid and
     * must be closed independently.
     */
    @Override
    public void close() {
        lock.writeLock().lock();
        try {
            if (closed) {
                return;
            }
            closed = true;
            cleanable.clean();
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Checks whether this context has been closed.
     *
     * @return {@code true} if closed, {@code false} otherwise
     */
    public boolean isClosed() {
        return closed;
    }

    private void checkClosed() {
        if (closed) {
            throw new IllegalStateException("Context is already closed");
        }
    }

    /**
     * Builder for configuring and creating a {@link Context}.
     * <p>
     * Availability polling options are ignored when no {@link AvailabilityListener} is set,
     * matching the PRISM C and Python APIs. {@code autoPowerManage} defaults to {@code true}.
     */
    public static final class Builder {
        private Registry registry;
        private AvailabilityListener availabilityListener;
        private Runnable baselineCallback;
        private Executor availabilityExecutor;
        private int pollIntervalMs = 0;
        private int debounceSamples = 0;
        private int backoffMaxMs = 0;
        private boolean autoPowerManage = true;

        /**
         * Creates a new context builder with default settings.
         */
        public Builder() {
        }

        /**
         * Binds the context to a custom frozen {@link Registry} instead of the global registry.
         *
         * @param registry frozen registry to use, or {@code null} for the global registry
         * @return this builder
         */
        public Builder withRegistry(Registry registry) {
            this.registry = registry;
            return this;
        }

        /**
         * Sets an availability listener to receive callbacks when backend availability changes,
         * or {@code null} to disable background availability monitoring.
         *
         * @param listener availability listener, or {@code null}
         * @return this builder
         */
        public Builder withAvailabilityListener(AvailabilityListener listener) {
            this.availabilityListener = listener;
            return this;
        }

        /**
         * Sets a custom {@link Executor} on which availability and baseline callbacks will be
         * invoked, or {@code null} to use the default dedicated coalescing daemon thread.
         *
         * @param executor callback executor, or {@code null} for the default dispatcher
         * @return this builder
         */
        public Builder withAvailabilityExecutor(Executor executor) {
            this.availabilityExecutor = executor;
            return this;
        }

        /**
         * Sets the base backend availability polling interval. {@link Duration#ZERO} selects
         * PRISM's default (1000 ms).
         *
         * @param interval non-negative polling interval (at most {@code 2^32 - 1} ms)
         * @return this builder
         */
        public Builder withPollInterval(Duration interval) {
            Objects.requireNonNull(interval, "interval must not be null");
            this.pollIntervalMs = toUint32Millis(interval, "pollInterval");
            return this;
        }

        /**
         * Sets the number of consecutive agreeing samples required before confirming a change.
         * {@code 0} selects PRISM's default (2); {@code 1} reports changes immediately.
         *
         * @param debounceSamples non-negative number of samples
         * @return this builder
         */
        public Builder withDebounceSamples(int debounceSamples) {
            if (debounceSamples < 0) {
                throw new IllegalArgumentException("debounceSamples must be non-negative: " + debounceSamples);
            }
            this.debounceSamples = debounceSamples;
            return this;
        }

        /**
         * Sets the upper bound for adaptive polling backoff. {@link Duration#ZERO}, or a value
         * not greater than the base poll interval, disables backoff.
         *
         * @param backoffMax non-negative maximum backoff interval (at most {@code 2^32 - 1} ms)
         * @return this builder
         */
        public Builder withBackoffMax(Duration backoffMax) {
            Objects.requireNonNull(backoffMax, "backoffMax must not be null");
            this.backoffMaxMs = toUint32Millis(backoffMax, "backoffMax");
            return this;
        }

        /**
         * Enables or disables automatic power management for availability polling.
         * Defaults to {@code true}.
         *
         * @param autoPowerManage {@code true} to pause polling while the system is suspended
         * @return this builder
         */
        public Builder withAutoPowerManage(boolean autoPowerManage) {
            this.autoPowerManage = autoPowerManage;
            return this;
        }

        /**
         * Sets a callback invoked once when the initial availability baseline scan completes.
         *
         * @param callback baseline completion callback, or {@code null}
         * @return this builder
         */
        public Builder withBaselineCallback(Runnable callback) {
            this.baselineCallback = callback;
            return this;
        }

        private static int toUint32Millis(Duration duration, String name) {
            if (duration.isNegative()) {
                throw new IllegalArgumentException(name + " must not be negative: " + duration);
            }
            long millis = duration.toMillis();
            if (millis > MAX_UINT32) {
                throw new IllegalArgumentException(name + " exceeds 32-bit millisecond limit: " + duration);
            }
            return (int) millis;
        }

        /**
         * Builds and initializes the configured {@link Context}.
         *
         * @return newly initialized PRISM context
         */
        public Context build() {
            return new Context(this);
        }
    }
}
