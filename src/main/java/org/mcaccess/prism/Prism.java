package org.mcaccess.prism;

import org.mcaccess.prism.natives.PrismNative;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Library-level utilities, native loading, version queries, and process-wide logging controls
 * for PRISM.
 * <p>
 * To create contexts and custom registries, use {@link Context}, {@link Context#builder()},
 * and {@link RegistryBuilder}.
 */
public final class Prism {
    private static final Object LOG_LOCK = new Object();
    private static final Object DELIVERY_LOCK = new Object();
    private static volatile LogCallback logCallback;
    private static volatile Thread logDeliveryThread;
    private static boolean javaHandlerInstalled = false;
    private static boolean shutdownHookRegistered = false;
    private static MemorySegment logStub;
    private static MemorySegment savedNativeLogFn = MemorySegment.NULL;
    private static MemorySegment savedNativeLogUserdata = MemorySegment.NULL;

    private Prism() {
    }

    /**
     * Ensures that the native PRISM library has been located and loaded into the JVM.
     */
    public static void load() {
        NativeUtils.ensureLoaded();
    }

    /**
     * Loads the native PRISM library from an explicit file or directory path.
     * If the library has already been loaded, this method is a no-op.
     *
     * @param libraryPath path to the native PRISM library file or directory containing it
     */
    public static void load(Path libraryPath) {
        NativeUtils.loadFrom(libraryPath);
    }

    /**
     * Checks whether the PRISM native library can be loaded on this system.
     *
     * @return {@code true} if PRISM is available, {@code false} otherwise
     */
    public static boolean isAvailable() {
        try {
            NativeUtils.ensureLoaded();
            return true;
        } catch (UnsatisfiedLinkError | RuntimeException e) {
            return false;
        }
    }

    /**
     * Gets the human-readable description for a typed {@link PrismError}.
     *
     * @param error the PRISM error value
     * @return human-readable error description
     */
    public static String getErrorString(PrismError error) {
        Objects.requireNonNull(error, "error must not be null");
        return error.getMessage();
    }

    /**
     * Gets the human-readable description for a numeric PRISM error code.
     *
     * @param errorCode the numeric PRISM C ABI error code
     * @return human-readable error description
     */
    public static String getErrorString(int errorCode) {
        NativeUtils.ensureLoaded();
        MemorySegment ptr = PrismNative.prismErrorString(errorCode);
        String msg = NativeUtils.readCString(ptr);
        return msg.isEmpty() ? "Unknown error (" + errorCode + ")" : msg;
    }

    /**
     * Gets the packed runtime version integer {@code (major << 16) | (minor << 8) | patch}
     * of the loaded native PRISM library.
     *
     * @return runtime version packed integer
     */
    public static int getVersion() {
        NativeUtils.ensureLoaded();
        return PrismNative.prismVersion();
    }

    /**
     * Gets the full Semantic Versioning 2.0.0 runtime version string of the loaded native
     * PRISM library (e.g. {@code "0.18.4"}).
     *
     * @return human-readable version string
     */
    public static String getVersionString() {
        NativeUtils.ensureLoaded();
        MemorySegment ptr = PrismNative.prismVersionString();
        return NativeUtils.readCString(ptr);
    }

    /**
     * Gets the structured runtime {@link PrismVersion} of the loaded native PRISM library.
     *
     * @return runtime version record
     */
    public static PrismVersion getPrismVersion() {
        NativeUtils.ensureLoaded();
        int encoded = PrismNative.prismVersion();
        String str = NativeUtils.readCString(PrismNative.prismVersionString());
        return PrismVersion.fromNative(encoded, str);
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
        int prev = PrismNative.prismSetLogLevel(level.getLevel());
        return LogLevel.fromLevel(prev);
    }

    /**
     * Installs a custom callback to receive asynchronous PRISM log messages, or passes
     * {@code null} to uninstall the Java callback and restore the previously installed native
     * log handler (such as the {@code PRISM_LOG} stderr handler).
     * <p>
     * Messages are delivered on PRISM's internal logging thread. Callbacks should return
     * quickly and must not call any {@code Prism} logging methods ({@link #log(LogLevel, String, String)},
     * {@link #flushLog()}, {@link #setLogCallback(LogCallback)}, {@link #installSystemLogger()},
     * or {@link #uninstallLogging()}).
     * <p>
     * Note that native PRISM evaluates the {@code PRISM_LOG} environment variable lazily on the
     * first {@link Context} initialization; when combining {@code PRISM_LOG} with a Java log
     * callback, install the callback after creating a {@link Context} (or re-install it afterward).
     *
     * @param callback log callback, or {@code null} to restore the previous native handler
     * @return the previously registered Java {@link LogCallback}, or {@code null} if none was set
     */
    public static LogCallback setLogCallback(LogCallback callback) {
        checkNotOnLogDeliveryThread();
        NativeUtils.ensureLoaded();
        synchronized (LOG_LOCK) {
            LogCallback previousJava = logCallback;
            if (callback != null) {
                ensureLogStubLocked();
                logCallback = callback;
                // Always install logStub into native PRISM so we recover cleanly if native code
                // (such as PRISM_LOG initialization during the first prism_init) replaced the handler.
                try (Arena arena = Arena.ofConfined()) {
                    MemorySegment next = arena.allocate(PrismNative.PRISM_LOG_HANDLER_LAYOUT);
                    next.set(PrismNative.C_POINTER, PrismNative.LOG_HANDLER_FN_OFFSET, logStub);
                    next.set(PrismNative.C_POINTER, PrismNative.LOG_HANDLER_USERDATA_OFFSET, MemorySegment.NULL);
                    MemorySegment prevNative = PrismNative.prismSetLogHandler(arena, next);
                    MemorySegment prevFn = prevNative.get(PrismNative.C_POINTER, PrismNative.LOG_HANDLER_FN_OFFSET);
                    MemorySegment prevUserdata = prevNative.get(PrismNative.C_POINTER, PrismNative.LOG_HANDLER_USERDATA_OFFSET);
                    if (!javaHandlerInstalled || prevFn.address() != logStub.address()) {
                        savedNativeLogFn = prevFn;
                        savedNativeLogUserdata = prevUserdata;
                    }
                }
                javaHandlerInstalled = true;
            } else {
                uninstallJavaHandlerLocked();
            }
            return previousJava;
        }
    }

    /**
     * Forwards PRISM log messages to Java's standard {@link System.Logger} using the default
     * logger prefix {@code "org.mcaccess.prism"}.
     * <p>
     * Messages from source {@code s} are logged to {@code "org.mcaccess.prism." + s}.
     * Remember to also lower the threshold via {@link #setLogLevel(LogLevel)} to receive messages.
     *
     * @return the previously registered Java {@link LogCallback}, or {@code null} if none was set
     */
    public static LogCallback installSystemLogger() {
        return installSystemLogger("org.mcaccess.prism");
    }

    /**
     * Forwards PRISM log messages to Java's standard {@link System.Logger} using the given
     * logger name prefix.
     *
     * @param loggerPrefix non-empty prefix for receiving logger names
     * @return the previously registered Java {@link LogCallback}, or {@code null} if none was set
     */
    public static LogCallback installSystemLogger(String loggerPrefix) {
        Objects.requireNonNull(loggerPrefix, "loggerPrefix must not be null");
        if (loggerPrefix.isBlank()) {
            throw new IllegalArgumentException("loggerPrefix must not be blank");
        }
        return setLogCallback((level, source, message) -> {
            String loggerName = (source == null || source.isEmpty()) ? loggerPrefix : loggerPrefix + "." + source;
            System.getLogger(loggerName).log(toSystemLogLevel(level), message);
        });
    }

    /**
     * Uninstalls any Java log callback (including {@link #installSystemLogger()}) after flushing
     * queued messages, and restores the previously installed native PRISM log handler.
     */
    public static void uninstallLogging() {
        checkNotOnLogDeliveryThread();
        NativeUtils.ensureLoaded();
        synchronized (LOG_LOCK) {
            uninstallJavaHandlerLocked();
        }
    }

    /**
     * Submits a log message through PRISM's asynchronous logging subsystem.
     *
     * @param level   log severity level (must not be {@link LogLevel#NONE})
     * @param source  component or subsystem name (must be non-empty without NUL characters)
     * @param message log message text (must be non-empty without NUL characters)
     */
    public static void log(LogLevel level, String source, String message) {
        checkNotOnLogDeliveryThread();
        Objects.requireNonNull(level, "level must not be null");
        if (level == LogLevel.NONE) {
            throw new PrismException.InvalidParam("Log level must not be NONE");
        }
        NativeUtils.validateNonEmptyCString(source, "Log source");
        NativeUtils.validateNonEmptyCString(message, "Log message");
        NativeUtils.ensureLoaded();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment sourceSeg = arena.allocateFrom(source);
            MemorySegment messageSeg = arena.allocateFrom(message);
            PrismNative.prismLog(level.getLevel(), sourceSeg, messageSeg);
        }
    }

    /**
     * Flushes all queued PRISM log messages and blocks until they have been delivered to the
     * active log handler. Must not be called from within a {@link LogCallback}.
     */
    public static void flushLog() {
        checkNotOnLogDeliveryThread();
        NativeUtils.ensureLoaded();
        PrismNative.prismLogFlush();
    }

    private static void checkNotOnLogDeliveryThread() {
        if (Thread.currentThread() == logDeliveryThread) {
            throw new IllegalStateException("PRISM logging methods must not be called from within a LogCallback");
        }
    }

    private static void ensureLogStubLocked() {
        if (logStub == null) {
            logStub = PrismNative.allocateLogCallback((userdata, level, sourcePtr, messagePtr) -> {
                logDeliveryThread = Thread.currentThread();
                try {
                    synchronized (DELIVERY_LOCK) {
                        LogCallback cb = logCallback;
                        if (cb != null) {
                            try {
                                cb.onLog(
                                        LogLevel.fromLevel(level),
                                        NativeUtils.readCString(sourcePtr),
                                        NativeUtils.readCString(messagePtr)
                                );
                            } catch (Throwable t) {
                                // Never allow exceptions to escape an FFM upcall stub or call back into prism_log.
                                System.err.println("[prism-java] Uncaught exception in LogCallback: " + t);
                                t.printStackTrace(System.err);
                            }
                        }
                    }
                } finally {
                    logDeliveryThread = null;
                }
            }, Arena.global());
        }
        if (!shutdownHookRegistered) {
            shutdownHookRegistered = true;
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    synchronized (LOG_LOCK) {
                        if (javaHandlerInstalled) {
                            uninstallJavaHandlerLocked();
                        }
                    }
                } catch (Throwable ignored) {
                }
            }, "prism-log-cleanup"));
        }
    }

    private static void uninstallJavaHandlerLocked() {
        if (!javaHandlerInstalled) {
            logCallback = null;
            return;
        }
        // Flush pending deliveries before swapping back to the previous native handler so
        // messages queued under the Java handler are delivered cleanly before teardown.
        PrismNative.prismLogFlush();
        // Clear the Java callback before swapping the native handler so any record already
        // snapshotted by PRISM's logging thread becomes a no-op.
        logCallback = null;
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment restored = arena.allocate(PrismNative.PRISM_LOG_HANDLER_LAYOUT);
            restored.set(PrismNative.C_POINTER, PrismNative.LOG_HANDLER_FN_OFFSET, savedNativeLogFn);
            restored.set(PrismNative.C_POINTER, PrismNative.LOG_HANDLER_USERDATA_OFFSET, savedNativeLogUserdata);
            MemorySegment prevNative = PrismNative.prismSetLogHandler(arena, restored);
            MemorySegment prevFn = prevNative.get(PrismNative.C_POINTER, PrismNative.LOG_HANDLER_FN_OFFSET);
            // If native PRISM (e.g. PRISM_LOG during first prism_init) or external native code
            // already replaced logStub, preserve that handler instead of clobbering it.
            if (prevFn.address() != logStub.address()) {
                MemorySegment prevUserdata = prevNative.get(PrismNative.C_POINTER, PrismNative.LOG_HANDLER_USERDATA_OFFSET);
                restored.set(PrismNative.C_POINTER, PrismNative.LOG_HANDLER_FN_OFFSET, prevFn);
                restored.set(PrismNative.C_POINTER, PrismNative.LOG_HANDLER_USERDATA_OFFSET, prevUserdata);
                PrismNative.prismSetLogHandler(arena, restored);
            }
        }
        // Wait for any in-flight Java callback invocation that started between flush and clear.
        synchronized (DELIVERY_LOCK) {
            // Barrier only.
        }
        savedNativeLogFn = MemorySegment.NULL;
        savedNativeLogUserdata = MemorySegment.NULL;
        javaHandlerInstalled = false;
    }

    private static System.Logger.Level toSystemLogLevel(LogLevel level) {
        return switch (level) {
            case TRACE -> System.Logger.Level.TRACE;
            case DEBUG -> System.Logger.Level.DEBUG;
            case INFO -> System.Logger.Level.INFO;
            case WARN -> System.Logger.Level.WARNING;
            case ERROR -> System.Logger.Level.ERROR;
            case NONE -> System.Logger.Level.OFF;
        };
    }
}
