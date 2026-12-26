package org.mcaccess.prism.natives;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Utility class responsible for locating, safely extracting, and loading the PRISM native library.
 * <p>
 * Resolution order:
 * <ol>
 *     <li>Explicit {@link #load(Path)} path, if invoked before automatic loading.</li>
 *     <li>System property {@code prism.library.path} (either a direct library file path or a directory
 *         containing the platform's PRISM library).</li>
 *     <li>Bundled native library extracted into a user-private, SHA-256-verified cache directory
 *         (unless {@code -Dprism.library.extract=false}).</li>
 *     <li>System library search path via {@link System#loadLibrary(String) System.loadLibrary("prism")}.</li>
 * </ol>
 */
public final class NativeLoader {
    /** System property pointing to an explicit PRISM native library file or directory. */
    public static final String LIBRARY_PATH_PROPERTY = "prism.library.path";
    /** System property controlling whether bundled native extraction is enabled (defaults to {@code true}). */
    public static final String EXTRACT_PROPERTY = "prism.library.extract";

    private static final boolean POSIX = FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
    private static final Set<PosixFilePermission> OWNER_ONLY_DIR = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> OWNER_ONLY_LIB = PosixFilePermissions.fromString("rwx------");

    private static volatile boolean loaded = false;
    private static final Object LOCK = new Object();

    private NativeLoader() {
    }

    /**
     * Loads the PRISM native library if it has not already been loaded.
     */
    public static void load() {
        if (loaded) {
            return;
        }
        synchronized (LOCK) {
            if (loaded) {
                return;
            }
            loadInternal();
            loaded = true;
        }
    }

    /**
     * Loads the PRISM native library from an explicit file or directory path.
     * If the library has already been loaded, this method is a no-op.
     *
     * @param libraryPath path to the native library file, or a directory containing it
     */
    public static void load(Path libraryPath) {
        Objects.requireNonNull(libraryPath, "libraryPath must not be null");
        if (loaded) {
            return;
        }
        synchronized (LOCK) {
            if (loaded) {
                return;
            }
            Path resolved = resolveExplicitPath(libraryPath, detectOs());
            System.load(resolved.toAbsolutePath().toString());
            loaded = true;
        }
    }

    private static void loadInternal() {
        String os = detectOs();
        String arch = detectArch();

        String overrideProp = System.getProperty(LIBRARY_PATH_PROPERTY);
        if (overrideProp != null && !overrideProp.isBlank()) {
            Path resolved = resolveExplicitPath(Path.of(overrideProp.trim()), os);
            System.load(resolved.toAbsolutePath().toString());
            return;
        }

        boolean allowExtract = !"false".equalsIgnoreCase(System.getProperty(EXTRACT_PROPERTY, "true"));
        if (!allowExtract) {
            System.loadLibrary("prism");
            return;
        }

        try {
            if ("windows".equals(os)) {
                loadBundled("/natives/windows/" + arch + "/prism.dll", "prism.dll");
            } else if ("linux".equals(os)) {
                loadBundled("/natives/linux/" + arch + "/libprism.so", "libprism.so");
            } else if ("mac".equals(os)) {
                loadBundled("/natives/mac/libprism.dylib", "libprism.dylib");
            } else {
                System.loadLibrary("prism");
            }
        } catch (UnsatisfiedLinkError | IOException | RuntimeException primaryError) {
            try {
                System.loadLibrary("prism");
            } catch (UnsatisfiedLinkError | RuntimeException fallbackError) {
                primaryError.addSuppressed(fallbackError);
                UnsatisfiedLinkError error = new UnsatisfiedLinkError(
                        "Failed to load PRISM native library for " + os + "/" + arch + ": " + primaryError.getMessage()
                );
                error.initCause(primaryError);
                throw error;
            }
        }
    }

    private static String detectOs() {
        String osName = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (osName.contains("win")) {
            return "windows";
        }
        if (osName.contains("mac") || osName.contains("darwin")) {
            return "mac";
        }
        if (osName.contains("linux")) {
            return "linux";
        }
        return osName;
    }

    private static String detectArch() {
        String osArch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        if (osArch.contains("aarch64") || osArch.contains("arm64")) {
            return "aarch64";
        }
        if (osArch.contains("amd64") || osArch.contains("x86_64") || osArch.contains("x64")) {
            return "amd64";
        }
        return osArch;
    }

    private static String libraryFileName(String os) {
        return switch (os) {
            case "windows" -> "prism.dll";
            case "mac" -> "libprism.dylib";
            default -> "libprism.so";
        };
    }

    private static Path resolveExplicitPath(Path path, String os) {
        if (Files.isDirectory(path)) {
            return path.resolve(libraryFileName(os));
        }
        return path;
    }

    private static void loadBundled(String resourcePath, String fileName) throws IOException {
        Path prismPath = extractResource(resourcePath, fileName);
        if (prismPath != null) {
            System.load(prismPath.toAbsolutePath().toString());
        } else {
            System.loadLibrary("prism");
        }
    }

    /**
     * Extracts a bundled native library into a user-private, content-addressed cache directory
     * and verifies its full SHA-256 digest before loading. Falls back to a fresh private temp
     * directory if the shared cache location cannot be secured or verified.
     */
    private static Path extractResource(String resourcePath, String fileName) throws IOException {
        byte[] bytes;
        try (InputStream in = NativeLoader.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                return null;
            }
            bytes = in.readAllBytes();
        }

        String expectedHash = sha256Hex(bytes);
        Path cacheRoot = resolveUserCacheRoot();
        if (cacheRoot != null) {
            try {
                Path cached = extractToPrivateCache(cacheRoot, expectedHash, fileName, bytes);
                if (cached != null) {
                    return cached;
                }
            } catch (IOException ignored) {
                // Fall back to a fresh per-process private temp directory below.
            }
        }

        return extractToPrivateTempDir(fileName, bytes);
    }

    private static Path resolveUserCacheRoot() {
        String os = detectOs();
        if ("windows".equals(os)) {
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData != null && !localAppData.isBlank()) {
                return Path.of(localAppData, "prism-java", "natives");
            }
        } else if ("mac".equals(os)) {
            String home = System.getProperty("user.home");
            if (home != null && !home.isBlank()) {
                return Path.of(home, "Library", "Caches", "prism-java", "natives");
            }
        } else {
            String xdgCache = System.getenv("XDG_CACHE_HOME");
            if (xdgCache != null && !xdgCache.isBlank()) {
                return Path.of(xdgCache, "prism-java", "natives");
            }
            String home = System.getProperty("user.home");
            if (home != null && !home.isBlank()) {
                return Path.of(home, ".cache", "prism-java", "natives");
            }
        }
        return null;
    }

    private static Path extractToPrivateCache(Path cacheRoot, String expectedHash, String fileName, byte[] bytes)
            throws IOException {
        Path cacheDir = cacheRoot.resolve(expectedHash);
        ensurePrivateDirectory(cacheRoot);
        ensurePrivateDirectory(cacheDir);

        Path target = cacheDir.resolve(fileName);
        if (isVerifiedRegularFile(target, bytes.length, expectedHash)) {
            return target;
        }

        Path staging = createPrivateTempFile(cacheDir, ".tmp-", "-" + fileName);
        try {
            Files.write(staging, bytes);
            if (POSIX) {
                Files.setPosixFilePermissions(staging, OWNER_ONLY_LIB);
            }
            try {
                Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException moveError) {
            if (isVerifiedRegularFile(target, bytes.length, expectedHash)) {
                return target;
            }
            throw moveError;
        } finally {
            Files.deleteIfExists(staging);
        }

        if (!isVerifiedRegularFile(target, bytes.length, expectedHash)) {
            return null;
        }
        return target;
    }

    private static Path extractToPrivateTempDir(String fileName, byte[] bytes) throws IOException {
        Path dir = POSIX
                ? Files.createTempDirectory("prism-native-", PosixFilePermissions.asFileAttribute(OWNER_ONLY_DIR))
                : Files.createTempDirectory("prism-native-");
        Path target = dir.resolve(fileName);
        Files.write(target, bytes);
        if (POSIX) {
            Files.setPosixFilePermissions(target, OWNER_ONLY_LIB);
        }
        target.toFile().deleteOnExit();
        dir.toFile().deleteOnExit();
        return target;
    }

    private static void ensurePrivateDirectory(Path dir) throws IOException {
        if (Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Expected directory at " + dir);
            }
        } else {
            Files.createDirectories(dir);
        }
        if (POSIX) {
            PosixFileAttributeView view = Files.getFileAttributeView(dir, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
            if (view != null) {
                view.setPermissions(OWNER_ONLY_DIR);
            }
        }
    }

    private static Path createPrivateTempFile(Path dir, String prefix, String suffix) throws IOException {
        if (POSIX) {
            return Files.createTempFile(dir, prefix, suffix, PosixFilePermissions.asFileAttribute(OWNER_ONLY_LIB));
        }
        return Files.createTempFile(dir, prefix, suffix);
    }

    private static boolean isVerifiedRegularFile(Path target, long expectedLength, String expectedHash)
            throws IOException {
        if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        if (Files.size(target) != expectedLength) {
            return false;
        }
        return expectedHash.equals(sha256Hex(Files.readAllBytes(target)));
    }

    private static String sha256Hex(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }
}
