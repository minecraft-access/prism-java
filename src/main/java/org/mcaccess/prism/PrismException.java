package org.mcaccess.prism;

import org.mcaccess.prism.natives.PrismNative;

import java.lang.foreign.MemorySegment;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Abstract sealed base runtime exception for errors reported by the PRISM library.
 * <p>
 * Every instance is guaranteed to be one of the nested concrete subclasses corresponding
 * to a {@link PrismError} value, enabling exhaustive {@code switch} pattern matching.
 * Unrecognized numeric error codes from newer native PRISM libraries are reported as
 * {@link Unknown} while preserving the raw numeric code via {@link #getCode()}.
 */
public abstract sealed class PrismException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private static final Map<PrismError, Function<String, PrismException>> ERROR_FACTORIES;

    static {
        EnumMap<PrismError, Function<String, PrismException>> map = new EnumMap<>(PrismError.class);
        map.put(PrismError.NOT_INITIALIZED, NotInitialized::new);
        map.put(PrismError.INVALID_PARAM, InvalidParam::new);
        map.put(PrismError.NOT_IMPLEMENTED, NotImplemented::new);
        map.put(PrismError.NO_VOICES, NoVoices::new);
        map.put(PrismError.VOICE_NOT_FOUND, VoiceNotFound::new);
        map.put(PrismError.SPEAK_FAILURE, SpeakFailure::new);
        map.put(PrismError.MEMORY_FAILURE, MemoryFailure::new);
        map.put(PrismError.RANGE_OUT_OF_BOUNDS, RangeOutOfBounds::new);
        map.put(PrismError.INTERNAL, Internal::new);
        map.put(PrismError.NOT_SPEAKING, NotSpeaking::new);
        map.put(PrismError.NOT_PAUSED, NotPaused::new);
        map.put(PrismError.ALREADY_PAUSED, AlreadyPaused::new);
        map.put(PrismError.INVALID_UTF8, InvalidUtf8::new);
        map.put(PrismError.INVALID_OPERATION, InvalidOperation::new);
        map.put(PrismError.ALREADY_INITIALIZED, AlreadyInitialized::new);
        map.put(PrismError.BACKEND_NOT_AVAILABLE, BackendNotAvailable::new);
        map.put(PrismError.UNKNOWN, Unknown::new);
        map.put(PrismError.INVALID_AUDIO_FORMAT, InvalidAudioFormat::new);
        map.put(PrismError.INTERNAL_BACKEND_LIMIT_EXCEEDED, InternalBackendLimitExceeded::new);
        map.put(PrismError.BACKEND_ENTERED_UNDEFINED_STATE, BackendEnteredUndefinedState::new);
        map.put(PrismError.LIBRARY_LOAD_FAILED, LibraryLoadFailed::new);
        map.put(PrismError.LIBRARY_INVALID, LibraryInvalid::new);
        map.put(PrismError.INCOMPATIBLE_ABI, IncompatibleAbi::new);
        ERROR_FACTORIES = Map.copyOf(map);
    }

    /** Typed PRISM error associated with this exception. */
    private final PrismError error;
    /** Numeric PRISM C ABI error code associated with this exception. */
    private final int code;

    PrismException(String message, PrismError error) {
        this(message, error, error.code());
    }

    PrismException(String message, PrismError error, int code) {
        super(message);
        this.error = Objects.requireNonNull(error, "error must not be null");
        this.code = code;
    }

    /**
     * Gets the typed {@link PrismError} associated with this exception.
     * For unrecognized numeric codes returned by a newer native library, this returns {@link PrismError#UNKNOWN}.
     *
     * @return typed PRISM error
     */
    public PrismError getError() {
        return error;
    }

    /**
     * Gets the numeric PRISM C ABI error code associated with this exception.
     *
     * @return numeric PRISM error code
     */
    public int getCode() {
        return code;
    }

    /**
     * Throws the corresponding {@link PrismException} subclass if {@code result} is not {@code PRISM_OK}.
     */
    static void throwIfError(int result) {
        if (result == PrismError.OK.code()) {
            return;
        }
        MemorySegment msgPtr = PrismNative.prismErrorString(result);
        String message = NativeUtils.readCString(msgPtr);
        if (message.isEmpty()) {
            message = "Unknown PRISM error (code " + result + ")";
        }

        PrismError mapped = PrismError.fromCode(result).orElse(null);
        if (mapped != null) {
            Function<String, PrismException> factory = ERROR_FACTORIES.get(mapped);
            if (factory != null) {
                throw factory.apply(message);
            }
        }
        throw new Unknown(message, result);
    }

    /** The backend was not initialized; {@code prism_backend_initialize} was not called or failed. */
    public static final class NotInitialized extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link NotInitialized} exception.
         *
         * @param message error description
         */
        public NotInitialized(String message) {
            super(message, PrismError.NOT_INITIALIZED);
        }
    }

    /** An invalid parameter was passed to a function. */
    public static final class InvalidParam extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs an {@link InvalidParam} exception.
         *
         * @param message error description
         */
        public InvalidParam(String message) {
            super(message, PrismError.INVALID_PARAM);
        }
    }

    /** The operation is not supported by the selected backend. */
    public static final class NotImplemented extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link NotImplemented} exception.
         *
         * @param message error description
         */
        public NotImplemented(String message) {
            super(message, PrismError.NOT_IMPLEMENTED);
        }
    }

    /** No voices are available for this backend. */
    public static final class NoVoices extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link NoVoices} exception.
         *
         * @param message error description
         */
        public NoVoices(String message) {
            super(message, PrismError.NO_VOICES);
        }
    }

    /** The specified voice was not found. */
    public static final class VoiceNotFound extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link VoiceNotFound} exception.
         *
         * @param message error description
         */
        public VoiceNotFound(String message) {
            super(message, PrismError.VOICE_NOT_FOUND);
        }
    }

    /** Speech synthesis failed. */
    public static final class SpeakFailure extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link SpeakFailure} exception.
         *
         * @param message error description
         */
        public SpeakFailure(String message) {
            super(message, PrismError.SPEAK_FAILURE);
        }
    }

    /** Memory allocation failed. */
    public static final class MemoryFailure extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link MemoryFailure} exception.
         *
         * @param message error description
         */
        public MemoryFailure(String message) {
            super(message, PrismError.MEMORY_FAILURE);
        }
    }

    /** A parameter value exceeded its valid range. */
    public static final class RangeOutOfBounds extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link RangeOutOfBounds} exception.
         *
         * @param message error description
         */
        public RangeOutOfBounds(String message) {
            super(message, PrismError.RANGE_OUT_OF_BOUNDS);
        }
    }

    /** An internal backend error occurred. */
    public static final class Internal extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs an {@link Internal} exception.
         *
         * @param message error description
         */
        public Internal(String message) {
            super(message, PrismError.INTERNAL);
        }
    }

    /** Attempted to stop or pause when not speaking. */
    public static final class NotSpeaking extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link NotSpeaking} exception.
         *
         * @param message error description
         */
        public NotSpeaking(String message) {
            super(message, PrismError.NOT_SPEAKING);
        }
    }

    /** Attempted to resume when not paused. */
    public static final class NotPaused extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link NotPaused} exception.
         *
         * @param message error description
         */
        public NotPaused(String message) {
            super(message, PrismError.NOT_PAUSED);
        }
    }

    /** Attempted to pause when already paused. */
    public static final class AlreadyPaused extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs an {@link AlreadyPaused} exception.
         *
         * @param message error description
         */
        public AlreadyPaused(String message) {
            super(message, PrismError.ALREADY_PAUSED);
        }
    }

    /** A string parameter contained invalid UTF-8. */
    public static final class InvalidUtf8 extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs an {@link InvalidUtf8} exception.
         *
         * @param message error description
         */
        public InvalidUtf8(String message) {
            super(message, PrismError.INVALID_UTF8);
        }
    }

    /** The operation is invalid in the current state. */
    public static final class InvalidOperation extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs an {@link InvalidOperation} exception.
         *
         * @param message error description
         */
        public InvalidOperation(String message) {
            super(message, PrismError.INVALID_OPERATION);
        }
    }

    /** Attempted to initialize an already-initialized backend. */
    public static final class AlreadyInitialized extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs an {@link AlreadyInitialized} exception.
         *
         * @param message error description
         */
        public AlreadyInitialized(String message) {
            super(message, PrismError.ALREADY_INITIALIZED);
        }
    }

    /** The backend is not available on this system. */
    public static final class BackendNotAvailable extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link BackendNotAvailable} exception.
         *
         * @param message error description
         */
        public BackendNotAvailable(String message) {
            super(message, PrismError.BACKEND_NOT_AVAILABLE);
        }
    }

    /** An unspecified or unrecognized error occurred. */
    public static final class Unknown extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs an {@link Unknown} exception with error code {@link PrismError#UNKNOWN}.
         *
         * @param message error description
         */
        public Unknown(String message) {
            super(message, PrismError.UNKNOWN);
        }

        /**
         * Constructs an {@link Unknown} exception preserving an unrecognized raw error code.
         *
         * @param message error description
         * @param code    non-zero raw numeric PRISM error code
         * @throws IllegalArgumentException if {@code code} is {@code 0} ({@code PRISM_OK})
         */
        public Unknown(String message, int code) {
            super(message, PrismError.UNKNOWN, validateNonZeroCode(code));
        }

        private static int validateNonZeroCode(int code) {
            if (code == PrismError.OK.code()) {
                throw new IllegalArgumentException("Error code must not be 0 (PRISM_OK)");
            }
            return code;
        }
    }

    /**
     * Either the backend speech engine or backend voice has an audio format that PRISM cannot handle,
     * or the parameters reported by the underlying engine were nonsensical.
     */
    public static final class InvalidAudioFormat extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs an {@link InvalidAudioFormat} exception.
         *
         * @param message error description
         */
        public InvalidAudioFormat(String message) {
            super(message, PrismError.INVALID_AUDIO_FORMAT);
        }
    }

    /**
     * The backend possesses an internal hard ceiling on how many instances may exist concurrently,
     * and initializing another instance would exceed it.
     */
    public static final class InternalBackendLimitExceeded extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs an {@link InternalBackendLimitExceeded} exception.
         *
         * @param message error description
         */
        public InternalBackendLimitExceeded(String message) {
            super(message, PrismError.INTERNAL_BACKEND_LIMIT_EXCEEDED);
        }
    }

    /**
     * An error caused the backend to enter an undefined state. The caller should discard and
     * re-create the backend instance.
     */
    public static final class BackendEnteredUndefinedState extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link BackendEnteredUndefinedState} exception.
         *
         * @param message error description
         */
        public BackendEnteredUndefinedState(String message) {
            super(message, PrismError.BACKEND_ENTERED_UNDEFINED_STATE);
        }
    }

    /** Failed to load a native plugin library. */
    public static final class LibraryLoadFailed extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link LibraryLoadFailed} exception.
         *
         * @param message error description
         */
        public LibraryLoadFailed(String message) {
            super(message, PrismError.LIBRARY_LOAD_FAILED);
        }
    }

    /** A native plugin library is invalid or missing the required {@code prism_plugin_query} symbol. */
    public static final class LibraryInvalid extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs a {@link LibraryInvalid} exception.
         *
         * @param message error description
         */
        public LibraryInvalid(String message) {
            super(message, PrismError.LIBRARY_INVALID);
        }
    }

    /** A native plugin has an incompatible ABI version or declined the host. */
    public static final class IncompatibleAbi extends PrismException {
        private static final long serialVersionUID = 1L;

        /**
         * Constructs an {@link IncompatibleAbi} exception.
         *
         * @param message error description
         */
        public IncompatibleAbi(String message) {
            super(message, PrismError.INCOMPATIBLE_ABI);
        }
    }
}
