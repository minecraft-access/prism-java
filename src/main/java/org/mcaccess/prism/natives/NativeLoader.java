package org.mcaccess.prism.natives;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Utility class responsible for extracting and loading the PRISM native libraries.
 */
public final class NativeLoader {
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

    private static void loadInternal() {
        String osName = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String osArch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);

        String os;
        if (osName.contains("win")) {
            os = "windows";
        } else if (osName.contains("mac") || osName.contains("darwin")) {
            os = "mac";
        } else if (osName.contains("linux") || osName.contains("unix") || osName.contains("sunos")) {
            os = "linux";
        } else {
            os = osName;
        }

        String arch;
        if (osArch.contains("aarch64") || osArch.contains("arm64")) {
            arch = "aarch64";
        } else if (osArch.contains("amd64") || osArch.contains("x86_64") || osArch.contains("x64")) {
            arch = "amd64";
        } else {
            arch = osArch;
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
        } catch (Throwable t) {
            try {
                System.loadLibrary("prism");
            } catch (Throwable fallbackError) {
                t.addSuppressed(fallbackError);
                UnsatisfiedLinkError error = new UnsatisfiedLinkError(
                        "Failed to load PRISM native library for " + os + "/" + arch + ": " + t.getMessage()
                );
                error.initCause(t);
                throw error;
            }
        }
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
     * Extracts a bundled native library into a deterministic, content-addressed cache directory
     * under {@code java.io.tmpdir}. Reusing the cached file avoids leaking orphaned temp directories
     * on platforms such as Windows where loaded DLLs cannot be deleted on JVM exit.
     */
    private static Path extractResource(String resourcePath, String fileName) throws IOException {
        byte[] bytes;
        try (InputStream in = NativeLoader.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                return null;
            }
            bytes = in.readAllBytes();
        }

        String hash = sha256Hex(bytes).substring(0, 16);
        Path cacheDir = Path.of(System.getProperty("java.io.tmpdir"), "prism-native-cache", hash);
        Files.createDirectories(cacheDir);
        Path target = cacheDir.resolve(fileName);

        if (Files.isRegularFile(target) && Files.size(target) == bytes.length) {
            return target;
        }

        Path staging = Files.createTempFile(cacheDir, ".tmp-", "-" + fileName);
        try {
            Files.write(staging, bytes);
            try {
                Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException moveError) {
            // Another JVM process may already have extracted and locked the exact same content-addressed file.
            if (Files.isRegularFile(target) && Files.size(target) == bytes.length) {
                return target;
            }
            throw moveError;
        } finally {
            Files.deleteIfExists(staging);
        }

        return target;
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
