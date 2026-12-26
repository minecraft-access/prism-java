package org.mcaccess.prism;

import java.util.Objects;

/**
 * Runtime version information of the loaded native PRISM library.
 *
 * @param major         major version component
 * @param minor         minor version component
 * @param patch         patch version component
 * @param versionString full Semantic Versioning 2.0.0 string (including any prerelease or build metadata)
 */
public record PrismVersion(int major, int minor, int patch, String versionString) implements Comparable<PrismVersion> {
    /**
     * Validates version components.
     */
    public PrismVersion {
        if (major < 0 || minor < 0 || patch < 0) {
            throw new IllegalArgumentException("Version components must be non-negative");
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
        return ((major & 0xFF) << 16) | ((minor & 0xFF) << 8) | (patch & 0xFF);
    }

    @Override
    public int compareTo(PrismVersion other) {
        return Integer.compareUnsigned(this.encoded(), other.encoded());
    }

    @Override
    public String toString() {
        return versionString;
    }
}
