package org.mcaccess.prism;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PrismExceptionTest {

    @Test
    void testNoErrorOnZero() {
        PrismException.throwIfError(0);
    }

    @Test
    void testThrowIfErrorCasesAndExhaustiveSealedSwitch() {
        assertThatThrownBy(() -> PrismException.throwIfError(1))
                .isInstanceOf(PrismException.NotInitialized.class);
        assertThatThrownBy(() -> PrismException.throwIfError(2))
                .isInstanceOf(PrismException.InvalidParam.class);
        assertThatThrownBy(() -> PrismException.throwIfError(3))
                .isInstanceOf(PrismException.NotImplemented.class);
        assertThatThrownBy(() -> PrismException.throwIfError(4))
                .isInstanceOf(PrismException.NoVoices.class);
        assertThatThrownBy(() -> PrismException.throwIfError(5))
                .isInstanceOf(PrismException.VoiceNotFound.class);
        assertThatThrownBy(() -> PrismException.throwIfError(6))
                .isInstanceOf(PrismException.SpeakFailure.class);
        assertThatThrownBy(() -> PrismException.throwIfError(7))
                .isInstanceOf(PrismException.MemoryFailure.class);
        assertThatThrownBy(() -> PrismException.throwIfError(8))
                .isInstanceOf(PrismException.RangeOutOfBounds.class);
        assertThatThrownBy(() -> PrismException.throwIfError(9))
                .isInstanceOf(PrismException.Internal.class);
        assertThatThrownBy(() -> PrismException.throwIfError(10))
                .isInstanceOf(PrismException.NotSpeaking.class);
        assertThatThrownBy(() -> PrismException.throwIfError(11))
                .isInstanceOf(PrismException.NotPaused.class);
        assertThatThrownBy(() -> PrismException.throwIfError(12))
                .isInstanceOf(PrismException.AlreadyPaused.class);
        assertThatThrownBy(() -> PrismException.throwIfError(13))
                .isInstanceOf(PrismException.InvalidUtf8.class);
        assertThatThrownBy(() -> PrismException.throwIfError(14))
                .isInstanceOf(PrismException.InvalidOperation.class);
        assertThatThrownBy(() -> PrismException.throwIfError(15))
                .isInstanceOf(PrismException.AlreadyInitialized.class);
        assertThatThrownBy(() -> PrismException.throwIfError(16))
                .isInstanceOf(PrismException.BackendNotAvailable.class);
        assertThatThrownBy(() -> PrismException.throwIfError(17))
                .isInstanceOf(PrismException.Unknown.class);
        assertThatThrownBy(() -> PrismException.throwIfError(18))
                .isInstanceOf(PrismException.InvalidAudioFormat.class);
        assertThatThrownBy(() -> PrismException.throwIfError(19))
                .isInstanceOf(PrismException.InternalBackendLimitExceeded.class);
        assertThatThrownBy(() -> PrismException.throwIfError(20))
                .isInstanceOf(PrismException.BackendEnteredUndefinedState.class);
        assertThatThrownBy(() -> PrismException.throwIfError(21))
                .isInstanceOf(PrismException.LibraryLoadFailed.class);
        assertThatThrownBy(() -> PrismException.throwIfError(22))
                .isInstanceOf(PrismException.LibraryInvalid.class);
        assertThatThrownBy(() -> PrismException.throwIfError(23))
                .isInstanceOf(PrismException.IncompatibleAbi.class)
                .satisfies(ex -> {
                    PrismException pe = (PrismException) ex;
                    assertThat(pe.getCode()).isEqualTo(23);
                    assertThat(pe.getError()).isEqualTo(PrismError.INCOMPATIBLE_ABI);
                });

        // Unrecognized native error code maps to Unknown while preserving raw code
        assertThatThrownBy(() -> PrismException.throwIfError(999))
                .isInstanceOf(PrismException.Unknown.class)
                .satisfies(ex -> {
                    PrismException pe = (PrismException) ex;
                    assertThat(pe.getCode()).isEqualTo(999);
                    assertThat(pe.getError()).isEqualTo(PrismError.UNKNOWN);
                    assertThat(classify(pe)).isEqualTo(PrismError.UNKNOWN);
                });

        // Unknown must reject PRISM_OK (0)
        assertThatThrownBy(() -> new PrismException.Unknown("invalid zero code", 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // Verifies exhaustive sealed pattern matching without a default branch.
    private static PrismError classify(PrismException ex) {
        return switch (ex) {
            case PrismException.NotInitialized _ -> PrismError.NOT_INITIALIZED;
            case PrismException.InvalidParam _ -> PrismError.INVALID_PARAM;
            case PrismException.NotImplemented _ -> PrismError.NOT_IMPLEMENTED;
            case PrismException.NoVoices _ -> PrismError.NO_VOICES;
            case PrismException.VoiceNotFound _ -> PrismError.VOICE_NOT_FOUND;
            case PrismException.SpeakFailure _ -> PrismError.SPEAK_FAILURE;
            case PrismException.MemoryFailure _ -> PrismError.MEMORY_FAILURE;
            case PrismException.RangeOutOfBounds _ -> PrismError.RANGE_OUT_OF_BOUNDS;
            case PrismException.Internal _ -> PrismError.INTERNAL;
            case PrismException.NotSpeaking _ -> PrismError.NOT_SPEAKING;
            case PrismException.NotPaused _ -> PrismError.NOT_PAUSED;
            case PrismException.AlreadyPaused _ -> PrismError.ALREADY_PAUSED;
            case PrismException.InvalidUtf8 _ -> PrismError.INVALID_UTF8;
            case PrismException.InvalidOperation _ -> PrismError.INVALID_OPERATION;
            case PrismException.AlreadyInitialized _ -> PrismError.ALREADY_INITIALIZED;
            case PrismException.BackendNotAvailable _ -> PrismError.BACKEND_NOT_AVAILABLE;
            case PrismException.Unknown _ -> PrismError.UNKNOWN;
            case PrismException.InvalidAudioFormat _ -> PrismError.INVALID_AUDIO_FORMAT;
            case PrismException.InternalBackendLimitExceeded _ -> PrismError.INTERNAL_BACKEND_LIMIT_EXCEEDED;
            case PrismException.BackendEnteredUndefinedState _ -> PrismError.BACKEND_ENTERED_UNDEFINED_STATE;
            case PrismException.LibraryLoadFailed _ -> PrismError.LIBRARY_LOAD_FAILED;
            case PrismException.LibraryInvalid _ -> PrismError.LIBRARY_INVALID;
            case PrismException.IncompatibleAbi _ -> PrismError.INCOMPATIBLE_ABI;
        };
    }
}
