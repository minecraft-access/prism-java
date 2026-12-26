package org.mcaccess.prism;

import org.mcaccess.prism.natives.PrismAvailabilityBaselineCallback;
import org.mcaccess.prism.natives.PrismAvailabilityCallback;
import org.mcaccess.prism.natives.PrismConfig;
import org.mcaccess.prism.natives.prism_h;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.ref.Cleaner;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;

/**
 * The PRISM context manages backend registration, availability monitoring, and lifecycle.
 * <p>
 * Closing a {@code Context} automatically closes any still-open child {@link Backend}
 * instances created or acquired from it before shutting down the native context. Unclosed
 * contexts are also registered with a {@link Cleaner} safety net.
 */
public final class Context implements AutoCloseable {
    private final MemorySegment handle;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Object childrenLock = new Object();
    private final Set<Backend> children = Collections.newSetFromMap(new WeakHashMap<>());
    private final Cleaner.Cleanable cleanable;
    private volatile boolean closed = false;

    private static final class NativeState implements Runnable {
        private final MemorySegment handle;
        private final Arena callbackArena;
        private final AtomicBoolean freed = new AtomicBoolean(false);

        NativeState(MemorySegment handle, Arena callbackArena) {
            this.handle = handle;
            this.callbackArena = callbackArena;
        }

        @Override
        public void run() {
            if (freed.compareAndSet(false, true)) {
                try {
                    if (!NativeUtils.isNull(handle)) {
                        prism_h.prism_shutdown(handle);
                    }
                } finally {
                    if (callbackArena != null) {
                        callbackArena.close();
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

    /**
     * Initializes a new PRISM context configured via the given consumer.
     *
     * @param configurer consumer to configure the context builder
     */
    public Context(Consumer<Builder> configurer) {
        this(buildFromConfigurer(configurer));
    }

    private static Builder buildFromConfigurer(Consumer<Builder> configurer) {
        Objects.requireNonNull(configurer, "configurer must not be null");
        Builder builder = new Builder();
        configurer.accept(builder);
        return builder;
    }

    private Context(Builder builder) {
        builder.validate();
        NativeUtils.ensureLoaded();

        boolean needsConfig = builder.registry != null || builder.availabilityListener != null;
        if (!needsConfig) {
            MemorySegment ptr = prism_h.prism_init(MemorySegment.NULL);
            if (NativeUtils.isNull(ptr)) {
                throw new PrismException.NotInitialized("PRISM could not be initialized");
            }
            this.handle = ptr;
            this.cleanable = NativeUtils.CLEANER.register(this, new NativeState(ptr, null));
            return;
        }

        Arena callbackArena = builder.availabilityListener != null ? Arena.ofShared() : null;
        try (Arena configArena = Arena.ofConfined()) {
            MemorySegment configSeg = prism_h.prism_config_init(configArena);

            if (builder.availabilityListener != null) {
                AvailabilityListener listener = builder.availabilityListener;
                PrismAvailabilityCallback.Function cb = (userdata, backendId, nameSeg, available) -> {
                    try {
                        String name = NativeUtils.readCString(nameSeg);
                        BackendId id = BackendId.of(backendId);
                        listener.onAvailabilityChanged(id, name, available);
                    } catch (Throwable ignored) {
                        // Never allow exceptions to escape an FFM upcall stub into native polling thread
                    }
                };
                MemorySegment stub = PrismAvailabilityCallback.allocate(cb, callbackArena);
                PrismConfig.availability_callback(configSeg, stub);

                if (builder.pollIntervalMs != null) {
                    PrismConfig.availability_poll_interval_ms(configSeg, builder.pollIntervalMs);
                }
                if (builder.debounceSamples != null) {
                    PrismConfig.availability_debounce_samples(configSeg, builder.debounceSamples);
                }
                if (builder.backoffMaxMs != null) {
                    PrismConfig.availability_backoff_max_ms(configSeg, builder.backoffMaxMs);
                }
                if (builder.autoPowerManage != null) {
                    PrismConfig.availability_auto_power_manage(configSeg, builder.autoPowerManage);
                }
                if (builder.baselineCallback != null) {
                    Runnable baseline = builder.baselineCallback;
                    PrismAvailabilityBaselineCallback.Function bcb = (userdata) -> {
                        try {
                            baseline.run();
                        } catch (Throwable ignored) {
                            // Never allow exceptions to escape an FFM upcall stub into native polling thread
                        }
                    };
                    MemorySegment bStub = PrismAvailabilityBaselineCallback.allocate(bcb, callbackArena);
                    PrismConfig.availability_baseline_callback(configSeg, bStub);
                }
            }

            MemorySegment ptr;
            if (builder.registry != null) {
                ptr = builder.registry.withNativeHandle(regHandle -> {
                    PrismConfig.registry(configSeg, regHandle);
                    return prism_h.prism_init(configSeg);
                });
            } else {
                ptr = prism_h.prism_init(configSeg);
            }

            if (NativeUtils.isNull(ptr)) {
                throw new PrismException.NotInitialized("PRISM could not be initialized");
            }

            this.handle = ptr;
            this.cleanable = NativeUtils.CLEANER.register(this, new NativeState(ptr, callbackArena));
        } catch (Throwable t) {
            if (callbackArena != null) {
                callbackArena.close();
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

    void registerChild(Backend backend) {
        synchronized (childrenLock) {
            children.add(backend);
        }
    }

    void unregisterChild(Backend backend) {
        synchronized (childrenLock) {
            children.remove(backend);
        }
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
            return Math.toIntExact(prism_h.prism_registry_count(handle));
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
            int count = Math.toIntExact(prism_h.prism_registry_count(handle));
            List<BackendId> ids = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                ids.add(BackendId.of(prism_h.prism_registry_id_at(handle, i)));
            }
            return List.copyOf(ids);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the backend ID for the backend at the specified index (in descending priority order).
     *
     * @param index 0-based index in the backend registry
     * @return backend ID
     */
    public BackendId getIdOf(int index) {
        if (index < 0) {
            throw new IndexOutOfBoundsException("Invalid backend index: " + index);
        }
        lock.readLock().lock();
        try {
            checkClosed();
            long id = prism_h.prism_registry_id_at(handle, index);
            if (id == 0L) {
                throw new IndexOutOfBoundsException("Invalid backend index: " + index);
            }
            return BackendId.of(id);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the backend ID for the backend with the given name.
     *
     * @param name backend name
     * @return backend ID
     */
    public BackendId getIdOf(String name) {
        return findIdOf(name).orElseThrow(() -> new IllegalArgumentException("No backend named '" + name + "'"));
    }

    /**
     * Finds the backend ID for the backend with the given name.
     *
     * @param name backend name
     * @return optional containing the backend ID if found
     */
    public Optional<BackendId> findIdOf(String name) {
        Objects.requireNonNull(name, "name must not be null");
        if (name.isEmpty() || name.indexOf('\0') >= 0) {
            return Optional.empty();
        }
        lock.readLock().lock();
        try {
            checkClosed();
            try (Arena localArena = Arena.ofConfined()) {
                MemorySegment nameSeg = localArena.allocateFrom(name);
                long id = prism_h.prism_registry_id(handle, nameSeg);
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
     */
    public String getNameOf(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            MemorySegment ptr = prism_h.prism_registry_name(handle, id.id());
            if (NativeUtils.isNull(ptr)) {
                throw new IllegalArgumentException("Backend ID not found: " + id);
            }
            return NativeUtils.readCString(ptr);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Gets the priority of the backend with the given ID.
     *
     * @param id backend ID
     * @return priority integer (higher means preferred)
     */
    public int getPriorityOf(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            if (!prism_h.prism_registry_exists(handle, id.id())) {
                throw new IllegalArgumentException("Backend ID not found: " + id);
            }
            return prism_h.prism_registry_priority(handle, id.id());
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Checks if a backend with the given ID exists in the registry.
     *
     * @param id backend ID
     * @return {@code true} if exists, {@code false} otherwise
     */
    public boolean exists(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            return prism_h.prism_registry_exists(handle, id.id());
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Retrieves an existing shared backend instance if one is currently alive in the registry.
     * Unlike {@link #acquire(BackendId)}, this does not instantiate a new backend if none is currently active.
     *
     * @param id backend ID
     * @return optional containing the active shared Backend instance if present
     */
    public Optional<Backend> get(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            MemorySegment ptr = prism_h.prism_registry_get(handle, id.id());
            if (NativeUtils.isNull(ptr)) {
                return Optional.empty();
            }
            return Optional.of(new Backend(this, ptr, true));
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Creates a new owned instance of the backend with the specified ID.
     *
     * @param id backend ID
     * @return newly created Backend instance
     */
    public Backend create(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            if (!prism_h.prism_registry_exists(handle, id.id())) {
                throw new PrismException.InvalidParam("Unknown backend: " + id);
            }
            MemorySegment ptr = prism_h.prism_registry_create(handle, id.id());
            if (NativeUtils.isNull(ptr)) {
                throw new PrismException.BackendNotAvailable("Failed to create backend: " + id);
            }
            return new Backend(this, ptr, false);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Creates a new owned instance of the highest priority available backend.
     *
     * @return newly created Backend instance
     */
    public Backend createBest() {
        lock.readLock().lock();
        try {
            checkClosed();
            MemorySegment ptr = prism_h.prism_registry_create_best(handle);
            if (NativeUtils.isNull(ptr)) {
                throw new PrismException.BackendNotAvailable("No suitable PRISM backend available on this system");
            }
            return new Backend(this, ptr, true);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Acquires a shared instance of the backend with the specified ID.
     *
     * @param id backend ID
     * @return acquired Backend instance
     */
    public Backend acquire(BackendId id) {
        Objects.requireNonNull(id, "id must not be null");
        lock.readLock().lock();
        try {
            checkClosed();
            if (!prism_h.prism_registry_exists(handle, id.id())) {
                throw new PrismException.InvalidParam("Unknown backend: " + id);
            }
            MemorySegment ptr = prism_h.prism_registry_acquire(handle, id.id());
            if (NativeUtils.isNull(ptr)) {
                throw new PrismException.BackendNotAvailable("Failed to acquire backend: " + id);
            }
            return new Backend(this, ptr, false);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Acquires a shared instance of the highest priority available backend.
     *
     * @return acquired Backend instance
     */
    public Backend acquireBest() {
        lock.readLock().lock();
        try {
            checkClosed();
            MemorySegment ptr = prism_h.prism_registry_acquire_best(handle);
            if (NativeUtils.isNull(ptr)) {
                throw new PrismException.BackendNotAvailable("No suitable PRISM backend available on this system");
            }
            return new Backend(this, ptr, true);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Pauses background availability polling for this context.
     */
    public void pauseAvailabilityPolling() {
        lock.readLock().lock();
        try {
            checkClosed();
            prism_h.prism_availability_poll_pause(handle);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Resumes background availability polling for this context.
     */
    public void resumeAvailabilityPolling() {
        lock.readLock().lock();
        try {
            checkClosed();
            prism_h.prism_availability_poll_resume(handle);
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public void close() {
        lock.writeLock().lock();
        try {
            if (closed) {
                return;
            }
            closed = true;

            List<Backend> openChildren;
            synchronized (childrenLock) {
                openChildren = new ArrayList<>(children);
                children.clear();
            }
            for (Backend child : openChildren) {
                if (child != null && !child.isClosed()) {
                    child.close();
                }
            }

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
     */
    public static final class Builder {
        private Registry registry;
        private AvailabilityListener availabilityListener;
        private Integer pollIntervalMs;
        private Integer debounceSamples;
        private Integer backoffMaxMs;
        private Boolean autoPowerManage;
        private Runnable baselineCallback;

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
         * Sets an availability listener to receive callbacks when backend availability changes.
         *
         * @param listener the availability listener
         * @return this builder
         */
        public Builder withAvailabilityListener(AvailabilityListener listener) {
            this.availabilityListener = listener;
            return this;
        }

        /**
         * Sets the backend availability polling interval in milliseconds.
         * Requires {@link #withAvailabilityListener(AvailabilityListener)} to be set.
         *
         * @param pollIntervalMs non-negative polling interval in milliseconds
         * @return this builder
         */
        public Builder withPollIntervalMs(int pollIntervalMs) {
            if (pollIntervalMs < 0) {
                throw new IllegalArgumentException("pollIntervalMs must be non-negative: " + pollIntervalMs);
            }
            this.pollIntervalMs = pollIntervalMs;
            return this;
        }

        /**
         * Sets the number of debounce samples for backend availability checks.
         * Requires {@link #withAvailabilityListener(AvailabilityListener)} to be set.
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
         * Sets the maximum backoff interval in milliseconds for availability polling.
         * Requires {@link #withAvailabilityListener(AvailabilityListener)} to be set.
         *
         * @param backoffMaxMs non-negative maximum backoff in milliseconds
         * @return this builder
         */
        public Builder withBackoffMaxMs(int backoffMaxMs) {
            if (backoffMaxMs < 0) {
                throw new IllegalArgumentException("backoffMaxMs must be non-negative: " + backoffMaxMs);
            }
            this.backoffMaxMs = backoffMaxMs;
            return this;
        }

        /**
         * Enables or disables automatic power management for availability polling.
         * Requires {@link #withAvailabilityListener(AvailabilityListener)} to be set.
         *
         * @param autoPowerManage {@code true} to enable auto power management
         * @return this builder
         */
        public Builder withAutoPowerManage(boolean autoPowerManage) {
            this.autoPowerManage = autoPowerManage;
            return this;
        }

        /**
         * Sets a callback invoked when the initial availability baseline has completed.
         * Requires {@link #withAvailabilityListener(AvailabilityListener)} to be set.
         *
         * @param callback baseline completion callback
         * @return this builder
         */
        public Builder withBaselineCallback(Runnable callback) {
            this.baselineCallback = callback;
            return this;
        }

        private void validate() {
            if (availabilityListener == null && (
                    pollIntervalMs != null
                            || debounceSamples != null
                            || backoffMaxMs != null
                            || autoPowerManage != null
                            || baselineCallback != null
            )) {
                throw new IllegalStateException(
                        "Availability polling options require an AvailabilityListener to be configured via withAvailabilityListener(...)"
                );
            }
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
