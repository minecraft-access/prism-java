package org.mcaccess.prism;

import org.mcaccess.prism.natives.prism_h;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Severity levels for PRISM internal and diagnostic logging.
 */
public enum LogLevel {
    /** Verbose trace-level diagnostics. */
    TRACE(prism_h.PRISM_LOG_LEVEL_TRACE()),
    /** Debug-level diagnostics. */
    DEBUG(prism_h.PRISM_LOG_LEVEL_DEBUG()),
    /** Informational messages. */
    INFO(prism_h.PRISM_LOG_LEVEL_INFO()),
    /** Warning messages. */
    WARN(prism_h.PRISM_LOG_LEVEL_WARN()),
    /** Error messages. */
    ERROR(prism_h.PRISM_LOG_LEVEL_ERROR()),
    /** Disables all log output. */
    NONE(prism_h.PRISM_LOG_LEVEL_NONE());

    private static final Map<Integer, LogLevel> BY_LEVEL = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(LogLevel::getLevel, Function.identity()));

    private final int level;

    LogLevel(int level) {
        this.level = level;
    }

    /**
     * Gets the numeric C enum value for this log level.
     *
     * @return numeric log level
     */
    public int getLevel() {
        return level;
    }

    /**
     * Converts a numeric C enum value to a {@link LogLevel}.
     *
     * @param level numeric log level
     * @return matching {@link LogLevel}, or {@link #NONE} if out of range
     */
    public static LogLevel fromLevel(int level) {
        return BY_LEVEL.getOrDefault(level, NONE);
    }
}
