package org.mcaccess.prism;

import java.util.Objects;

/**
 * Runtime version information of the loaded native PRISM library.
 * <p>
 * {@link #compareTo(PrismVersion)} orders versions by their {@code (major, minor, patch)}
 * components only and does not inspect prerelease or build metadata in {@code versionString};
 * accordingly, its natural ordering is not consistent with {@link #equals(Object)} when
 * prerelease identifiers differ.
 *
 * @param major         major version component ({@code 0..255})
 * @param minor         minor version component ({@code 0..255})
 * @param patch         patch version component ({@code 0..255})
 * @param versionString full Semantic Versioning 2.0.0 string (including any prerelease or build metadata)
 */
public record PrismVersion(int major, int minor, int patch, String versionString) implements Comparable<PrismVersion> {
    /**
     * Validates version components.
     */
    public PrismVersion {
        if (major < 0 || major > 0xFF || minor < 0 || minor > 0xFF || patch < 0 || patch > 0xFF) {
            throw new IllegalArgumentException("Version components must be between 0 and 255");
        }
        Objects.requireNonNull(versionString, "versionString must not be null");
    }

    static PrismVersion fromNative(int encoded, String versionString) {
        int major = (encoded >>> 16) & 0xFF;
        int minor = (encoded >>> 8) & 0xFF;
        int patch = encoded & 0xFF;
        return new PrismVersion(major, minor, patch, versionString);
    }

    /**
     * Returns the packed 24-bit version integer {@code (major << 16) | (minor << 8) | patch}
     * matching {@code prism_version()}.
     *
     * @return packed version integer
     */
    public int encoded() {
        return (major << 16) | (minor << 8) | patch;
    }

    @Override
    public int compareTo(PrismVersion other) {
        int cmp = Integer.compare(this.major, other.major);
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(this.minor, other.minor);
        if (cmp != 0) {
            return cmp;
        }
        return Integer.compare(this.patch, other.patch);
    }

    @Override
    public String toString() {
        return versionString;
    }
}
