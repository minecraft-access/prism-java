package org.mcaccess.prism;

import org.mcaccess.prism.natives.PrismNative;

import java.lang.foreign.MemorySegment;
import java.lang.ref.Cleaner;
import java.lang.ref.Reference;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Function;

/**
 * An immutable, frozen PRISM backend registry produced by {@link RegistryBuilder#freeze()}.
 * <p>
 * A {@link Registry} can be bound to one or more {@link Context} instances via
 * {@link Context#Context(Registry)} or {@link Context.Builder#withRegistry(Registry)}.
 * Each context retains its own native reference to the registry, so this handle may be closed
 * once the desired contexts have been created.
 */
public final class Registry implements AutoCloseable {
    private final MemorySegment handle;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Cleaner.Cleanable cleanable;
    private volatile boolean closed = false;

    private static final class NativeState implements Runnable {
        private final MemorySegment handle;
        private final AtomicBoolean released = new AtomicBoolean(false);

        NativeState(MemorySegment handle) {
            this.handle = handle;
        }

        @Override
        public void run() {
            if (released.compareAndSet(false, true) && !NativeUtils.isNull(handle)) {
                PrismNative.prismRegistryRelease(handle);
            }
        }
    }

    Registry(MemorySegment handle) {
        if (NativeUtils.isNull(handle)) {
            throw new IllegalArgumentException("Registry handle must not be NULL");
        }
        try {
            this.handle = handle;
            this.cleanable = NativeUtils.CLEANER.register(this, new NativeState(handle));
        } catch (Throwable t) {
            PrismNative.prismRegistryRelease(handle);
            throw t;
        }
    }

    <T> T withNativeHandle(Function<MemorySegment, T> action) {
        lock.readLock().lock();
        try {
            if (closed) {
                throw new IllegalStateException("Registry is already closed");
            }
            return action.apply(handle);
        } finally {
            Reference.reachabilityFence(this);
            lock.readLock().unlock();
        }
    }

    /**
     * Checks whether this registry handle has been closed.
     *
     * @return {@code true} if closed, {@code false} otherwise
     */
    public boolean isClosed() {
        return closed;
    }

    /**
     * Releases this handle's native reference to the frozen registry.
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
}
