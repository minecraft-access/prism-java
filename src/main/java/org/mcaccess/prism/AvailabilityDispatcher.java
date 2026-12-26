package org.mcaccess.prism;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Off-thread dispatcher for PRISM availability and baseline callbacks.
 * <p>
 * Keeps Prism's native C++ polling thread free from blocking user code and avoids self-deadlock
 * when user callbacks invoke {@link Context#close()}. When no custom {@link Executor} is provided,
 * a dedicated daemon thread delivers events in order while coalescing queued transitions per
 * {@link BackendId}.
 */
final class AvailabilityDispatcher {
    private static final System.Logger LOG = System.getLogger("org.mcaccess.prism.dispatch");
    private static final long SHUTDOWN_TIMEOUT_MS = 5_000L;

    private record AvailabilityEvent(AvailabilityListener listener, BackendId id, String name, boolean available) {
    }

    private final Executor externalExecutor;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    // Coalescing queue shared by both the built-in daemon worker thread and external executors.
    private final Object monitor = new Object();
    private final LinkedHashMap<BackendId, AvailabilityEvent> pendingEvents = new LinkedHashMap<>();
    private Runnable pendingBaseline;
    private boolean drainScheduled = false;
    private final Thread workerThread;

    AvailabilityDispatcher(Executor externalExecutor) {
        this.externalExecutor = externalExecutor;
        if (externalExecutor == null) {
            this.workerThread = new Thread(this::runLoop, "prism-availability-dispatch");
            this.workerThread.setDaemon(true);
            this.workerThread.start();
        } else {
            this.workerThread = null;
        }
    }

    void submitBaseline(Runnable baselineCallback) {
        if (closed.get()) {
            return;
        }
        boolean scheduleExternal = false;
        synchronized (monitor) {
            if (closed.get()) {
                return;
            }
            pendingBaseline = baselineCallback;
            if (externalExecutor != null) {
                if (!drainScheduled) {
                    drainScheduled = true;
                    scheduleExternal = true;
                }
            } else {
                monitor.notifyAll();
            }
        }
        if (scheduleExternal) {
            scheduleExternalRun();
        }
    }

    void submitAvailability(AvailabilityListener listener, BackendId id, String name, boolean available) {
        if (closed.get()) {
            return;
        }
        boolean scheduleExternal = false;
        synchronized (monitor) {
            if (closed.get()) {
                return;
            }
            // Coalesce waiting updates for the same backend to the latest observed state.
            pendingEvents.put(id, new AvailabilityEvent(listener, id, name, available));
            if (externalExecutor != null) {
                if (!drainScheduled) {
                    drainScheduled = true;
                    scheduleExternal = true;
                }
            } else {
                monitor.notifyAll();
            }
        }
        if (scheduleExternal) {
            scheduleExternalRun();
        }
    }

    private void scheduleExternalRun() {
        try {
            externalExecutor.execute(this::drainOneExternal);
        } catch (Throwable t) {
            synchronized (monitor) {
                drainScheduled = false;
            }
            LOG.log(System.Logger.Level.ERROR, "Failed to schedule availability dispatch task", t);
        }
    }

    private void drainOneExternal() {
        Runnable baselineToRun = null;
        AvailabilityEvent eventToRun = null;
        synchronized (monitor) {
            if (closed.get()) {
                drainScheduled = false;
                return;
            }
            if (pendingBaseline != null) {
                baselineToRun = pendingBaseline;
                pendingBaseline = null;
            } else {
                Iterator<Map.Entry<BackendId, AvailabilityEvent>> it = pendingEvents.entrySet().iterator();
                if (it.hasNext()) {
                    eventToRun = it.next().getValue();
                    it.remove();
                } else {
                    drainScheduled = false;
                    return;
                }
            }
        }
        try {
            if (baselineToRun != null) {
                invokeBaseline(baselineToRun);
            } else {
                invokeAvailability(eventToRun.listener(), eventToRun.id(), eventToRun.name(), eventToRun.available());
            }
        } finally {
            boolean scheduleNext = false;
            synchronized (monitor) {
                if (!closed.get() && (pendingBaseline != null || !pendingEvents.isEmpty())) {
                    scheduleNext = true;
                } else {
                    drainScheduled = false;
                }
            }
            if (scheduleNext) {
                scheduleExternalRun();
            }
        }
    }

    private void runLoop() {
        while (true) {
            Runnable baselineToRun = null;
            AvailabilityEvent eventToRun = null;
            synchronized (monitor) {
                while (!closed.get() && pendingBaseline == null && pendingEvents.isEmpty()) {
                    try {
                        monitor.wait();
                    } catch (InterruptedException ignored) {
                        if (closed.get()) {
                            return;
                        }
                    }
                }
                if (closed.get()) {
                    return;
                }
                if (pendingBaseline != null) {
                    baselineToRun = pendingBaseline;
                    pendingBaseline = null;
                } else {
                    Iterator<Map.Entry<BackendId, AvailabilityEvent>> it = pendingEvents.entrySet().iterator();
                    if (it.hasNext()) {
                        eventToRun = it.next().getValue();
                        it.remove();
                    }
                }
            }
            if (baselineToRun != null) {
                invokeBaseline(baselineToRun);
            } else if (eventToRun != null) {
                invokeAvailability(eventToRun.listener(), eventToRun.id(), eventToRun.name(), eventToRun.available());
            }
        }
    }

    private static void invokeBaseline(Runnable callback) {
        try {
            callback.run();
        } catch (Throwable t) {
            LOG.log(System.Logger.Level.ERROR, "Baseline callback threw an uncaught exception", t);
        }
    }

    private static void invokeAvailability(AvailabilityListener listener, BackendId id, String name, boolean available) {
        try {
            listener.onAvailabilityChanged(id, name, available);
        } catch (Throwable t) {
            LOG.log(System.Logger.Level.ERROR, "Availability listener threw an uncaught exception for " + id, t);
        }
    }

    void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        synchronized (monitor) {
            pendingBaseline = null;
            pendingEvents.clear();
            monitor.notifyAll();
        }
        if (workerThread != null) {
            // Avoid self-join deadlock when Context.close() is invoked from within a listener.
            if (Thread.currentThread() != workerThread) {
                try {
                    workerThread.join(SHUTDOWN_TIMEOUT_MS);
                    if (workerThread.isAlive()) {
                        LOG.log(System.Logger.Level.WARNING, "Availability dispatcher shutdown timed out");
                        workerThread.interrupt();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }
}
