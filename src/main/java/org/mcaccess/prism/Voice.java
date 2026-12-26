package org.mcaccess.prism;

import java.util.Objects;

/**
 * Metadata describing a speech synthesis voice exposed by a {@link Backend}.
 *
 * @param index    0-based voice index (valid until {@link Backend#refreshVoices()} is called)
 * @param name     human-readable voice name
 * @param language language tag (typically a BCP 47 tag such as {@code "en-US"})
 */
public record Voice(int index, String name, String language) {
    /**
     * Validates voice components.
     */
    public Voice {
        if (index < 0) {
            throw new IllegalArgumentException("index must be non-negative: " + index);
        }
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(language, "language must not be null");
    }
}
