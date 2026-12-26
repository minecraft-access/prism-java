package org.mcaccess.prism;

import org.mcaccess.prism.natives.NativeLoader;

import java.lang.foreign.MemorySegment;
import java.lang.ref.Cleaner;
import java.nio.file.Path;

/**
 * Internal utilities shared across the PRISM Java wrapper classes.
 */
final class NativeUtils {
    static final Cleaner CLEANER = Cleaner.create();

    private NativeUtils() {
    }

    static void ensureLoaded() {
        NativeLoader.load();
    }

    static void loadFrom(Path libraryPath) {
        NativeLoader.load(libraryPath);
    }

    static boolean isNull(MemorySegment ptr) {
        return ptr == null || ptr.address() == 0L;
    }

    static String readNullableCString(MemorySegment ptr) {
        if (isNull(ptr)) {
            return null;
        }
        if (ptr.byteSize() == 0L) {
            ptr = ptr.reinterpret(Long.MAX_VALUE);
        }
        return ptr.getString(0);
    }

    static String readCString(MemorySegment ptr) {
        String value = readNullableCString(ptr);
        return value != null ? value : "";
    }

    static void validateNonEmptyCString(String text, String label) {
        if (text == null || text.isEmpty()) {
            throw new PrismException.InvalidParam(label + " must not be null or empty");
        }
        if (text.indexOf('\0') >= 0) {
            throw new PrismException.InvalidParam(label + " must not contain embedded null characters");
        }
    }
}
