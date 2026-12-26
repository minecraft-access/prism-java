package org.mcaccess.prism;

import java.util.Objects;

/**
 * Metadata describing a backend registered in a PRISM {@link Context}.
 *
 * @param id       backend identifier
 * @param name     human-readable backend name
 * @param priority selection priority (higher values are preferred)
 */
public record BackendInfo(BackendId id, String name, int priority) {
    /**
     * Validates non-null components.
     */
    public BackendInfo {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(name, "name must not be null");
    }
}
