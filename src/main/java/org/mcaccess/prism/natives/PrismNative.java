package org.mcaccess.prism.natives;

import java.lang.foreign.AddressLayout;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.GroupLayout;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SegmentAllocator;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Portable JDK Foreign Function &amp; Memory (FFM) bindings for the PRISM C API.
 * <p>
 * All platform-dependent C types (such as {@code size_t} and pointer widths) and struct
 * layouts are computed dynamically at runtime from {@link Linker#canonicalLayouts()},
 * ensuring identical bytecode across Windows, Linux, and macOS on both 64-bit and 32-bit JVMs.
 */
public final class PrismNative {
    private static final Linker LINKER = Linker.nativeLinker();
    private static final Map<String, MemoryLayout> CANONICAL = LINKER.canonicalLayouts();

    public static final ValueLayout.OfByte C_BYTE = ValueLayout.JAVA_BYTE;
    public static final ValueLayout.OfBoolean C_BOOL = (ValueLayout.OfBoolean) CANONICAL.get("bool");
    public static final ValueLayout.OfInt C_INT = (ValueLayout.OfInt) CANONICAL.get("int");
    public static final ValueLayout.OfLong C_UINT64 = ValueLayout.JAVA_LONG;
    public static final ValueLayout.OfFloat C_FLOAT = (ValueLayout.OfFloat) CANONICAL.get("float");
    public static final AddressLayout C_POINTER = (AddressLayout) CANONICAL.get("void*");
    public static final ValueLayout C_SIZE_T = (ValueLayout) CANONICAL.get("size_t");
    public static final boolean SIZE_T_IS_64_BIT = C_SIZE_T.byteSize() == Long.BYTES;

    // PrismConfig struct layout
    public static final GroupLayout PRISM_CONFIG_LAYOUT = cStructLayout(
            "PrismConfig",
            C_BYTE.withName("version"),
            C_POINTER.withName("registry"),
            C_POINTER.withName("availability_callback"),
            C_POINTER.withName("availability_userdata"),
            C_INT.withName("availability_poll_interval_ms"),
            C_INT.withName("availability_debounce_samples"),
            C_INT.withName("availability_backoff_max_ms"),
            C_BOOL.withName("availability_auto_power_manage"),
            C_POINTER.withName("availability_baseline_callback")
    );
    public static final long CFG_VERSION_OFFSET = offsetOf(PRISM_CONFIG_LAYOUT, "version");
    public static final long CFG_REGISTRY_OFFSET = offsetOf(PRISM_CONFIG_LAYOUT, "registry");
    public static final long CFG_AVAILABILITY_CB_OFFSET = offsetOf(PRISM_CONFIG_LAYOUT, "availability_callback");
    public static final long CFG_AVAILABILITY_USERDATA_OFFSET = offsetOf(PRISM_CONFIG_LAYOUT, "availability_userdata");
    public static final long CFG_POLL_INTERVAL_MS_OFFSET = offsetOf(PRISM_CONFIG_LAYOUT, "availability_poll_interval_ms");
    public static final long CFG_DEBOUNCE_SAMPLES_OFFSET = offsetOf(PRISM_CONFIG_LAYOUT, "availability_debounce_samples");
    public static final long CFG_BACKOFF_MAX_MS_OFFSET = offsetOf(PRISM_CONFIG_LAYOUT, "availability_backoff_max_ms");
    public static final long CFG_AUTO_POWER_MANAGE_OFFSET = offsetOf(PRISM_CONFIG_LAYOUT, "availability_auto_power_manage");
    public static final long CFG_BASELINE_CB_OFFSET = offsetOf(PRISM_CONFIG_LAYOUT, "availability_baseline_callback");

    // PrismLogHandler struct layout
    public static final GroupLayout PRISM_LOG_HANDLER_LAYOUT = cStructLayout(
            "PrismLogHandler",
            C_POINTER.withName("fn"),
            C_POINTER.withName("userdata")
    );
    public static final long LOG_HANDLER_FN_OFFSET = offsetOf(PRISM_LOG_HANDLER_LAYOUT, "fn");
    public static final long LOG_HANDLER_USERDATA_OFFSET = offsetOf(PRISM_LOG_HANDLER_LAYOUT, "userdata");

    // PrismBackendVTable struct layout
    public static final GroupLayout PRISM_BACKEND_VTABLE_LAYOUT = cStructLayout(
            "PrismBackendVTable",
            C_SIZE_T.withName("size"),
            C_POINTER.withName("create"),
            C_POINTER.withName("destroy"),
            C_POINTER.withName("is_supported"),
            C_POINTER.withName("initialize"),
            C_POINTER.withName("speak"),
            C_POINTER.withName("speak_to_memory"),
            C_POINTER.withName("braille"),
            C_POINTER.withName("output"),
            C_POINTER.withName("stop"),
            C_POINTER.withName("pause"),
            C_POINTER.withName("resume"),
            C_POINTER.withName("is_speaking"),
            C_POINTER.withName("set_volume"),
            C_POINTER.withName("get_volume"),
            C_POINTER.withName("set_rate"),
            C_POINTER.withName("get_rate"),
            C_POINTER.withName("set_pitch"),
            C_POINTER.withName("get_pitch"),
            C_POINTER.withName("refresh_voices"),
            C_POINTER.withName("count_voices"),
            C_POINTER.withName("get_voice_name"),
            C_POINTER.withName("get_voice_language"),
            C_POINTER.withName("set_voice"),
            C_POINTER.withName("get_voice"),
            C_POINTER.withName("get_channels"),
            C_POINTER.withName("get_sample_rate"),
            C_POINTER.withName("get_bit_depth")
    );
    public static final long VT_SIZE_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "size");
    public static final long VT_CREATE_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "create");
    public static final long VT_DESTROY_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "destroy");
    public static final long VT_IS_SUPPORTED_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "is_supported");
    public static final long VT_INITIALIZE_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "initialize");
    public static final long VT_SPEAK_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "speak");
    public static final long VT_SPEAK_TO_MEMORY_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "speak_to_memory");
    public static final long VT_BRAILLE_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "braille");
    public static final long VT_OUTPUT_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "output");
    public static final long VT_STOP_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "stop");
    public static final long VT_PAUSE_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "pause");
    public static final long VT_RESUME_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "resume");
    public static final long VT_IS_SPEAKING_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "is_speaking");
    public static final long VT_SET_VOLUME_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "set_volume");
    public static final long VT_GET_VOLUME_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "get_volume");
    public static final long VT_SET_RATE_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "set_rate");
    public static final long VT_GET_RATE_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "get_rate");
    public static final long VT_SET_PITCH_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "set_pitch");
    public static final long VT_GET_PITCH_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "get_pitch");
    public static final long VT_REFRESH_VOICES_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "refresh_voices");
    public static final long VT_COUNT_VOICES_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "count_voices");
    public static final long VT_GET_VOICE_NAME_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "get_voice_name");
    public static final long VT_GET_VOICE_LANGUAGE_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "get_voice_language");
    public static final long VT_SET_VOICE_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "set_voice");
    public static final long VT_GET_VOICE_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "get_voice");
    public static final long VT_GET_CHANNELS_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "get_channels");
    public static final long VT_GET_SAMPLE_RATE_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "get_sample_rate");
    public static final long VT_GET_BIT_DEPTH_OFFSET = offsetOf(PRISM_BACKEND_VTABLE_LAYOUT, "get_bit_depth");

    // Function descriptors for callbacks and vtable entries
    private static final FunctionDescriptor AUDIO_CALLBACK_DESC = FunctionDescriptor.ofVoid(
            C_POINTER, C_POINTER, C_SIZE_T, C_SIZE_T, C_SIZE_T);
    private static final FunctionDescriptor AVAILABILITY_CALLBACK_DESC = FunctionDescriptor.ofVoid(
            C_POINTER, C_UINT64, C_POINTER, C_BOOL);
    private static final FunctionDescriptor BASELINE_CALLBACK_DESC = FunctionDescriptor.ofVoid(C_POINTER);
    private static final FunctionDescriptor LOG_CALLBACK_DESC = FunctionDescriptor.ofVoid(
            C_POINTER, C_INT, C_POINTER, C_POINTER);
    private static final FunctionDescriptor USERDATA_FREE_DESC = FunctionDescriptor.ofVoid(C_POINTER);

    private static final FunctionDescriptor VT_CREATE_DESC = FunctionDescriptor.of(C_POINTER, C_POINTER);
    private static final FunctionDescriptor VT_DESTROY_DESC = FunctionDescriptor.ofVoid(C_POINTER);
    private static final FunctionDescriptor VT_IS_SUPPORTED_DESC = FunctionDescriptor.of(C_BOOL, C_POINTER);
    private static final FunctionDescriptor VT_NO_ARGS_DESC = FunctionDescriptor.of(C_INT, C_POINTER);
    private static final FunctionDescriptor VT_TEXT_BOOL_DESC = FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER, C_BOOL);
    private static final FunctionDescriptor VT_SPEAK_TO_MEMORY_DESC = FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER, C_POINTER, C_POINTER);
    private static final FunctionDescriptor VT_PTR_ARG_DESC = FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER);
    private static final FunctionDescriptor VT_FLOAT_ARG_DESC = FunctionDescriptor.of(C_INT, C_POINTER, C_FLOAT);
    private static final FunctionDescriptor VT_SIZE_T_ARG_DESC = FunctionDescriptor.of(C_INT, C_POINTER, C_SIZE_T);
    private static final FunctionDescriptor VT_SIZE_T_PTR_ARG_DESC = FunctionDescriptor.of(C_INT, C_POINTER, C_SIZE_T, C_POINTER);

    private static final MethodHandle AUDIO_CALLBACK_DOWNCALL = LINKER.downcallHandle(AUDIO_CALLBACK_DESC);

    private static final MethodHandles.Lookup LOOKUP = MethodHandles.lookup();
    private static final SymbolLookup SYMBOL_LOOKUP = SymbolLookup.loaderLookup().or(LINKER.defaultLookup());

    private PrismNative() {
    }

    private static GroupLayout cStructLayout(String name, MemoryLayout... fields) {
        List<MemoryLayout> elements = new ArrayList<>(fields.length * 2);
        long offset = 0L;
        long maxAlign = 1L;
        for (MemoryLayout field : fields) {
            long align = field.byteAlignment();
            if (align > maxAlign) {
                maxAlign = align;
            }
            long rem = offset % align;
            if (rem != 0L) {
                long pad = align - rem;
                elements.add(MemoryLayout.paddingLayout(pad));
                offset += pad;
            }
            elements.add(field);
            offset += field.byteSize();
        }
        long tailRem = offset % maxAlign;
        if (tailRem != 0L) {
            elements.add(MemoryLayout.paddingLayout(maxAlign - tailRem));
        }
        return MemoryLayout.structLayout(elements.toArray(MemoryLayout[]::new)).withName(name);
    }

    private static long offsetOf(GroupLayout layout, String fieldName) {
        return layout.byteOffset(MemoryLayout.PathElement.groupElement(fieldName));
    }

    public static long readSizeT(MemorySegment seg, long offset) {
        if (SIZE_T_IS_64_BIT) {
            return seg.get(ValueLayout.JAVA_LONG, offset);
        }
        return Integer.toUnsignedLong(seg.get(ValueLayout.JAVA_INT, offset));
    }

    public static void writeSizeT(MemorySegment seg, long offset, long value) {
        if (SIZE_T_IS_64_BIT) {
            seg.set(ValueLayout.JAVA_LONG, offset, value);
        } else {
            seg.set(ValueLayout.JAVA_INT, offset, (int) value);
        }
    }

    private static MethodHandle downcall(String name, FunctionDescriptor descriptor) {
        NativeLoader.load();
        MemorySegment addr = SYMBOL_LOOKUP.find(name)
                .orElseThrow(() -> new UnsatisfiedLinkError("Unresolved PRISM native symbol: " + name));
        return LINKER.downcallHandle(addr, descriptor);
    }

    // Adapt a MethodHandle whose Java signature uses `long` for `size_t` parameters/returns
    // so it seamlessly matches 32-bit `int` `size_t` on 32-bit platforms.
    private static MethodHandle downcallSizeT(String name, FunctionDescriptor descriptor) {
        MethodHandle mh = downcall(name, descriptor);
        if (SIZE_T_IS_64_BIT) {
            return mh;
        }
        return adaptSizeTDowncall(mh, descriptor);
    }

    private static MethodHandle adaptSizeTDowncall(MethodHandle mh, FunctionDescriptor descriptor) {
        MethodType targetType = mh.type();
        List<MemoryLayout> argLayouts = descriptor.argumentLayouts();
        for (int i = 0; i < argLayouts.size(); i++) {
            if (argLayouts.get(i).equals(C_SIZE_T)) {
                mh = MethodHandles.filterArguments(mh, i, LONG_TO_INT);
            }
        }
        if (descriptor.returnLayout().isPresent() && descriptor.returnLayout().get().equals(C_SIZE_T)) {
            mh = MethodHandles.filterReturnValue(mh, UNSIGNED_INT_TO_LONG);
        }
        return mh;
    }

    private static MethodHandle adaptSizeTUpcall(MethodHandle javaTarget, FunctionDescriptor descriptor) {
        if (SIZE_T_IS_64_BIT) {
            return javaTarget;
        }
        List<MemoryLayout> argLayouts = descriptor.argumentLayouts();
        for (int i = 0; i < argLayouts.size(); i++) {
            if (argLayouts.get(i).equals(C_SIZE_T)) {
                javaTarget = MethodHandles.filterArguments(javaTarget, i, UNSIGNED_INT_TO_LONG);
            }
        }
        return javaTarget;
    }

    private static int longToInt(long v) {
        return (int) v;
    }

    private static long unsignedIntToLong(int v) {
        return Integer.toUnsignedLong(v);
    }

    private static final MethodHandle LONG_TO_INT;
    private static final MethodHandle UNSIGNED_INT_TO_LONG;

    static {
        try {
            LONG_TO_INT = LOOKUP.findStatic(PrismNative.class, "longToInt", MethodType.methodType(int.class, long.class));
            UNSIGNED_INT_TO_LONG = LOOKUP.findStatic(PrismNative.class, "unsignedIntToLong", MethodType.methodType(long.class, int.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    // ==================== Lazy Downcall Holders ====================

    private static final class Handles {
        static final MethodHandle PRISM_CONFIG_INIT = downcall("prism_config_init",
                FunctionDescriptor.of(PRISM_CONFIG_LAYOUT));
        static final MethodHandle PRISM_INIT = downcall("prism_init",
                FunctionDescriptor.of(C_POINTER, C_POINTER));
        static final MethodHandle PRISM_SHUTDOWN = downcall("prism_shutdown",
                FunctionDescriptor.ofVoid(C_POINTER));
        static final MethodHandle PRISM_AVAILABILITY_POLL_PAUSE = downcall("prism_availability_poll_pause",
                FunctionDescriptor.ofVoid(C_POINTER));
        static final MethodHandle PRISM_AVAILABILITY_POLL_RESUME = downcall("prism_availability_poll_resume",
                FunctionDescriptor.ofVoid(C_POINTER));
        static final MethodHandle PRISM_AVAILABILITY_AUTO_POWER_SUPPORTED = downcall("prism_availability_auto_power_supported",
                FunctionDescriptor.of(C_BOOL));

        static final MethodHandle PRISM_REGISTRY_COUNT = downcallSizeT("prism_registry_count",
                FunctionDescriptor.of(C_SIZE_T, C_POINTER));
        static final MethodHandle PRISM_REGISTRY_ID_AT = downcallSizeT("prism_registry_id_at",
                FunctionDescriptor.of(C_UINT64, C_POINTER, C_SIZE_T));
        static final MethodHandle PRISM_REGISTRY_ID = downcall("prism_registry_id",
                FunctionDescriptor.of(C_UINT64, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_REGISTRY_NAME = downcall("prism_registry_name",
                FunctionDescriptor.of(C_POINTER, C_POINTER, C_UINT64));
        static final MethodHandle PRISM_REGISTRY_PRIORITY = downcall("prism_registry_priority",
                FunctionDescriptor.of(C_INT, C_POINTER, C_UINT64));
        static final MethodHandle PRISM_REGISTRY_EXISTS = downcall("prism_registry_exists",
                FunctionDescriptor.of(C_BOOL, C_POINTER, C_UINT64));
        static final MethodHandle PRISM_REGISTRY_GET = downcall("prism_registry_get",
                FunctionDescriptor.of(C_POINTER, C_POINTER, C_UINT64));
        static final MethodHandle PRISM_REGISTRY_CREATE = downcall("prism_registry_create",
                FunctionDescriptor.of(C_POINTER, C_POINTER, C_UINT64));
        static final MethodHandle PRISM_REGISTRY_CREATE_BEST = downcall("prism_registry_create_best",
                FunctionDescriptor.of(C_POINTER, C_POINTER));
        static final MethodHandle PRISM_REGISTRY_ACQUIRE = downcall("prism_registry_acquire",
                FunctionDescriptor.of(C_POINTER, C_POINTER, C_UINT64));
        static final MethodHandle PRISM_REGISTRY_ACQUIRE_BEST = downcall("prism_registry_acquire_best",
                FunctionDescriptor.of(C_POINTER, C_POINTER));

        static final MethodHandle PRISM_BACKEND_FREE = downcall("prism_backend_free",
                FunctionDescriptor.ofVoid(C_POINTER));
        static final MethodHandle PRISM_BACKEND_NAME = downcall("prism_backend_name",
                FunctionDescriptor.of(C_POINTER, C_POINTER));
        static final MethodHandle PRISM_BACKEND_GET_FEATURES = downcall("prism_backend_get_features",
                FunctionDescriptor.of(C_UINT64, C_POINTER));
        static final MethodHandle PRISM_BACKEND_INITIALIZE = downcall("prism_backend_initialize",
                FunctionDescriptor.of(C_INT, C_POINTER));
        static final MethodHandle PRISM_BACKEND_SPEAK = downcall("prism_backend_speak",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER, C_BOOL));
        static final MethodHandle PRISM_BACKEND_SPEAK_TO_MEMORY = downcall("prism_backend_speak_to_memory",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_BACKEND_BRAILLE = downcall("prism_backend_braille",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_BACKEND_OUTPUT = downcall("prism_backend_output",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER, C_BOOL));
        static final MethodHandle PRISM_BACKEND_STOP = downcall("prism_backend_stop",
                FunctionDescriptor.of(C_INT, C_POINTER));
        static final MethodHandle PRISM_BACKEND_PAUSE = downcall("prism_backend_pause",
                FunctionDescriptor.of(C_INT, C_POINTER));
        static final MethodHandle PRISM_BACKEND_RESUME = downcall("prism_backend_resume",
                FunctionDescriptor.of(C_INT, C_POINTER));
        static final MethodHandle PRISM_BACKEND_IS_SPEAKING = downcall("prism_backend_is_speaking",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_BACKEND_SET_VOLUME = downcall("prism_backend_set_volume",
                FunctionDescriptor.of(C_INT, C_POINTER, C_FLOAT));
        static final MethodHandle PRISM_BACKEND_GET_VOLUME = downcall("prism_backend_get_volume",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_BACKEND_SET_RATE = downcall("prism_backend_set_rate",
                FunctionDescriptor.of(C_INT, C_POINTER, C_FLOAT));
        static final MethodHandle PRISM_BACKEND_GET_RATE = downcall("prism_backend_get_rate",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_BACKEND_SET_PITCH = downcall("prism_backend_set_pitch",
                FunctionDescriptor.of(C_INT, C_POINTER, C_FLOAT));
        static final MethodHandle PRISM_BACKEND_GET_PITCH = downcall("prism_backend_get_pitch",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_BACKEND_REFRESH_VOICES = downcall("prism_backend_refresh_voices",
                FunctionDescriptor.of(C_INT, C_POINTER));
        static final MethodHandle PRISM_BACKEND_COUNT_VOICES = downcall("prism_backend_count_voices",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_BACKEND_GET_VOICE_NAME = downcallSizeT("prism_backend_get_voice_name",
                FunctionDescriptor.of(C_INT, C_POINTER, C_SIZE_T, C_POINTER));
        static final MethodHandle PRISM_BACKEND_GET_VOICE_LANGUAGE = downcallSizeT("prism_backend_get_voice_language",
                FunctionDescriptor.of(C_INT, C_POINTER, C_SIZE_T, C_POINTER));
        static final MethodHandle PRISM_BACKEND_SET_VOICE = downcallSizeT("prism_backend_set_voice",
                FunctionDescriptor.of(C_INT, C_POINTER, C_SIZE_T));
        static final MethodHandle PRISM_BACKEND_GET_VOICE = downcall("prism_backend_get_voice",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_BACKEND_GET_CHANNELS = downcall("prism_backend_get_channels",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_BACKEND_GET_SAMPLE_RATE = downcall("prism_backend_get_sample_rate",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_BACKEND_GET_BIT_DEPTH = downcall("prism_backend_get_bit_depth",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER));

        static final MethodHandle PRISM_ERROR_STRING = downcall("prism_error_string",
                FunctionDescriptor.of(C_POINTER, C_INT));
        static final MethodHandle PRISM_VERSION = downcall("prism_version",
                FunctionDescriptor.of(C_INT));
        static final MethodHandle PRISM_VERSION_STRING = downcall("prism_version_string",
                FunctionDescriptor.of(C_POINTER));

        static final MethodHandle PRISM_REGISTRY_BUILDER_NEW = downcall("prism_registry_builder_new",
                FunctionDescriptor.of(C_POINTER));
        static final MethodHandle PRISM_REGISTRY_BUILDER_ADD_BACKEND = downcall("prism_registry_builder_add_backend",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER, C_INT, C_UINT64, C_POINTER, C_POINTER, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_REGISTRY_BUILDER_ADD_LIBRARY = downcall("prism_registry_builder_add_library",
                FunctionDescriptor.of(C_INT, C_POINTER, C_POINTER, C_INT, C_POINTER));
        static final MethodHandle PRISM_REGISTRY_FREEZE = downcall("prism_registry_freeze",
                FunctionDescriptor.of(C_POINTER, C_POINTER));
        static final MethodHandle PRISM_REGISTRY_BUILDER_FREE = downcall("prism_registry_builder_free",
                FunctionDescriptor.ofVoid(C_POINTER));
        static final MethodHandle PRISM_REGISTRY_RETAIN = downcall("prism_registry_retain",
                FunctionDescriptor.of(C_POINTER, C_POINTER));
        static final MethodHandle PRISM_REGISTRY_RELEASE = downcall("prism_registry_release",
                FunctionDescriptor.ofVoid(C_POINTER));

        static final MethodHandle PRISM_SET_LOG_HANDLER = downcall("prism_set_log_handler",
                FunctionDescriptor.of(PRISM_LOG_HANDLER_LAYOUT, PRISM_LOG_HANDLER_LAYOUT));
        static final MethodHandle PRISM_SET_LOG_LEVEL = downcall("prism_set_log_level",
                FunctionDescriptor.of(C_INT, C_INT));
        static final MethodHandle PRISM_LOG = downcall("prism_log",
                FunctionDescriptor.ofVoid(C_INT, C_POINTER, C_POINTER));
        static final MethodHandle PRISM_LOG_FLUSH = downcall("prism_log_flush",
                FunctionDescriptor.ofVoid());
        static final MethodHandle PRISM_LOG_SHUTDOWN = downcall("prism_log_shutdown",
                FunctionDescriptor.ofVoid());
    }

    // ==================== Downcall Wrappers ====================

    public static MemorySegment prismConfigInit(SegmentAllocator allocator) {
        try {
            return (MemorySegment) Handles.PRISM_CONFIG_INIT.invokeExact(allocator);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismInit(MemorySegment cfg) {
        try {
            return (MemorySegment) Handles.PRISM_INIT.invokeExact(cfg);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static void prismShutdown(MemorySegment ctx) {
        try {
            Handles.PRISM_SHUTDOWN.invokeExact(ctx);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static void prismAvailabilityPollPause(MemorySegment ctx) {
        try {
            Handles.PRISM_AVAILABILITY_POLL_PAUSE.invokeExact(ctx);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static void prismAvailabilityPollResume(MemorySegment ctx) {
        try {
            Handles.PRISM_AVAILABILITY_POLL_RESUME.invokeExact(ctx);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static boolean prismAvailabilityAutoPowerSupported() {
        try {
            return (boolean) Handles.PRISM_AVAILABILITY_AUTO_POWER_SUPPORTED.invokeExact();
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static long prismRegistryCount(MemorySegment ctx) {
        try {
            return (long) Handles.PRISM_REGISTRY_COUNT.invokeExact(ctx);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static long prismRegistryIdAt(MemorySegment ctx, long index) {
        try {
            return (long) Handles.PRISM_REGISTRY_ID_AT.invokeExact(ctx, index);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static long prismRegistryId(MemorySegment ctx, MemorySegment name) {
        try {
            return (long) Handles.PRISM_REGISTRY_ID.invokeExact(ctx, name);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismRegistryName(MemorySegment ctx, long id) {
        try {
            return (MemorySegment) Handles.PRISM_REGISTRY_NAME.invokeExact(ctx, id);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismRegistryPriority(MemorySegment ctx, long id) {
        try {
            return (int) Handles.PRISM_REGISTRY_PRIORITY.invokeExact(ctx, id);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static boolean prismRegistryExists(MemorySegment ctx, long id) {
        try {
            return (boolean) Handles.PRISM_REGISTRY_EXISTS.invokeExact(ctx, id);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismRegistryGet(MemorySegment ctx, long id) {
        try {
            return (MemorySegment) Handles.PRISM_REGISTRY_GET.invokeExact(ctx, id);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismRegistryCreate(MemorySegment ctx, long id) {
        try {
            return (MemorySegment) Handles.PRISM_REGISTRY_CREATE.invokeExact(ctx, id);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismRegistryCreateBest(MemorySegment ctx) {
        try {
            return (MemorySegment) Handles.PRISM_REGISTRY_CREATE_BEST.invokeExact(ctx);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismRegistryAcquire(MemorySegment ctx, long id) {
        try {
            return (MemorySegment) Handles.PRISM_REGISTRY_ACQUIRE.invokeExact(ctx, id);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismRegistryAcquireBest(MemorySegment ctx) {
        try {
            return (MemorySegment) Handles.PRISM_REGISTRY_ACQUIRE_BEST.invokeExact(ctx);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static void prismBackendFree(MemorySegment backend) {
        try {
            Handles.PRISM_BACKEND_FREE.invokeExact(backend);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismBackendName(MemorySegment backend) {
        try {
            return (MemorySegment) Handles.PRISM_BACKEND_NAME.invokeExact(backend);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static long prismBackendGetFeatures(MemorySegment backend) {
        try {
            return (long) Handles.PRISM_BACKEND_GET_FEATURES.invokeExact(backend);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendInitialize(MemorySegment backend) {
        try {
            return (int) Handles.PRISM_BACKEND_INITIALIZE.invokeExact(backend);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendSpeak(MemorySegment backend, MemorySegment text, boolean interrupt) {
        try {
            return (int) Handles.PRISM_BACKEND_SPEAK.invokeExact(backend, text, interrupt);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendSpeakToMemory(MemorySegment backend, MemorySegment text, MemorySegment callback, MemorySegment userdata) {
        try {
            return (int) Handles.PRISM_BACKEND_SPEAK_TO_MEMORY.invokeExact(backend, text, callback, userdata);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendBraille(MemorySegment backend, MemorySegment text) {
        try {
            return (int) Handles.PRISM_BACKEND_BRAILLE.invokeExact(backend, text);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendOutput(MemorySegment backend, MemorySegment text, boolean interrupt) {
        try {
            return (int) Handles.PRISM_BACKEND_OUTPUT.invokeExact(backend, text, interrupt);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendStop(MemorySegment backend) {
        try {
            return (int) Handles.PRISM_BACKEND_STOP.invokeExact(backend);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendPause(MemorySegment backend) {
        try {
            return (int) Handles.PRISM_BACKEND_PAUSE.invokeExact(backend);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendResume(MemorySegment backend) {
        try {
            return (int) Handles.PRISM_BACKEND_RESUME.invokeExact(backend);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendIsSpeaking(MemorySegment backend, MemorySegment outSpeaking) {
        try {
            return (int) Handles.PRISM_BACKEND_IS_SPEAKING.invokeExact(backend, outSpeaking);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendSetVolume(MemorySegment backend, float volume) {
        try {
            return (int) Handles.PRISM_BACKEND_SET_VOLUME.invokeExact(backend, volume);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendGetVolume(MemorySegment backend, MemorySegment outVolume) {
        try {
            return (int) Handles.PRISM_BACKEND_GET_VOLUME.invokeExact(backend, outVolume);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendSetRate(MemorySegment backend, float rate) {
        try {
            return (int) Handles.PRISM_BACKEND_SET_RATE.invokeExact(backend, rate);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendGetRate(MemorySegment backend, MemorySegment outRate) {
        try {
            return (int) Handles.PRISM_BACKEND_GET_RATE.invokeExact(backend, outRate);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendSetPitch(MemorySegment backend, float pitch) {
        try {
            return (int) Handles.PRISM_BACKEND_SET_PITCH.invokeExact(backend, pitch);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendGetPitch(MemorySegment backend, MemorySegment outPitch) {
        try {
            return (int) Handles.PRISM_BACKEND_GET_PITCH.invokeExact(backend, outPitch);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendRefreshVoices(MemorySegment backend) {
        try {
            return (int) Handles.PRISM_BACKEND_REFRESH_VOICES.invokeExact(backend);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendCountVoices(MemorySegment backend, MemorySegment outCount) {
        try {
            return (int) Handles.PRISM_BACKEND_COUNT_VOICES.invokeExact(backend, outCount);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendGetVoiceName(MemorySegment backend, long voiceId, MemorySegment outName) {
        try {
            return (int) Handles.PRISM_BACKEND_GET_VOICE_NAME.invokeExact(backend, voiceId, outName);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendGetVoiceLanguage(MemorySegment backend, long voiceId, MemorySegment outLang) {
        try {
            return (int) Handles.PRISM_BACKEND_GET_VOICE_LANGUAGE.invokeExact(backend, voiceId, outLang);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendSetVoice(MemorySegment backend, long voiceId) {
        try {
            return (int) Handles.PRISM_BACKEND_SET_VOICE.invokeExact(backend, voiceId);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendGetVoice(MemorySegment backend, MemorySegment outVoiceId) {
        try {
            return (int) Handles.PRISM_BACKEND_GET_VOICE.invokeExact(backend, outVoiceId);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendGetChannels(MemorySegment backend, MemorySegment outChannels) {
        try {
            return (int) Handles.PRISM_BACKEND_GET_CHANNELS.invokeExact(backend, outChannels);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendGetSampleRate(MemorySegment backend, MemorySegment outSampleRate) {
        try {
            return (int) Handles.PRISM_BACKEND_GET_SAMPLE_RATE.invokeExact(backend, outSampleRate);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismBackendGetBitDepth(MemorySegment backend, MemorySegment outBitDepth) {
        try {
            return (int) Handles.PRISM_BACKEND_GET_BIT_DEPTH.invokeExact(backend, outBitDepth);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismErrorString(int errorCode) {
        try {
            return (MemorySegment) Handles.PRISM_ERROR_STRING.invokeExact(errorCode);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismVersion() {
        try {
            return (int) Handles.PRISM_VERSION.invokeExact();
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismVersionString() {
        try {
            return (MemorySegment) Handles.PRISM_VERSION_STRING.invokeExact();
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismRegistryBuilderNew() {
        try {
            return (MemorySegment) Handles.PRISM_REGISTRY_BUILDER_NEW.invokeExact();
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismRegistryBuilderAddBackend(
            MemorySegment builder,
            MemorySegment name,
            int priority,
            long features,
            MemorySegment vtable,
            MemorySegment userdata,
            MemorySegment userdataFree,
            MemorySegment outId
    ) {
        try {
            return (int) Handles.PRISM_REGISTRY_BUILDER_ADD_BACKEND.invokeExact(
                    builder, name, priority, features, vtable, userdata, userdataFree, outId);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismRegistryBuilderAddLibrary(
            MemorySegment builder,
            MemorySegment path,
            int priorityOverride,
            MemorySegment outCount
    ) {
        try {
            return (int) Handles.PRISM_REGISTRY_BUILDER_ADD_LIBRARY.invokeExact(builder, path, priorityOverride, outCount);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismRegistryFreeze(MemorySegment builder) {
        try {
            return (MemorySegment) Handles.PRISM_REGISTRY_FREEZE.invokeExact(builder);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static void prismRegistryBuilderFree(MemorySegment builder) {
        try {
            Handles.PRISM_REGISTRY_BUILDER_FREE.invokeExact(builder);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismRegistryRetain(MemorySegment registry) {
        try {
            return (MemorySegment) Handles.PRISM_REGISTRY_RETAIN.invokeExact(registry);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static void prismRegistryRelease(MemorySegment registry) {
        try {
            Handles.PRISM_REGISTRY_RELEASE.invokeExact(registry);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static MemorySegment prismSetLogHandler(SegmentAllocator allocator, MemorySegment handler) {
        try {
            return (MemorySegment) Handles.PRISM_SET_LOG_HANDLER.invokeExact(allocator, handler);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static int prismSetLogLevel(int level) {
        try {
            return (int) Handles.PRISM_SET_LOG_LEVEL.invokeExact(level);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static void prismLog(int level, MemorySegment source, MemorySegment message) {
        try {
            Handles.PRISM_LOG.invokeExact(level, source, message);
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static void prismLogFlush() {
        try {
            Handles.PRISM_LOG_FLUSH.invokeExact();
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static void prismLogShutdown() {
        try {
            Handles.PRISM_LOG_SHUTDOWN.invokeExact();
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    public static void invokeAudioCallback(
            MemorySegment callbackPtr,
            MemorySegment userdata,
            MemorySegment samples,
            long sampleCount,
            long channels,
            long sampleRate
    ) {
        try {
            if (SIZE_T_IS_64_BIT) {
                AUDIO_CALLBACK_DOWNCALL.invokeExact(callbackPtr, userdata, samples, sampleCount, channels, sampleRate);
            } else {
                AUDIO_CALLBACK_DOWNCALL.invokeExact(callbackPtr, userdata, samples, (int) sampleCount, (int) channels, (int) sampleRate);
            }
        } catch (Throwable t) {
            throw sneakyThrow(t);
        }
    }

    // ==================== Upcall Functional Interfaces & Stub Allocators ====================

    @FunctionalInterface
    public interface AudioCallbackFn {
        void apply(MemorySegment userdata, MemorySegment samples, long sampleCount, long channels, long sampleRate);
    }

    @FunctionalInterface
    public interface AvailabilityCallbackFn {
        void apply(MemorySegment userdata, long backendId, MemorySegment name, boolean available);
    }

    @FunctionalInterface
    public interface BaselineCallbackFn {
        void apply(MemorySegment userdata);
    }

    @FunctionalInterface
    public interface LogCallbackFn {
        void apply(MemorySegment userdata, int level, MemorySegment source, MemorySegment message);
    }

    @FunctionalInterface
    public interface VoidPtrFn {
        void apply(MemorySegment ptr);
    }

    @FunctionalInterface
    public interface PtrToPtrFn {
        MemorySegment apply(MemorySegment ptr);
    }

    @FunctionalInterface
    public interface PtrToBoolFn {
        boolean apply(MemorySegment ptr);
    }

    @FunctionalInterface
    public interface PtrToIntFn {
        int apply(MemorySegment ptr);
    }

    @FunctionalInterface
    public interface SpeakFn {
        int apply(MemorySegment instance, MemorySegment text, boolean interrupt);
    }

    @FunctionalInterface
    public interface SpeakToMemoryFn {
        int apply(MemorySegment instance, MemorySegment text, MemorySegment callback, MemorySegment userdata);
    }

    @FunctionalInterface
    public interface PtrPtrToIntFn {
        int apply(MemorySegment instance, MemorySegment ptr);
    }

    @FunctionalInterface
    public interface PtrFloatToIntFn {
        int apply(MemorySegment instance, float value);
    }

    @FunctionalInterface
    public interface PtrSizeTToIntFn {
        int apply(MemorySegment instance, long value);
    }

    @FunctionalInterface
    public interface PtrSizeTPtrToIntFn {
        int apply(MemorySegment instance, long value, MemorySegment outPtr);
    }

    private static final MethodHandle MH_AUDIO_CB = findInterfaceMethod(AudioCallbackFn.class, "apply",
            MethodType.methodType(void.class, MemorySegment.class, MemorySegment.class, long.class, long.class, long.class));
    private static final MethodHandle MH_AVAILABILITY_CB = findInterfaceMethod(AvailabilityCallbackFn.class, "apply",
            MethodType.methodType(void.class, MemorySegment.class, long.class, MemorySegment.class, boolean.class));
    private static final MethodHandle MH_BASELINE_CB = findInterfaceMethod(BaselineCallbackFn.class, "apply",
            MethodType.methodType(void.class, MemorySegment.class));
    private static final MethodHandle MH_LOG_CB = findInterfaceMethod(LogCallbackFn.class, "apply",
            MethodType.methodType(void.class, MemorySegment.class, int.class, MemorySegment.class, MemorySegment.class));
    private static final MethodHandle MH_VOID_PTR = findInterfaceMethod(VoidPtrFn.class, "apply",
            MethodType.methodType(void.class, MemorySegment.class));
    private static final MethodHandle MH_PTR_TO_PTR = findInterfaceMethod(PtrToPtrFn.class, "apply",
            MethodType.methodType(MemorySegment.class, MemorySegment.class));
    private static final MethodHandle MH_PTR_TO_BOOL = findInterfaceMethod(PtrToBoolFn.class, "apply",
            MethodType.methodType(boolean.class, MemorySegment.class));
    private static final MethodHandle MH_PTR_TO_INT = findInterfaceMethod(PtrToIntFn.class, "apply",
            MethodType.methodType(int.class, MemorySegment.class));
    private static final MethodHandle MH_SPEAK = findInterfaceMethod(SpeakFn.class, "apply",
            MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, boolean.class));
    private static final MethodHandle MH_SPEAK_TO_MEMORY = findInterfaceMethod(SpeakToMemoryFn.class, "apply",
            MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, MemorySegment.class, MemorySegment.class));
    private static final MethodHandle MH_PTR_PTR_TO_INT = findInterfaceMethod(PtrPtrToIntFn.class, "apply",
            MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class));
    private static final MethodHandle MH_PTR_FLOAT_TO_INT = findInterfaceMethod(PtrFloatToIntFn.class, "apply",
            MethodType.methodType(int.class, MemorySegment.class, float.class));
    private static final MethodHandle MH_PTR_SIZET_TO_INT = findInterfaceMethod(PtrSizeTToIntFn.class, "apply",
            MethodType.methodType(int.class, MemorySegment.class, long.class));
    private static final MethodHandle MH_PTR_SIZET_PTR_TO_INT = findInterfaceMethod(PtrSizeTPtrToIntFn.class, "apply",
            MethodType.methodType(int.class, MemorySegment.class, long.class, MemorySegment.class));

    private static MethodHandle findInterfaceMethod(Class<?> iface, String name, MethodType type) {
        try {
            return LOOKUP.findVirtual(iface, name, type);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public static MemorySegment allocateAudioCallback(AudioCallbackFn fn, Arena arena) {
        return LINKER.upcallStub(adaptSizeTUpcall(MH_AUDIO_CB.bindTo(fn), AUDIO_CALLBACK_DESC), AUDIO_CALLBACK_DESC, arena);
    }

    public static MemorySegment allocateAvailabilityCallback(AvailabilityCallbackFn fn, Arena arena) {
        return LINKER.upcallStub(MH_AVAILABILITY_CB.bindTo(fn), AVAILABILITY_CALLBACK_DESC, arena);
    }

    public static MemorySegment allocateBaselineCallback(BaselineCallbackFn fn, Arena arena) {
        return LINKER.upcallStub(MH_BASELINE_CB.bindTo(fn), BASELINE_CALLBACK_DESC, arena);
    }

    public static MemorySegment allocateLogCallback(LogCallbackFn fn, Arena arena) {
        return LINKER.upcallStub(MH_LOG_CB.bindTo(fn), LOG_CALLBACK_DESC, arena);
    }

    public static MemorySegment allocateUserdataFree(VoidPtrFn fn, Arena arena) {
        return LINKER.upcallStub(MH_VOID_PTR.bindTo(fn), USERDATA_FREE_DESC, arena);
    }

    public static MemorySegment allocateVtCreate(PtrToPtrFn fn, Arena arena) {
        return LINKER.upcallStub(MH_PTR_TO_PTR.bindTo(fn), VT_CREATE_DESC, arena);
    }

    public static MemorySegment allocateVtDestroy(VoidPtrFn fn, Arena arena) {
        return LINKER.upcallStub(MH_VOID_PTR.bindTo(fn), VT_DESTROY_DESC, arena);
    }

    public static MemorySegment allocateVtIsSupported(PtrToBoolFn fn, Arena arena) {
        return LINKER.upcallStub(MH_PTR_TO_BOOL.bindTo(fn), VT_IS_SUPPORTED_DESC, arena);
    }

    public static MemorySegment allocateVtNoArgs(PtrToIntFn fn, Arena arena) {
        return LINKER.upcallStub(MH_PTR_TO_INT.bindTo(fn), VT_NO_ARGS_DESC, arena);
    }

    public static MemorySegment allocateVtTextBool(SpeakFn fn, Arena arena) {
        return LINKER.upcallStub(MH_SPEAK.bindTo(fn), VT_TEXT_BOOL_DESC, arena);
    }

    public static MemorySegment allocateVtSpeakToMemory(SpeakToMemoryFn fn, Arena arena) {
        return LINKER.upcallStub(MH_SPEAK_TO_MEMORY.bindTo(fn), VT_SPEAK_TO_MEMORY_DESC, arena);
    }

    public static MemorySegment allocateVtPtrArg(PtrPtrToIntFn fn, Arena arena) {
        return LINKER.upcallStub(MH_PTR_PTR_TO_INT.bindTo(fn), VT_PTR_ARG_DESC, arena);
    }

    public static MemorySegment allocateVtFloatArg(PtrFloatToIntFn fn, Arena arena) {
        return LINKER.upcallStub(MH_PTR_FLOAT_TO_INT.bindTo(fn), VT_FLOAT_ARG_DESC, arena);
    }

    public static MemorySegment allocateVtSizeTArg(PtrSizeTToIntFn fn, Arena arena) {
        return LINKER.upcallStub(adaptSizeTUpcall(MH_PTR_SIZET_TO_INT.bindTo(fn), VT_SIZE_T_ARG_DESC), VT_SIZE_T_ARG_DESC, arena);
    }

    public static MemorySegment allocateVtSizeTPtrArg(PtrSizeTPtrToIntFn fn, Arena arena) {
        return LINKER.upcallStub(adaptSizeTUpcall(MH_PTR_SIZET_PTR_TO_INT.bindTo(fn), VT_SIZE_T_PTR_ARG_DESC), VT_SIZE_T_PTR_ARG_DESC, arena);
    }

    private static RuntimeException sneakyThrow(Throwable t) {
        if (t instanceof RuntimeException re) {
            throw re;
        }
        if (t instanceof Error err) {
            throw err;
        }
        throw new RuntimeException(t);
    }
}
