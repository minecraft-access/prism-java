package org.mcaccess.prism;

import org.mcaccess.prism.natives.PrismLogCallback;
import org.mcaccess.prism.natives.PrismLogHandler;
import org.mcaccess.prism.natives.prism_h;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Main entry point and utility methods for the PRISM speech and screen reader library.
 */
public final class Prism {
    private static final Object LOG_LOCK = new Object();
    private static volatile LogCallback logCallback;
    private static volatile boolean logShutDown = false;
    private static MemorySegment logStub;

    private Prism() {
    }

    /**
     * Ensures that the native PRISM library has been unpacked and loaded into the JVM.
     */
    public static void load() {
        NativeUtils.ensureLoaded();
    }

    /**
     * Creates and initializes a new default {@link Context}.
     *
     * @return newly initialized PRISM context
     */
    public static Context createContext() {
        return new Context();
    }

    /**
     * Creates and initializes a new {@link Context} bound to the given frozen {@link Registry}.
     *
     * @param registry frozen registry to bind to this context
     * @return newly initialized PRISM context
     */
    public static Context createContext(Registry registry) {
        return new Context(registry);
    }

    /**
     * Creates and initializes a new {@link Context} configured using the given builder action.
     *
     * @param configurer consumer configuring the context builder
     * @return newly initialized PRISM context
     */
    public static Context createContext(Consumer<Context.Builder> configurer) {
        return new Context(configurer);
    }

    /**
     * Creates a new {@link RegistryBuilder} for registering custom Java backends or native plugin libraries.
     *
     * @return new registry builder
     */
    public static RegistryBuilder createRegistryBuilder() {
        return new RegistryBuilder();
    }

    /**
     * Gets the human-readable description for a PRISM error code.
     *
     * @param errorCode the numeric error code
     * @return human-readable error description
     */
    public static String getErrorString(int errorCode) {
        NativeUtils.ensureLoaded();
        MemorySegment ptr = prism_h.prism_error_string(errorCode);
        String msg = NativeUtils.readCString(ptr);
        return msg.isEmpty() ? "Unknown error (" + errorCode + ")" : msg;
    }

    /**
     * Checks whether PRISM native libraries can be successfully loaded on this system.
     *
     * @return {@code true} if PRISM is available, {@code false} otherwise
     */
    public static boolean isAvailable() {
        try {
            NativeUtils.ensureLoaded();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Gets the runtime version integer of the loaded native PRISM library.
     *
     * @return runtime version packed integer
     */
    public static int getVersion() {
        NativeUtils.ensureLoaded();
        return prism_h.prism_version();
    }

    /**
     * Gets the runtime version string of the loaded native PRISM library (e.g. "0.18.4").
     *
     * @return human-readable version string
     */
    public static String getVersionString() {
        NativeUtils.ensureLoaded();
        MemorySegment ptr = prism_h.prism_version_string();
        return NativeUtils.readCString(ptr);
    }

    /**
     * Gets the compile-time major version of the PRISM C API headers.
     *
     * @return compile-time major version
     */
    public static int getCompileVersionMajor() {
        return prism_h.PRISM_VERSION_MAJOR();
    }

    /**
     * Gets the compile-time minor version of the PRISM C API headers.
     *
     * @return compile-time minor version
     */
    public static int getCompileVersionMinor() {
        return prism_h.PRISM_VERSION_MINOR();
    }

    /**
     * Gets the compile-time patch version of the PRISM C API headers.
     *
     * @return compile-time patch version
     */
    public static int getCompileVersionPatch() {
        return prism_h.PRISM_VERSION_PATCH();
    }

    /**
     * Gets the compile-time SemVer prerelease identifier of the PRISM C API headers,
     * or an empty string if this is not a prerelease build.
     *
     * @return compile-time prerelease identifier
     */
    public static String getCompileVersionPrerelease() {
        return NativeUtils.readCString(prism_h.PRISM_VERSION_PRERELEASE());
    }

    /**
     * Gets the compile-time SemVer build metadata of the PRISM C API headers,
     * or an empty string if no build metadata is present.
     *
     * @return compile-time build metadata
     */
    public static String getCompileVersionBuild() {
        return NativeUtils.readCString(prism_h.PRISM_VERSION_BUILD());
    }

    /**
     * Gets the compile-time version string of the PRISM C API headers.
     *
     * @return compile-time version string
     */
    public static String getCompileVersionString() {
        return NativeUtils.readCString(prism_h.PRISM_VERSION_STRING());
    }

    /**
     * Checks whether automatic power management for availability polling is supported on this platform.
     *
     * @return {@code true} if supported, {@code false} otherwise
     */
    public static boolean isAvailabilityAutoPowerSupported() {
        NativeUtils.ensureLoaded();
        return prism_h.prism_availability_auto_power_supported();
    }

    /**
     * Sets the minimum severity level for PRISM log messages.
     *
     * @param level minimum log level to emit (or {@link LogLevel#NONE} to disable logging)
     * @return the previous log level
     */
    public static LogLevel setLogLevel(LogLevel level) {
        Objects.requireNonNull(level, "level must not be null");
        NativeUtils.ensureLoaded();
        int prev = prism_h.prism_set_log_level(level.getLevel());
        return LogLevel.fromLevel(prev);
    }

    /**
     * Sets a custom callback to receive asynchronous PRISM log messages, or {@code null} to clear it.
     *
     * @param callback log callback, or {@code null} to disable custom log handling
     * @return the previously registered Java {@link LogCallback}, or {@code null} if none was set
     */
    public static LogCallback setLogCallback(LogCallback callback) {
        NativeUtils.ensureLoaded();
        synchronized (LOG_LOCK) {
            if (logShutDown) {
                throw new IllegalStateException("PRISM logging subsystem has already been shut down");
            }
            LogCallback previous = logCallback;
            logCallback = callback;
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment handler = PrismLogHandler.allocate(arena);
                if (callback != null) {
                    if (logStub == null) {
                        PrismLogCallback.Function fn = (userdata, level, sourcePtr, messagePtr) -> {
                            LogCallback cb = logCallback;
                            if (cb != null) {
                                try {
                                    cb.onLog(
                                            LogLevel.fromLevel(level),
                                            NativeUtils.readCString(sourcePtr),
                                            NativeUtils.readCString(messagePtr)
                                    );
                                } catch (Throwable ignored) {
                                    // Never allow exceptions to escape an FFM upcall stub into the native logger thread
                                }
                            }
                        };
                        logStub = PrismLogCallback.allocate(fn, Arena.global());
                        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                            try {
                                flushLog();
                                shutdownLog();
                            } catch (Throwable ignored) {
                            }
                        }, "prism-log-shutdown"));
                    }
                    PrismLogHandler.fn(handler, logStub);
                } else {
                    PrismLogHandler.fn(handler, MemorySegment.NULL);
                }
                PrismLogHandler.userdata(handler, MemorySegment.NULL);
                prism_h.prism_set_log_handler(arena, handler);
            }
            return previous;
        }
    }

    /**
     * Submits a log message through PRISM's asynchronous logging subsystem.
     *
     * @param level   log severity level (must not be {@link LogLevel#NONE})
     * @param source  component or subsystem name
     * @param message log message text
     */
    public static void log(LogLevel level, String source, String message) {
        Objects.requireNonNull(level, "level must not be null");
        if (level == LogLevel.NONE) {
            throw new PrismException.InvalidParam("Log level must not be NONE");
        }
        NativeUtils.validateNonEmptyCString(source, "Log source");
        NativeUtils.validateNonEmptyCString(message, "Log message");
        if (logShutDown) {
            throw new IllegalStateException("PRISM logging subsystem has already been shut down");
        }
        NativeUtils.ensureLoaded();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment sourceSeg = arena.allocateFrom(source);
            MemorySegment messageSeg = arena.allocateFrom(message);
            prism_h.prism_log(level.getLevel(), sourceSeg, messageSeg);
        }
    }

    /**
     * Flushes all queued PRISM log messages and blocks until they have been delivered to the log handler.
     */
    public static void flushLog() {
        if (logShutDown) {
            return;
        }
        NativeUtils.ensureLoaded();
        prism_h.prism_log_flush();
    }

    /**
     * Shuts down PRISM's background logging thread after draining remaining queued messages.
     * Subsequent calls are no-ops.
     */
    public static void shutdownLog() {
        NativeUtils.ensureLoaded();
        synchronized (LOG_LOCK) {
            if (logShutDown) {
                return;
            }
            logShutDown = true;
            logCallback = null;
            prism_h.prism_log_shutdown();
        }
    }
}
