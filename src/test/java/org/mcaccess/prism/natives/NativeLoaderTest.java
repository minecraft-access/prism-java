package org.mcaccess.prism.natives;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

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
}
