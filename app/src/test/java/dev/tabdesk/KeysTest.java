package dev.tabdesk;
import static android.view.KeyEvent.*;
import static org.junit.Assert.*;
import dev.tabdesk.Keys.*;
import org.junit.Test;
public class KeysTest {
    private final Keys k = new Keys();
    @Test public void noTwoDefaultsShareAShortcut() {
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (Cmd c : Cmd.values()) if (c.chord != 0) { assertTrue(c.name(), seen.add(c.chord)); assertTrue(c.name(), Keys.usable(c.chord)); assertEquals(c, k.find(c.chord >> 16, c.chord & 0xffff)); }
    }
    @Test public void shiftMakesAnotherShortcut() {
        assertEquals(Cmd.PASTE, k.find(Keys.META, KEYCODE_V)); assertEquals(Cmd.CLIPS, k.find(Keys.META | Keys.SHIFT, KEYCODE_V)); assertNull(k.find(Keys.CTRL, KEYCODE_V));
        assertEquals(Cmd.MINIMIZE, k.find(Keys.META, KEYCODE_DPAD_DOWN));
    }
    @Test public void takingAShortcutFreesIt() {
        assertEquals(Cmd.COPY, k.set(Cmd.HIDE, Cmd.COPY.chord));
        assertEquals(0, k.chordOf(Cmd.COPY)); assertEquals(Cmd.HIDE, k.find(Keys.META, KEYCODE_C)); assertNull(k.find(Keys.META, KEYCODE_H));
        k.set(Cmd.HIDE, 0); assertNull(k.find(Keys.META, KEYCODE_C));
    }
    @Test public void typingIsNeverAShortcut() {
        assertFalse(Keys.usable(Keys.chord(0, KEYCODE_A))); assertFalse(Keys.usable(Keys.chord(Keys.SHIFT, KEYCODE_A))); assertFalse(Keys.usable(Keys.chord(Keys.CTRL, KEYCODE_SHIFT_LEFT)));
        assertTrue(Keys.usable(Keys.chord(0, KEYCODE_F5))); assertTrue(Keys.usable(Keys.chord(Keys.CTRL, KEYCODE_SPACE)));
    }
    @Test public void capsAsCommandAndCommandAsControl() {
        k.set(Mod.CAPS, Role.META); k.set(Mod.META, Role.CTRL);
        assertEquals(KEYCODE_META_LEFT, k.map(KEYCODE_CAPS_LOCK)); assertEquals(KEYCODE_CTRL_LEFT, k.map(KEYCODE_META_RIGHT)); assertFalse(k.capsKept());
        k.track(KEYCODE_CAPS_LOCK, true); assertEquals(Keys.META, k.mods(false, false, false, false));
        k.track(KEYCODE_CAPS_LOCK, false); k.track(KEYCODE_META_LEFT, true);
        assertEquals("Android still says command", Keys.CTRL, k.mods(true, false, false, false));
        k.release(); assertEquals(0, k.mods(true, false, false, false));
    }
    @Test public void capsAsLanguageKeyAndOff() {
        k.set(Mod.CAPS, Role.INPUT); assertEquals(KEYCODE_LANGUAGE_SWITCH, k.map(KEYCODE_CAPS_LOCK)); k.track(KEYCODE_CAPS_LOCK, true); assertEquals(0, k.mods(false, false, false, false));
        k.set(Mod.CAPS, Role.NONE); assertEquals(0, k.map(KEYCODE_CAPS_LOCK)); assertEquals(KEYCODE_A, k.map(KEYCODE_A));
    }
    @Test public void labels() { assertEquals("⌘ ⇧ 3", Keys.label(Cmd.SHOT.chord)); assertEquals("", Keys.label(0)); assertEquals("⌘ Alt →", Keys.label(Cmd.SPACE_NEXT.chord)); }

    @Test public void snippets() {
        Snippets s = new Snippets(); s.load(";a\tHello\\nWorld\nomw\ton my way\n");
        assertNull(s.typed(';')); assertNull(s.typed('a')); assertEquals("Hello\nWorld", s.typed(' ')); assertEquals(2, s.take());
        for (char c : "xomw".toCharArray()) s.typed(c); assertNull(s.typed(' '));
        for (char c : "omx".toCharArray()) s.typed(c); s.backspace(); s.typed('w'); assertEquals("on my way", s.typed(' '));
        s.forget(); assertNull(s.typed(' '));
        s.all().put("p", "C:\\new"); Snippets t = new Snippets(); String saved = s.save(); t.load(saved); assertEquals(saved, t.save());
        assertFalse(Snippets.valid("a b")); assertFalse(Snippets.valid("a")); assertTrue(Snippets.valid(";주소"));
    }
    @Test public void calculator() {
        String[][] ok = {{"1+2*3", "7"}, {"(1+2)*3", "9"}, {"2^10", "1024"}, {"1,000×3", "3000"}, {"10/4", "2.5"}, {"-3+5", "2"}, {"200*15%", "30"}, {"17%5", "2"}, {"0.1+0.2", "0.3"}, {"2^-1", "0.5"}, {"12 ÷ 4 =", "3"}};
        for (String[] x : ok) assertEquals(x[0], x[1], Calc.of(x[0]));
        for (String x : new String[]{"", "42", "abc", "1/0", "1+", "(1+2", "2024-", "1..2+1", "a+1", "*3"}) assertNull(x, Calc.of(x));
    }
}
