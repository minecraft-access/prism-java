package org.mcaccess.prism;

import org.mcaccess.prism.natives.PrismNative;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Error codes defined by the PRISM C API ({@code PrismError}).
 * <p>
 * The numeric values are part of PRISM's ABI and will not change across releases, though
 * newer library versions may add new error codes.
 */
public enum PrismError {
    /** Operation completed without error ({@code PRISM_OK}). */
    OK(0),
    /** The backend was not initialized ({@code PRISM_ERROR_NOT_INITIALIZED}). */
    NOT_INITIALIZED(1),
    /** An invalid parameter was passed ({@code PRISM_ERROR_INVALID_PARAM}). */
    INVALID_PARAM(2),
    /** The operation is not supported by the backend ({@code PRISM_ERROR_NOT_IMPLEMENTED}). */
    NOT_IMPLEMENTED(3),
    /** No voices are available for the backend ({@code PRISM_ERROR_NO_VOICES}). */
    NO_VOICES(4),
    /** The specified voice was not found ({@code PRISM_ERROR_VOICE_NOT_FOUND}). */
    VOICE_NOT_FOUND(5),
    /** Speech synthesis failed ({@code PRISM_ERROR_SPEAK_FAILURE}). */
    SPEAK_FAILURE(6),
    /** Memory allocation failed ({@code PRISM_ERROR_MEMORY_FAILURE}). */
    MEMORY_FAILURE(7),
    /** A parameter value exceeded its valid range ({@code PRISM_ERROR_RANGE_OUT_OF_BOUNDS}). */
    RANGE_OUT_OF_BOUNDS(8),
    /** An internal backend error occurred ({@code PRISM_ERROR_INTERNAL}). */
    INTERNAL(9),
    /** Attempted to stop or pause when not speaking ({@code PRISM_ERROR_NOT_SPEAKING}). */
    NOT_SPEAKING(10),
    /** Attempted to resume when not paused ({@code PRISM_ERROR_NOT_PAUSED}). */
    NOT_PAUSED(11),
    /** Attempted to pause when already paused ({@code PRISM_ERROR_ALREADY_PAUSED}). */
    ALREADY_PAUSED(12),
    /** A string parameter contained invalid UTF-8 ({@code PRISM_ERROR_INVALID_UTF8}). */
    INVALID_UTF8(13),
    /** The operation is invalid in the current state ({@code PRISM_ERROR_INVALID_OPERATION}). */
    INVALID_OPERATION(14),
    /** Attempted to initialize an already-initialized backend ({@code PRISM_ERROR_ALREADY_INITIALIZED}). */
    ALREADY_INITIALIZED(15),
    /** The backend is not available on this system ({@code PRISM_ERROR_BACKEND_NOT_AVAILABLE}). */
    BACKEND_NOT_AVAILABLE(16),
    /** An unspecified or unrecognized error occurred ({@code PRISM_ERROR_UNKNOWN}). */
    UNKNOWN(17),
    /** The speech engine or voice uses an unsupported audio format ({@code PRISM_ERROR_INVALID_AUDIO_FORMAT}). */
    INVALID_AUDIO_FORMAT(18),
    /** The backend's instance limit would be exceeded ({@code PRISM_ERROR_INTERNAL_BACKEND_LIMIT_EXCEEDED}). */
    INTERNAL_BACKEND_LIMIT_EXCEEDED(19),
    /** The backend entered an undefined state and must be re-created ({@code PRISM_ERROR_BACKEND_ENTERED_UNDEFINED_STATE}). */
    BACKEND_ENTERED_UNDEFINED_STATE(20),
    /** A shared library plugin could not be opened ({@code PRISM_ERROR_LIBRARY_LOAD_FAILED}). */
    LIBRARY_LOAD_FAILED(21),
    /** A shared library is not a valid PRISM plugin ({@code PRISM_ERROR_LIBRARY_INVALID}). */
    LIBRARY_INVALID(22),
    /** A plugin is incompatible with this version of PRISM ({@code PRISM_ERROR_INCOMPATIBLE_ABI}). */
    INCOMPATIBLE_ABI(23);

    private static final Map<Integer, PrismError> BY_CODE = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(PrismError::code, Function.identity()));

    private final int code;

    PrismError(int code) {
        this.code = code;
    }

    /**
     * Gets the numeric PRISM C ABI error code.
     *
     * @return numeric error code
     */
    public int code() {
        return code;
    }

    /**
     * Gets the human-readable description for this error code from the loaded PRISM library.
     *
     * @return human-readable error message
     */
    public String getMessage() {
        NativeUtils.ensureLoaded();
        String msg = NativeUtils.readCString(PrismNative.prismErrorString(code));
        return msg.isEmpty() ? "Unknown error (" + code + ")" : msg;
    }

    /**
     * Looks up a known {@link PrismError} by its numeric C ABI code.
     *
     * @param code numeric PRISM error code
     * @return optional containing the matching {@link PrismError}, or empty if unrecognized
     */
    public static Optional<PrismError> fromCode(int code) {
        return Optional.ofNullable(BY_CODE.get(code));
    }

    /**
     * Converts a numeric C ABI error code to a {@link PrismError}, returning {@link #UNKNOWN}
     * if the code is not recognized by this version of the bindings.
     *
     * @param code numeric PRISM error code
     * @return matching {@link PrismError}, or {@link #UNKNOWN}
     */
    public static PrismError fromCodeOrUnknown(int code) {
        return BY_CODE.getOrDefault(code, UNKNOWN);
    }
}
