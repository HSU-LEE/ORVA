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
                {KEYCODE_KANA, HANGUL}, {KEYCODE_LANGUAGE_SWITCH, HANGUL}, {KEYCODE_ZENKAKU_HANKAKU, HANGUL},
                {KEYCODE_HENKAN, 0xff23}, {KEYCODE_MUHENKAN, 0xff22}, {KEYCODE_KATAKANA_HIRAGANA, 0xff27},
                {KEYCODE_EISU, 0xff34}, {KEYCODE_MENU, 0xff67}, {KEYCODE_SYSRQ, 0xff61}, {KEYCODE_BREAK, 0xff13}, {KEYCODE_SPACE, 0x20}};
        for (int[] p : t) M.put(p[0], p[1]);
        for (int i = 0; i < 12; i++) M.put(KEYCODE_F1 + i, 0xffbe + i);
    }
    private KeyMap() { }

    static int special(int keyCode) { return M.get(keyCode, 0); }
    static int fromChar(int cp) {
        if (cp == '\n') return RETURN;
        if (cp == '\t') return TAB;
        if (cp == '\b') return BACKSPACE;
        return cp < 0x100 ? cp : 0x01000000 | cp;
    }
}
