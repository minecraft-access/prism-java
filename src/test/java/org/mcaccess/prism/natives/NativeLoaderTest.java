package org.mcaccess.prism.natives;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NativeLoaderTest {

    @Test
    void testDetectOsHandlesDarwinBeforeWindows() {
        assertThat(NativeLoader.detectOs("Darwin")).isEqualTo("mac");
        assertThat(NativeLoader.detectOs("Mac OS X")).isEqualTo("mac");
        assertThat(NativeLoader.detectOs("Windows 11")).isEqualTo("windows");
        assertThat(NativeLoader.detectOs("Windows Server 2022")).isEqualTo("windows");
        assertThat(NativeLoader.detectOs("Linux")).isEqualTo("linux");
        assertThat(NativeLoader.detectOs("SunOS")).isEqualTo("sunos");
        assertThat(NativeLoader.detectOs("FreeBSD")).isEqualTo("freebsd");
        assertThat(NativeLoader.detectOs(null)).isEmpty();
    }

    @Test
    void testDetectArchNormalization() {
        assertThat(NativeLoader.detectArch("amd64")).isEqualTo("amd64");
        assertThat(NativeLoader.detectArch("x86_64")).isEqualTo("amd64");
        assertThat(NativeLoader.detectArch("x64")).isEqualTo("amd64");
        assertThat(NativeLoader.detectArch("aarch64")).isEqualTo("aarch64");
        assertThat(NativeLoader.detectArch("arm64")).isEqualTo("aarch64");
        assertThat(NativeLoader.detectArch("riscv64")).isEqualTo("riscv64");
        assertThat(NativeLoader.detectArch(null)).isEmpty();
    }

    @Test
    void testResolveUserCacheRootIgnoresRelativeXdgAndInvalidPaths() {
        Path absHome = Path.of("tmp-home").toAbsolutePath();
        Path absXdg = absHome.resolve("custom-xdg");

        assertThat(NativeLoader.resolveUserCacheRoot("linux", null, absXdg.toString(), absHome.toString()))
                .isEqualTo(absXdg.resolve("prism-java").resolve("natives"));

        // Relative XDG_CACHE_HOME must be ignored per XDG spec and fall back to user.home/.cache
        assertThat(NativeLoader.resolveUserCacheRoot("linux", null, "relative/cache", absHome.toString()))
                .isEqualTo(absHome.resolve(".cache").resolve("prism-java").resolve("natives"));

        // Invalid path characters must return null rather than throwing InvalidPathException
        assertThat(NativeLoader.resolveUserCacheRoot("windows", "bad\0path", null, null))
                .isNull();
        assertThat(NativeLoader.resolveUserCacheRoot("linux", null, null, "bad\0home"))
                .isNull();
    }

    @Test
    void testExtractToPrivateCacheVerifiesDigestAndReplacesTamperedFiles(@TempDir Path tempDir) throws IOException {
        byte[] payload = "fake-native-library-bytes".getBytes(StandardCharsets.UTF_8);
        String expectedHash = NativeLoader.sha256Hex(payload);
        assertThat(expectedHash).hasSize(64);

        Path cacheRoot = tempDir.resolve("natives");
        Path extracted = NativeLoader.extractToPrivateCache(cacheRoot, expectedHash, "libprism.test", payload);
        assertThat(extracted).isNotNull();
        assertThat(Files.readAllBytes(extracted)).isEqualTo(payload);
        assertThat(NativeLoader.isVerifiedRegularFile(extracted, payload.length, expectedHash)).isTrue();

        // Reusing a valid cached file returns the same verified path
        Path reused = NativeLoader.extractToPrivateCache(cacheRoot, expectedHash, "libprism.test", payload);
        assertThat(reused).isEqualTo(extracted);

        // Same-length tampered payload must fail SHA-256 verification and be replaced
        byte[] tampered = "FAKE-native-library-bytes".getBytes(StandardCharsets.UTF_8);
        assertThat(tampered).hasSameSizeAs(payload);
        Files.write(extracted, tampered);
        assertThat(NativeLoader.isVerifiedRegularFile(extracted, payload.length, expectedHash)).isFalse();

        Path repaired = NativeLoader.extractToPrivateCache(cacheRoot, expectedHash, "libprism.test", payload);
        assertThat(repaired).isEqualTo(extracted);
        assertThat(Files.readAllBytes(repaired)).isEqualTo(payload);

        // Non-directory at cacheRoot must fail loudly so caller falls back to private temp dir
        Path fileInsteadOfDir = tempDir.resolve("not-a-dir");
        Files.writeString(fileInsteadOfDir, "blocker");
        assertThatThrownBy(() -> NativeLoader.extractToPrivateCache(fileInsteadOfDir, expectedHash, "libprism.test", payload))
                .isInstanceOf(IOException.class);
    }

    @Test
    void testIsVerifiedRegularFileRejectsSymlink(@TempDir Path tempDir) throws IOException {
        byte[] payload = "symlink-test-payload".getBytes(StandardCharsets.UTF_8);
        String expectedHash = NativeLoader.sha256Hex(payload);

        Path realFile = tempDir.resolve("real.bin");
        Files.write(realFile, payload);
        Path link = tempDir.resolve("link.bin");
        try {
            Files.createSymbolicLink(link, realFile);
        } catch (UnsupportedOperationException | IOException | SecurityException e) {
            Assumptions.abort("Symbolic links unavailable in this test environment: " + e.getMessage());
        }

        assertThat(NativeLoader.isVerifiedRegularFile(realFile, payload.length, expectedHash)).isTrue();
        assertThat(NativeLoader.isVerifiedRegularFile(link, payload.length, expectedHash)).isFalse();
    }

    @Test
    void testExtractToPrivateTempDirWritesExpectedBytes() throws IOException {
        byte[] payload = "temp-dir-fallback-bytes".getBytes(StandardCharsets.UTF_8);
        Path extracted = NativeLoader.extractToPrivateTempDir("libprism.test", payload);
        try {
            assertThat(extracted).isRegularFile();
            assertThat(Files.readAllBytes(extracted)).isEqualTo(payload);
        } finally {
            Files.deleteIfExists(extracted);
            Files.deleteIfExists(extracted.getParent());
        }
    }
}
