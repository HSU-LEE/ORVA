package dev.tabdesk;

import static android.view.KeyEvent.*;

import android.util.SparseIntArray;

/** Android key codes and characters to X11 keysyms. */
final class KeyMap {
    static final int BACKSPACE = 0xff08, RETURN = 0xff0d, ESCAPE = 0xff1b, TAB = 0xff09, HANGUL = 0xff31,
            CTRL = 0xffe3, ALT = 0xffe9, SHIFT = 0xffe1;
    private static final SparseIntArray M = new SparseIntArray();
    static {
        int[][] t = {
                {KEYCODE_DEL, BACKSPACE}, {KEYCODE_FORWARD_DEL, 0xffff}, {KEYCODE_ENTER, RETURN}, {KEYCODE_NUMPAD_ENTER, 0xff8d},
                {KEYCODE_ESCAPE, ESCAPE}, {KEYCODE_TAB, TAB}, {KEYCODE_INSERT, 0xff63}, {KEYCODE_MOVE_HOME, 0xff50}, {KEYCODE_MOVE_END, 0xff57},
                {KEYCODE_PAGE_UP, 0xff55}, {KEYCODE_PAGE_DOWN, 0xff56}, {KEYCODE_DPAD_LEFT, 0xff51}, {KEYCODE_DPAD_UP, 0xff52},
                {KEYCODE_DPAD_RIGHT, 0xff53}, {KEYCODE_DPAD_DOWN, 0xff54}, {KEYCODE_SHIFT_LEFT, SHIFT}, {KEYCODE_SHIFT_RIGHT, 0xffe2},
                {KEYCODE_CTRL_LEFT, CTRL}, {KEYCODE_CTRL_RIGHT, 0xffe4}, {KEYCODE_ALT_LEFT, ALT}, {KEYCODE_ALT_RIGHT, HANGUL},
                {KEYCODE_META_LEFT, 0xffeb}, {KEYCODE_META_RIGHT, 0xffec}, {KEYCODE_KANA, HANGUL}, {KEYCODE_LANGUAGE_SWITCH, HANGUL},
                {KEYCODE_EISU, 0xff34}, {KEYCODE_MENU, 0xff67}, {KEYCODE_SYSRQ, 0xff61}, {KEYCODE_BREAK, 0xff13}, {KEYCODE_SPACE, 0x20}};
        for (int[] p : t) M.put(p[0], p[1]);
        for (int i = 0; i < 12; i++) M.put(KEYCODE_F1 + i, 0xffbe + i);
    }
    private KeyMap() { }

    static int special(int keyCode) { return M.get(keyCode, 0); }
    /**
     * What command (Meta) plus a key means, as an action of windows.sh or the app. The same letters
     * work in every program, terminal included, where Ctrl+C would stop what is running.
     */
    static String command(int code, boolean shift) {
        switch (code) {
            case KEYCODE_C: return "copy";
            case KEYCODE_V: return "paste";
            case KEYCODE_X: return "cut";
            case KEYCODE_Z: return shift ? "redo" : "undo";
            case KEYCODE_A: return "all";
            case KEYCODE_S: return "save";
            case KEYCODE_F: return "find";
            case KEYCODE_T: return "tab";
            case KEYCODE_N: return "new";
            case KEYCODE_W: return "closetab";
            case KEYCODE_Q: return "quit";
            case KEYCODE_M: return "min";
            case KEYCODE_D: return "desktop";
            case KEYCODE_SPACE: return "menu";
            case KEYCODE_TAB: return "SWITCHER";
            case KEYCODE_COMMA: return "SETTINGS";
            case KEYCODE_DPAD_LEFT: return "left";
            case KEYCODE_DPAD_RIGHT: return "right";
            case KEYCODE_DPAD_UP: return "max";
            case KEYCODE_DPAD_DOWN: return "min";
            default: return null;
        }
    }
    static int fromChar(int cp) {
        if (cp == '\n') return RETURN;
        if (cp == '\t') return TAB;
        if (cp == '\b') return BACKSPACE;
        return cp < 0x100 ? cp : 0x01000000 | cp;
    }
}
