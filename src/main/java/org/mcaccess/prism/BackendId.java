package org.mcaccess.prism;

import org.mcaccess.prism.natives.prism_h;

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
    /** Invalid or unknown backend ID (always 0). */
    public static final BackendId INVALID = new BackendId(prism_h.PRISM_BACKEND_INVALID());
    /** Microsoft Speech API (SAPI 5) backend. */
    public static final BackendId SAPI = new BackendId(prism_h.PRISM_BACKEND_SAPI());
    /** Apple AVSpeechSynthesizer backend. */
    public static final BackendId AV_SPEECH = new BackendId(prism_h.PRISM_BACKEND_AV_SPEECH());
    /** Apple VoiceOver screen reader backend. */
    public static final BackendId VOICE_OVER = new BackendId(prism_h.PRISM_BACKEND_VOICE_OVER());
    /** Linux Speech Dispatcher backend. */
    public static final BackendId SPEECH_DISPATCHER = new BackendId(prism_h.PRISM_BACKEND_SPEECH_DISPATCHER());
    /** NVDA screen reader backend. */
    public static final BackendId NVDA = new BackendId(prism_h.PRISM_BACKEND_NVDA());
    /** JAWS screen reader backend. */
    public static final BackendId JAWS = new BackendId(prism_h.PRISM_BACKEND_JAWS());
    /** Windows OneCore speech synthesis backend. */
    public static final BackendId ONE_CORE = new BackendId(prism_h.PRISM_BACKEND_ONE_CORE());
    /** Linux Orca screen reader backend. */
    public static final BackendId ORCA = new BackendId(prism_h.PRISM_BACKEND_ORCA());
    /** Android Accessibility / TalkBack screen reader backend. */
    public static final BackendId ANDROID_SCREEN_READER = new BackendId(prism_h.PRISM_BACKEND_ANDROID_SCREEN_READER());
    /** Android TextToSpeech engine backend. */
    public static final BackendId ANDROID_TTS = new BackendId(prism_h.PRISM_BACKEND_ANDROID_TTS());
    /** Web Speech API synthesis backend. */
    public static final BackendId WEB_SPEECH = new BackendId(prism_h.PRISM_BACKEND_WEB_SPEECH());
    /** Windows UI Automation (UIA) notification backend. */
    public static final BackendId UIA = new BackendId(prism_h.PRISM_BACKEND_UIA());
    /** Zhengdu Screen Reader (ZDSR) backend. */
    public static final BackendId ZDSR = new BackendId(prism_h.PRISM_BACKEND_ZDSR());
    /** ZoomText screen magnifier and reader backend. */
    public static final BackendId ZOOM_TEXT = new BackendId(prism_h.PRISM_BACKEND_ZOOM_TEXT());
    /** BoyPCReader screen reader backend. */
    public static final BackendId BOY_PC_READER = new BackendId(prism_h.PRISM_BACKEND_BOY_PC_READER());
    /** PC-Talker screen reader backend. */
    public static final BackendId PC_TALKER = new BackendId(prism_h.PRISM_BACKEND_PC_TALKER());
    /** SenseReader screen reader backend. */
    public static final BackendId SENSE_READER = new BackendId(prism_h.PRISM_BACKEND_SENSE_READER());
    /** System Access screen reader backend. */
    public static final BackendId SYSTEM_ACCESS = new BackendId(prism_h.PRISM_BACKEND_SYSTEM_ACCESS());
    /** Window-Eyes screen reader backend. */
    public static final BackendId WINDOW_EYES = new BackendId(prism_h.PRISM_BACKEND_WINDOW_EYES());
    /** Spiel speech synthesis backend. */
    public static final BackendId SPIEL = new BackendId(prism_h.PRISM_BACKEND_SPIEL());
    /** Microsoft GDK speech synthesis backend. */
    public static final BackendId GDK_SPEECH = new BackendId(prism_h.PRISM_BACKEND_GDK_SPEECH());
    /** System clipboard backend. */
    public static final BackendId CLIPBOARD = new BackendId(prism_h.PRISM_BACKEND_CLIPBOARD());
    /** Silent no-speech backend that produces no output. */
    public static final BackendId NO_SPEECH = new BackendId(prism_h.PRISM_BACKEND_NO_SPEECH());

    private static final Map<Long, BackendId> KNOWN_BY_ID;
    private static final Map<Long, String> KNOWN_NAMES;
    private static final List<BackendId> KNOWN_VALUES;

    static {
        Map<Long, BackendId> ids = new LinkedHashMap<>();
        Map<Long, String> names = new LinkedHashMap<>();
        register(ids, names, "INVALID", INVALID);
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
     * Built-in identifiers return their canonical constant instance; custom or unknown
     * identifiers return a new {@link BackendId} preserving the raw 64-bit value.
     *
     * @param id 64-bit backend ID
     * @return {@link BackendId} representing {@code id}
     */
    public static BackendId of(long id) {
        BackendId known = KNOWN_BY_ID.get(id);
        return known != null ? known : new BackendId(id);
    }

    /**
     * Looks up a predefined built-in {@link BackendId} by its 64-bit native identifier.
     *
     * @param id 64-bit backend ID
     * @return optional containing the predefined {@link BackendId} if known
     */
    public static Optional<BackendId> fromKnownId(long id) {
        return Optional.ofNullable(KNOWN_BY_ID.get(id));
    }

    /**
     * Returns an unmodifiable list of all predefined built-in {@link BackendId} constants.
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
     *
     * @return {@code true} if predefined, {@code false} if custom or unknown
     */
    public boolean isKnown() {
        return KNOWN_BY_ID.containsKey(id);
    }

    /**
     * Gets the constant name if this identifier is a predefined built-in constant.
     *
     * @return optional constant name (e.g. {@code "NVDA"}), or empty for custom IDs
     */
    public Optional<String> knownName() {
        return Optional.ofNullable(KNOWN_NAMES.get(id));
    }

    @Override
    public String toString() {
        String name = KNOWN_NAMES.get(id);
        String hex = String.format("0x%016x", id);
        return name != null ? "BackendId[" + name + " (" + hex + ")]" : "BackendId[CUSTOM (" + hex + ")]";
    }
}
