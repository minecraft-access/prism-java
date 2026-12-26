package org.mcaccess.prism;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BackendIdTest {

    @Test
    void testAllKnownBackendIds() {
        assertThat(BackendId.INVALID.id()).isEqualTo(0L);
        assertThat(BackendId.INVALID.isValid()).isFalse();
        assertThat(BackendId.INVALID.isKnown()).isFalse();
        assertThat(BackendId.INVALID.knownName()).isEmpty();
        assertThat(BackendId.fromKnownId(0L)).isEmpty();
        assertThat(BackendId.knownValues()).doesNotContain(BackendId.INVALID);

        assertThat(BackendId.SAPI.id()).isEqualTo(0x1D6DF72422CEEE66L);
        assertThat(BackendId.AV_SPEECH.id()).isEqualTo(0x28E3429577805C24L);
        assertThat(BackendId.VOICE_OVER.id()).isEqualTo(0xCB4897961A754BCBL);
        assertThat(BackendId.SPEECH_DISPATCHER.id()).isEqualTo(0xE3D6F895D949EBFEL);
        assertThat(BackendId.NVDA.id()).isEqualTo(0x89CC19C5C4AC1A56L);
        assertThat(BackendId.JAWS.id()).isEqualTo(0xAC3D60E9BD84B53EL);
        assertThat(BackendId.ONE_CORE.id()).isEqualTo(0x6797D32F0D994CB4L);
        assertThat(BackendId.ORCA.id()).isEqualTo(0x10AA1FC05A17F96CL);
        assertThat(BackendId.ANDROID_SCREEN_READER.id()).isEqualTo(0xD199C175AEEC494BL);
        assertThat(BackendId.ANDROID_TTS.id()).isEqualTo(0xBC175831BFE4E5CCL);
        assertThat(BackendId.WEB_SPEECH.id()).isEqualTo(0x3572538D44D44A8FL);
        assertThat(BackendId.UIA.id()).isEqualTo(0x6238F019DB678F8EL);
        assertThat(BackendId.ZDSR.id()).isEqualTo(0x3D93C56C9E7F2A2EL);
        assertThat(BackendId.ZOOM_TEXT.id()).isEqualTo(0xAE439D62DC7B1479L);
        assertThat(BackendId.DOLPHIN.id()).isEqualTo(0x266E22228D0BA5BFL);
        assertThat(BackendId.BOY_PC_READER.id()).isEqualTo(0x285ABA1C16F3300FL);
        assertThat(BackendId.PC_TALKER.id()).isEqualTo(0x344B951962E3B835L);
        assertThat(BackendId.SENSE_READER.id()).isEqualTo(0xED4760890B55C2F2L);
        assertThat(BackendId.SYSTEM_ACCESS.id()).isEqualTo(0x8380F2A37B2C3EB6L);
        assertThat(BackendId.WINDOW_EYES.id()).isEqualTo(0x9120D89908785C13L);
        assertThat(BackendId.SPIEL.id()).isEqualTo(0x478B44F14AD3D89CL);
        assertThat(BackendId.GDK_SPEECH.id()).isEqualTo(0xD39D872349416B11L);
        assertThat(BackendId.CLIPBOARD.id()).isEqualTo(0x7056908DE8F9F991L);
        assertThat(BackendId.NO_SPEECH.id()).isEqualTo(0xC2C0EAB0BF97A5F0L);
        assertThat(BackendId.knownValues()).hasSize(24);
    }

    @Test
    void testOfAndCustomBackendIds() {
        assertThat(BackendId.of(0L)).isSameAs(BackendId.INVALID);
        assertThat(BackendId.of(0x1D6DF72422CEEE66L)).isSameAs(BackendId.SAPI);
        assertThat(BackendId.of(0x89CC19C5C4AC1A56L)).isSameAs(BackendId.NVDA);
        assertThat(BackendId.of(0x266E22228D0BA5BFL)).isSameAs(BackendId.DOLPHIN);
        assertThat(BackendId.of(0xC2C0EAB0BF97A5F0L)).isSameAs(BackendId.NO_SPEECH);
        assertThat(BackendId.fromKnownId(0xD39D872349416B11L)).contains(BackendId.GDK_SPEECH);
        assertThat(BackendId.fromKnownId(0x7056908DE8F9F991L)).contains(BackendId.CLIPBOARD);
        assertThat(BackendId.fromKnownId(0x123456789L)).isEmpty();

        BackendId custom = BackendId.of(0x123456789ABCDEF0L);
        assertThat(custom.id()).isEqualTo(0x123456789ABCDEF0L);
        assertThat(custom.isValid()).isTrue();
        assertThat(custom.isKnown()).isFalse();
        assertThat(custom.knownName()).isEmpty();
        assertThat(custom.toString()).contains("CUSTOM").contains("123456789abcdef0");
        assertThat(BackendId.INVALID.toString()).contains("INVALID");
        assertThat(BackendId.NVDA.knownName()).contains("NVDA");
        assertThat(BackendId.NVDA.toString()).contains("NVDA");
    }
}
