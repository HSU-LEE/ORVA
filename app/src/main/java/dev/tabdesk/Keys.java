package dev.tabdesk;

import static android.view.KeyEvent.*;

import java.util.HashMap;
import java.util.Map;

/**
 * What the hardware keys mean: modifier keys can trade places, and every command has a shortcut the
 * person can change. Holds no Android objects, so all of it is unit tested.
 */
public final class Keys {
    public static final int META = 1, CTRL = 2, ALT = 4, SHIFT = 8;
    /** What a modifier key can be turned into. */
    public enum Role { SAME, META, CTRL, ALT, ESC, INPUT, NONE }
    /** The keys that can be changed, and the names under which the choice is stored. */
    public enum Mod { CAPS, CTRL, ALT, META }

    /** Everything a shortcut can do. {@code act} is the command for windows.sh; null = done by the app. */
    public enum Cmd {
        SEARCH(META, KEYCODE_SPACE, null), MENU(META | SHIFT, KEYCODE_SPACE, "menu"), CONTROL(META | SHIFT, KEYCODE_C, null),
        SWITCHER(META, KEYCODE_TAB, null), SAME_APP(META, KEYCODE_GRAVE, "same"), DESKTOP(META, KEYCODE_D, "desktop"),
        SNAP_LEFT(META, KEYCODE_DPAD_LEFT, "left"), SNAP_RIGHT(META, KEYCODE_DPAD_RIGHT, "right"), MAXIMIZE(META, KEYCODE_DPAD_UP, "max"), MINIMIZE(META, KEYCODE_M, "min"),
        HIDE(META, KEYCODE_H, "hide"), HIDE_OTHERS(META | ALT, KEYCODE_H, "others"), QUIT(META, KEYCODE_Q, "quit"), FORCE_QUIT(META | ALT, KEYCODE_ESCAPE, null),
        SPACE_NEXT(META | ALT, KEYCODE_DPAD_RIGHT, "space next"), SPACE_PREV(META | ALT, KEYCODE_DPAD_LEFT, "space prev"), SPACE_NEW(META | ALT, KEYCODE_N, "space new"),
        SEND_NEXT(META | ALT | SHIFT, KEYCODE_DPAD_RIGHT, "space send next"), SEND_PREV(META | ALT | SHIFT, KEYCODE_DPAD_LEFT, "space send prev"),
        COPY(META, KEYCODE_C, "copy"), PASTE(META, KEYCODE_V, null), CUT(META, KEYCODE_X, "cut"), UNDO(META, KEYCODE_Z, "undo"), REDO(META | SHIFT, KEYCODE_Z, "redo"),
        ALL(META, KEYCODE_A, "all"), SAVE(META, KEYCODE_S, "save"), FIND(META, KEYCODE_F, "find"), TAB(META, KEYCODE_T, "tab"), NEW(META, KEYCODE_N, "new"), CLOSE_TAB(META, KEYCODE_W, "closetab"),
        CLIPS(META | SHIFT, KEYCODE_V, null), EMOJI(META | CTRL, KEYCODE_SPACE, null), SHOT(META | SHIFT, KEYCODE_3, null), SHOT_AREA(META | SHIFT, KEYCODE_4, null), SHOT_WINDOW(META | SHIFT, KEYCODE_5, null),
        INPUT(0, 0, null), SETTINGS(META, KEYCODE_COMMA, null), HELP(META | SHIFT, KEYCODE_SLASH, null);
        public final int chord;
        public final String act;
        Cmd(int mods, int code, String act) { chord = Keys.chord(mods, code); this.act = act; }
    }

    static int chord(int mods, int code) { return code == 0 ? 0 : mods << 16 | code; }
    /** Shortcuts need a modifier, or must be a function key: otherwise ordinary typing would trigger them. */
    static boolean usable(int chord) {
        int m = chord >> 16, code = chord & 0xffff;
        if (code == 0 || role(code) != 0) return false;
        return (m & (META | CTRL | ALT)) != 0 || code >= KEYCODE_F1 && code <= KEYCODE_F12;
    }
    /** The bit of a modifier key, or 0. */
    static int role(int code) {
        switch (code) {
            case KEYCODE_META_LEFT: case KEYCODE_META_RIGHT: return META;
            case KEYCODE_CTRL_LEFT: case KEYCODE_CTRL_RIGHT: return CTRL;
            case KEYCODE_ALT_LEFT: case KEYCODE_ALT_RIGHT: return ALT;
            case KEYCODE_SHIFT_LEFT: case KEYCODE_SHIFT_RIGHT: return SHIFT;
            default: return 0;
        }
    }

    private final Role[] roles = new Role[Mod.values().length];
    private final Map<Integer, Cmd> byChord = new HashMap<>();
    private final Map<Cmd, Integer> chords = new java.util.EnumMap<>(Cmd.class);
    private final Map<Integer, Integer> down = new HashMap<>(); // physical modifier -> bit it stands for

    public Keys() { java.util.Arrays.fill(roles, Role.SAME); for (Cmd c : Cmd.values()) set(c, c.chord); }

    public void set(Mod m, Role r) { roles[m.ordinal()] = r; down.clear(); }
    /** Gives a command its shortcut, 0 for none, and returns the command that lost it, or null. */
    public Cmd set(Cmd c, int chord) {
        Integer old = chords.get(c);
        if (old != null && byChord.get(old) == c) byChord.remove(old);
        chords.put(c, chord);
        if (chord == 0) return null;
        Cmd loser = byChord.put(chord, c);
        if (loser == null || loser == c) return null;
        chords.put(loser, 0);
        return loser;
    }
    public int chordOf(Cmd c) { return chords.get(c); }
    /** The command of a key press, or null. */
    Cmd find(int mods, int code) {
        Cmd c = byChord.get(chord(mods, code));
        return c == null && code == KEYCODE_DPAD_DOWN && mods == META ? Cmd.MINIMIZE : c;
    }

    private static Mod mod(int code) {
        switch (code) {
            case KEYCODE_CAPS_LOCK: return Mod.CAPS;
            case KEYCODE_CTRL_LEFT: case KEYCODE_CTRL_RIGHT: return Mod.CTRL;
            case KEYCODE_ALT_LEFT: return Mod.ALT; // the right one belongs to the language
            case KEYCODE_META_LEFT: case KEYCODE_META_RIGHT: return Mod.META;
            default: return null;
        }
    }
    /** The key this one stands for; 0 if it was switched off. */
    int map(int code) {
        Mod m = mod(code);
        if (m == null) return code;
        switch (roles[m.ordinal()]) {
            case META: return KEYCODE_META_LEFT;
            case CTRL: return KEYCODE_CTRL_LEFT;
            case ALT: return KEYCODE_ALT_LEFT;
            case ESC: return KEYCODE_ESCAPE;
            case INPUT: return KEYCODE_LANGUAGE_SWITCH;
            case NONE: return 0;
            default: return code;
        }
    }
    /** Keeps track of what is held; call for every press and release with the physical key. */
    void track(int physical, boolean press) {
        if (!press) { down.remove(physical); return; }
        if (physical == KEYCODE_ALT_RIGHT) return; // Hangul or AltGr, not a modifier for shortcuts
        int bit = role(map(physical));
        if (bit != 0) down.put(physical, bit);
    }
    /**
     * The modifiers in effect. Android's own state is used only for keys that kept their meaning: it knows about
     * keys pressed before we were in front, but not about our changes.
     */
    int mods(boolean metaKey, boolean ctrl, boolean alt, boolean shift) {
        // A key we think is held but Android says is not: its release went somewhere else.
        down.keySet().removeIf(k -> { Mod x = mod(k); return x == Mod.META && !metaKey || x == Mod.CTRL && !ctrl || x == Mod.ALT && !alt || x == null && !shift; });
        int m = shift ? SHIFT : 0;
        for (int b : down.values()) m |= b;
        if (metaKey && roles[Mod.META.ordinal()] == Role.SAME) m |= META;
        if (ctrl && roles[Mod.CTRL.ordinal()] == Role.SAME) m |= CTRL;
        if (alt && roles[Mod.ALT.ordinal()] == Role.SAME) m |= ALT;
        return m;
    }
    boolean capsKept() { return roles[Mod.CAPS.ordinal()] == Role.SAME; }
    void release() { down.clear(); }

    /** "⌘ ⇧ 3" */
    public static String label(int chord) {
        if (chord == 0) return "";
        int m = chord >> 16, code = chord & 0xffff;
        StringBuilder b = new StringBuilder();
        if ((m & META) != 0) b.append("⌘ ");
        if ((m & CTRL) != 0) b.append("Ctrl ");
        if ((m & ALT) != 0) b.append("Alt ");
        if ((m & SHIFT) != 0) b.append("⇧ ");
        return b.append(name(code)).toString();
    }
    private static String name(int c) {
        if (c >= KEYCODE_A && c <= KEYCODE_Z) return String.valueOf((char) ('A' + c - KEYCODE_A));
        if (c >= KEYCODE_0 && c <= KEYCODE_9) return String.valueOf((char) ('0' + c - KEYCODE_0));
        if (c >= KEYCODE_F1 && c <= KEYCODE_F12) return "F" + (c - KEYCODE_F1 + 1);
        switch (c) {
            case KEYCODE_SPACE: return "Space"; case KEYCODE_TAB: return "Tab"; case KEYCODE_ESCAPE: return "Esc"; case KEYCODE_ENTER: return "Enter";
            case KEYCODE_DEL: return "⌫"; case KEYCODE_FORWARD_DEL: return "Del"; case KEYCODE_DPAD_LEFT: return "←"; case KEYCODE_DPAD_RIGHT: return "→";
            case KEYCODE_DPAD_UP: return "↑"; case KEYCODE_DPAD_DOWN: return "↓"; case KEYCODE_COMMA: return ","; case KEYCODE_PERIOD: return "."; case KEYCODE_SLASH: return "/";
            case KEYCODE_GRAVE: return "`"; case KEYCODE_MINUS: return "-"; case KEYCODE_EQUALS: return "="; case KEYCODE_SEMICOLON: return ";"; case KEYCODE_APOSTROPHE: return "'";
            case KEYCODE_LEFT_BRACKET: return "["; case KEYCODE_RIGHT_BRACKET: return "]"; case KEYCODE_BACKSLASH: return "\\"; case KEYCODE_MOVE_HOME: return "Home"; case KEYCODE_MOVE_END: return "End";
            case KEYCODE_PAGE_UP: return "PgUp"; case KEYCODE_PAGE_DOWN: return "PgDn"; case KEYCODE_SYSRQ: return "PrtSc"; case KEYCODE_INSERT: return "Ins";
            default: return keyCodeToString(c).replace("KEYCODE_", "");
        }
    }
    /** The Android key of a keysym typed on the screen, for shortcuts from the key row; 0 if there is none. */
    static int codeOf(int keysym) {
        if (keysym >= 'a' && keysym <= 'z') return KEYCODE_A + keysym - 'a';
        if (keysym >= 'A' && keysym <= 'Z') return KEYCODE_A + keysym - 'A';
        if (keysym >= '0' && keysym <= '9') return KEYCODE_0 + keysym - '0';
        switch (keysym) {
            case ' ': return KEYCODE_SPACE; case ',': return KEYCODE_COMMA; case '`': return KEYCODE_GRAVE; case '/': return KEYCODE_SLASH;
            case KeyMap.TAB: return KEYCODE_TAB; case KeyMap.ESCAPE: return KEYCODE_ESCAPE;
            case 0xff51: return KEYCODE_DPAD_LEFT; case 0xff52: return KEYCODE_DPAD_UP; case 0xff53: return KEYCODE_DPAD_RIGHT; case 0xff54: return KEYCODE_DPAD_DOWN;
            default: return 0;
        }
    }
}
