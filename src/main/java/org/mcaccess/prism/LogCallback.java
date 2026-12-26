package org.mcaccess.prism;

/**
 * Callback invoked by PRISM's asynchronous logger when a log message is emitted.
 * <p>
 * Callbacks run on PRISM's dedicated logging thread, should return quickly, and must not
 * invoke any {@link Prism} logging methods ({@link Prism#log}, {@link Prism#flushLog},
 * {@link Prism#setLogCallback}, {@link Prism#installSystemLogger}, or {@link Prism#uninstallLogging}).
 */
@FunctionalInterface
public interface LogCallback {
    /**
     * Called when a log message is emitted by PRISM.
     *
     * @param level   the severity level of the log entry
     * @param source  the subsystem or component that produced the message
     * @param message the log message text
     */
    void onLog(LogLevel level, String source, String message);
}
