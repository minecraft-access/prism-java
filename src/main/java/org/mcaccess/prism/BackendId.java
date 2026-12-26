package org.mcaccess.prism;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Value type representing a 64-bit PRISM backend identifier.
 * <p>
 * Built-in backends are exposed as predefined constants. Custom, plugin, and future
 * backend identifiers are preserved losslessly via {@link #of(long)}.
 *
 * @param id 64-bit native PRISM backend identifier
 */
public record BackendId(long id) {
    /** Invalid or sentinel backend ID (always 0). */
    public static final BackendId INVALID = new BackendId(0L);
    /** Microsoft Speech API (SAPI 5) backend. */
    public static final BackendId SAPI = new BackendId(0x1D6DF72422CEEE66L);
    /** Apple AVSpeechSynthesizer backend. */
    public static final BackendId AV_SPEECH = new BackendId(0x28E3429577805C24L);
    /** Apple VoiceOver screen reader backend. */
    public static final BackendId VOICE_OVER = new BackendId(0xCB4897961A754BCBL);
    /** Linux Speech Dispatcher backend. */
    public static final BackendId SPEECH_DISPATCHER = new BackendId(0xE3D6F895D949EBFEL);
    /** NVDA screen reader backend. */
    public static final BackendId NVDA = new BackendId(0x89CC19C5C4AC1A56L);
    /** JAWS screen reader backend. */
    public static final BackendId JAWS = new BackendId(0xAC3D60E9BD84B53EL);
    /** Windows OneCore speech synthesis backend. */
    public static final BackendId ONE_CORE = new BackendId(0x6797D32F0D994CB4L);
    /** Linux Orca screen reader backend. */
    public static final BackendId ORCA = new BackendId(0x10AA1FC05A17F96CL);
    /** Android Accessibility / TalkBack screen reader backend. */
    public static final BackendId ANDROID_SCREEN_READER = new BackendId(0xD199C175AEEC494BL);
    /** Android TextToSpeech engine backend. */
    public static final BackendId ANDROID_TTS = new BackendId(0xBC175831BFE4E5CCL);
    /** Web Speech API synthesis backend. */
    public static final BackendId WEB_SPEECH = new BackendId(0x3572538D44D44A8FL);
    /** Windows UI Automation (UIA) notification backend. */
    public static final BackendId UIA = new BackendId(0x6238F019DB678F8EL);
    /** Zhengdu Screen Reader (ZDSR) backend. */
    public static final BackendId ZDSR = new BackendId(0x3D93C56C9E7F2A2EL);
    /** ZoomText screen magnifier and reader backend. */
    public static final BackendId ZOOM_TEXT = new BackendId(0xAE439D62DC7B1479L);
    /** Dolphin ScreenReader and SuperNova backend. */
    public static final BackendId DOLPHIN = new BackendId(0x266E22228D0BA5BFL);
    /** BoyPCReader screen reader backend. */
    public static final BackendId BOY_PC_READER = new BackendId(0x285ABA1C16F3300FL);
    /** PC-Talker screen reader backend. */
    public static final BackendId PC_TALKER = new BackendId(0x344B951962E3B835L);
    /** SenseReader screen reader backend. */
    public static final BackendId SENSE_READER = new BackendId(0xED4760890B55C2F2L);
    /** System Access screen reader backend. */
    public static final BackendId SYSTEM_ACCESS = new BackendId(0x8380F2A37B2C3EB6L);
    /** Window-Eyes screen reader backend. */
    public static final BackendId WINDOW_EYES = new BackendId(0x9120D89908785C13L);
    /** Spiel speech synthesis backend. */
    public static final BackendId SPIEL = new BackendId(0x478B44F14AD3D89CL);
    /** Microsoft GDK speech synthesis backend. */
    public static final BackendId GDK_SPEECH = new BackendId(0xD39D872349416B11L);
    /** System clipboard backend. */
    public static final BackendId CLIPBOARD = new BackendId(0x7056908DE8F9F991L);
    /** Silent no-speech backend that produces no output. */
    public static final BackendId NO_SPEECH = new BackendId(0xC2C0EAB0BF97A5F0L);

    private static final Map<Long, BackendId> KNOWN_BY_ID;
    private static final Map<Long, String> KNOWN_NAMES;
    private static final List<BackendId> KNOWN_VALUES;

    static {
        Map<Long, BackendId> ids = new LinkedHashMap<>();
        Map<Long, String> names = new LinkedHashMap<>();
        register(ids, names, "SAPI", SAPI);
        register(ids, names, "AV_SPEECH", AV_SPEECH);
        register(ids, names, "VOICE_OVER", VOICE_OVER);
        register(ids, names, "SPEECH_DISPATCHER", SPEECH_DISPATCHER);
        register(ids, names, "NVDA", NVDA);
        register(ids, names, "JAWS", JAWS);
        register(ids, names, "ONE_CORE", ONE_CORE);
        register(ids, names, "ORCA", ORCA);
        register(ids, names, "ANDROID_SCREEN_READER", ANDROID_SCREEN_READER);
        register(ids, names, "ANDROID_TTS", ANDROID_TTS);
        register(ids, names, "WEB_SPEECH", WEB_SPEECH);
        register(ids, names, "UIA", UIA);
        register(ids, names, "ZDSR", ZDSR);
        register(ids, names, "ZOOM_TEXT", ZOOM_TEXT);
        register(ids, names, "DOLPHIN", DOLPHIN);
        register(ids, names, "BOY_PC_READER", BOY_PC_READER);
        register(ids, names, "PC_TALKER", PC_TALKER);
        register(ids, names, "SENSE_READER", SENSE_READER);
        register(ids, names, "SYSTEM_ACCESS", SYSTEM_ACCESS);
        register(ids, names, "WINDOW_EYES", WINDOW_EYES);
        register(ids, names, "SPIEL", SPIEL);
        register(ids, names, "GDK_SPEECH", GDK_SPEECH);
        register(ids, names, "CLIPBOARD", CLIPBOARD);
        register(ids, names, "NO_SPEECH", NO_SPEECH);
        KNOWN_BY_ID = Map.copyOf(ids);
        KNOWN_NAMES = Map.copyOf(names);
        KNOWN_VALUES = List.copyOf(ids.values());
    }

    private static void register(Map<Long, BackendId> ids, Map<Long, String> names, String name, BackendId value) {
        ids.put(value.id, value);
        names.put(value.id, name);
    }

    /**
     * Returns a {@link BackendId} for the given 64-bit native identifier.
     * {@code 0L} returns {@link #INVALID}, predefined built-in identifiers return their canonical
     * constant instance, and custom or unknown identifiers return a new {@link BackendId}
     * preserving the raw 64-bit value.
     *
     * @param id 64-bit backend ID
     * @return {@link BackendId} representing {@code id}
     */
    public static BackendId of(long id) {
        if (id == INVALID.id) {
            return INVALID;
        }
        BackendId known = KNOWN_BY_ID.get(id);
        return known != null ? known : new BackendId(id);
    }

    /**
     * Looks up a predefined built-in {@link BackendId} by its 64-bit native identifier.
     * Returns empty for {@link #INVALID} and custom/unknown IDs.
     *
     * @param id 64-bit backend ID
     * @return optional containing the predefined {@link BackendId} if known
     */
    public static Optional<BackendId> fromKnownId(long id) {
        return Optional.ofNullable(KNOWN_BY_ID.get(id));
    }

    /**
     * Returns an unmodifiable list of all predefined built-in {@link BackendId} constants
     * (excluding the {@link #INVALID} sentinel).
     *
     * @return list of predefined backend identifiers
     */
    public static List<BackendId> knownValues() {
        return KNOWN_VALUES;
    }

    /**
     * Checks whether this identifier is valid (non-zero).
     *
     * @return {@code true} if not {@link #INVALID}, {@code false} otherwise
     */
    public boolean isValid() {
        return id != INVALID.id;
    }

    /**
     * Checks whether this identifier corresponds to a predefined built-in backend constant.
     * Returns {@code false} for {@link #INVALID} and custom/unknown IDs.
     *
     * @return {@code true} if predefined built-in backend, {@code false} otherwise
     */
    public boolean isKnown() {
        return KNOWN_BY_ID.containsKey(id);
    }

    /**
     * Gets the constant name if this identifier is a predefined built-in backend constant.
     *
     * @return optional constant name (e.g. {@code "NVDA"}), or empty for {@link #INVALID} and custom IDs
     */
    public Optional<String> knownName() {
        return Optional.ofNullable(KNOWN_NAMES.get(id));
    }

    @Override
    public String toString() {
        String hex = String.format("0x%016x", id);
        if (id == INVALID.id) {
            return "BackendId[INVALID (" + hex + ")]";
        }
        String name = KNOWN_NAMES.get(id);
        return name != null ? "BackendId[" + name + " (" + hex + ")]" : "BackendId[CUSTOM (" + hex + ")]";
    }
}
