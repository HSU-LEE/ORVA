package dev.tabdesk;
import static android.view.KeyEvent.*;
import static org.junit.Assert.*;
import android.os.Looper;
import android.view.*;
import dev.tabdesk.gesture.GestureEngine;
import dev.tabdesk.rfb.RfbClient;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
/** Real key events into the desktop view; what reaches the desktop is written down as +keysym and -keysym. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 34)
public class TypingTest {
    private final List<String> sent = new ArrayList<>(), did = new ArrayList<>();
    private DesktopView v;
    @Before public void setUp() throws Exception {
        v = new DesktopView(RuntimeEnvironment.getApplication());
        RfbClient c = new RfbClient(new ByteArrayInputStream(new byte[0]), new ByteArrayOutputStream(), () -> { }, null) {
            @Override public void key(int k, boolean down) { sent.add((down ? "+" : "-") + (k > 32 && k < 127 ? String.valueOf((char) k) : Integer.toHexString(k))); }
        };
        java.lang.reflect.Field f = DesktopView.class.getDeclaredField("rfb"); f.setAccessible(true); f.set(v, c);
        v.setHost(new DesktopView.Host() {
            public void onConnected() { } public void onPainted() { } public void onDisconnected() { } public void onDesktopClipboard(String t) { } public void onGesture(GestureEngine.Action a) { }
            public void onModsUsed() { } public void onZoomChanged() { } public void onCorner(int i) { }
            public void onCommand(Keys.Cmd c) { did.add(c.name()); } public void onExpand(String t, int n) { did.add(n + ">" + t); }
        });
    }
    private long t;
    private void key(int action, int code, int meta, int repeat) { t += 10; v.handleKey(new KeyEvent(t, t, action, code, repeat, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)); }
    private void down(int code, int meta) { key(ACTION_DOWN, code, meta, 0); }
    private void up(int code, int meta) { key(ACTION_UP, code, meta, 0); }
    private void press(int code, int meta) { down(code, meta); up(code, meta); }
    private String out() { String s = String.join(" ", sent); sent.clear(); return s; }
    private String acts() { String s = String.join(" ", did); did.clear(); return s; }
    private static final int M = META_META_ON | META_META_LEFT_ON, C = META_CTRL_ON | META_CTRL_LEFT_ON, A = META_ALT_ON | META_ALT_LEFT_ON, S = META_SHIFT_ON | META_SHIFT_LEFT_ON;

    @Test public void plainKeys() { press(KEYCODE_A, 0); press(KEYCODE_A, S); assertEquals("+a -a +A -A", out()); }
    @Test public void commandIsOursAndNeverReachesTheDesktop() {
        down(KEYCODE_META_LEFT, M); press(KEYCODE_C, M); press(KEYCODE_3, M | S); up(KEYCODE_META_LEFT, 0);
        assertEquals("", out()); assertEquals("COPY SHOT", acts());
    }
    @Test public void unknownCommandsBecomeControl() { down(KEYCODE_META_LEFT, M); press(KEYCODE_P, M); up(KEYCODE_META_LEFT, 0); assertEquals("+ffe3 +p -p -ffe3", out()); assertEquals("", acts()); }
    @Test public void heldModifiersAreLetGoBeforeACommand() {
        down(KEYCODE_META_LEFT, M); down(KEYCODE_ALT_LEFT, M | A); down(KEYCODE_DPAD_RIGHT, M | A);
        assertEquals("+ffe9 -ffe9", out()); assertEquals("SPACE_NEXT", acts());
        up(KEYCODE_ALT_LEFT, M); assertEquals("", out());
    }
    @Test public void capsSwitchesTheLanguageWithoutCapitals() {
        v.keys.set(Keys.Mod.CAPS, Keys.Role.INPUT); press(KEYCODE_CAPS_LOCK, META_CAPS_LOCK_ON); press(KEYCODE_A, META_CAPS_LOCK_ON);
        assertEquals("+ff31 -ff31 +a -a", out());
        v.keys.set(Keys.Mod.CAPS, Keys.Role.CTRL); down(KEYCODE_CAPS_LOCK, META_CAPS_LOCK_ON); press(KEYCODE_C, META_CAPS_LOCK_ON); up(KEYCODE_CAPS_LOCK, 0);
        assertEquals("+ffe3 +c -c -ffe3", out());
    }
    @Test public void altCanBeTheCommandKey() { v.keys.set(Keys.Mod.ALT, Keys.Role.META); down(KEYCODE_ALT_LEFT, A); press(KEYCODE_V, A); up(KEYCODE_ALT_LEFT, 0); assertEquals("", out()); assertEquals("PASTE", acts()); }
    @Test public void aChosenControlShortcut() { v.keys.set(Keys.Cmd.INPUT, Keys.chord(Keys.CTRL, KEYCODE_SPACE)); down(KEYCODE_CTRL_LEFT, C); press(KEYCODE_SPACE, C); assertEquals("INPUT", acts()); assertEquals("+ffe3 -ffe3", out()); }
    @Test public void holdingRepeatsAtOurSpeedOnly() {
        v.repeatDelay = 400; v.repeatEvery = 50; down(KEYCODE_DEL, 0); for (int i = 1; i < 20; i++) key(ACTION_DOWN, KEYCODE_DEL, 0, i);
        assertEquals("+ff08", out());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(620, TimeUnit.MILLISECONDS); assertEquals(5, sent.size()); out();
        up(KEYCODE_DEL, 0); Shadows.shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS); assertEquals("-ff08", out());
    }
    @Test public void losingTheWindowStopsTheRepeat() { down(KEYCODE_X, 0); v.releaseAll(); Shadows.shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS); assertEquals("+x -x", out()); }
    @Test public void shortForms() {
        v.snippets.load("omw\ton my way"); for (int k : new int[]{KEYCODE_O, KEYCODE_M, KEYCODE_W}) press(k, 0); out(); press(KEYCODE_SPACE, 0);
        assertEquals("the space waits", "", out().replace("-20", "").trim()); assertEquals("3>on my way", acts());
        for (int k : new int[]{KEYCODE_O, KEYCODE_M, KEYCODE_DPAD_LEFT, KEYCODE_W, KEYCODE_SPACE}) press(k, 0); assertEquals("", acts());
    }
    @Test public void armedKeysFromTheScreen() {
        v.stickyMods = DesktopView.S_CTRL | DesktopView.S_SHIFT; v.tap('p'); assertEquals("+ffe3 +ffe1 +p -p -ffe1 -ffe3", out());
        v.stickyMods = DesktopView.S_META; v.tap('c'); assertEquals("COPY", acts()); assertEquals("", out()); v.stickyMods = DesktopView.S_META; v.tap('p'); assertEquals("+ffe3 +p -p -ffe3", out()); assertEquals(0, v.stickyMods);
    }
    private void elsewhere(int action, int code, int meta) { t += 10; v.watch(new KeyEvent(t, t, action, code, 0, meta)); }
    @Test public void keysLetGoOverAPageAreNotStuck() {
        down(KEYCODE_META_LEFT, M); down(KEYCODE_SHIFT_LEFT, M | S); down(KEYCODE_C, M | S); assertEquals("CONTROL", acts());
        elsewhere(ACTION_UP, KEYCODE_C, M | S); elsewhere(ACTION_UP, KEYCODE_SHIFT_LEFT, M); elsewhere(ACTION_UP, KEYCODE_META_LEFT, 0); out();
        press(KEYCODE_ESCAPE, 0); assertEquals("+ff1b -ff1b", out()); assertEquals("", acts());
    }
    @Test public void aReleaseNobodySawIsNoticedToo() {
        v.keys.set(Keys.Mod.CTRL, Keys.Role.META); down(KEYCODE_CTRL_LEFT, C); press(KEYCODE_A, 0); assertEquals("+a -a", out()); assertEquals("", acts());
        v.keys.set(Keys.Mod.CTRL, Keys.Role.SAME); down(KEYCODE_META_LEFT, M); press(KEYCODE_A, 0); assertEquals("+a -a", out());
    }
    @Test public void repeatsOfAKeyPressedElsewhereAreIgnored() { for (int i = 1; i < 9; i++) key(ACTION_DOWN, KEYCODE_ESCAPE, 0, i); assertEquals("", out()); }
    @Test public void aPassedOnCommandRepeats() { down(KEYCODE_META_LEFT, M); down(KEYCODE_J, M); key(ACTION_DOWN, KEYCODE_J, M, 1); assertEquals("+ffe3 +j -j -ffe3 +ffe3 +j -j -ffe3", out()); }
    @Test public void keysWaitWhileAShortFormIsReplaced() {
        v.pause(); press(KEYCODE_H, 0); press(KEYCODE_I, 0); assertEquals("", out()); v.tapNow(KeyMap.BACKSPACE); assertEquals("+ff08 -ff08", out());
        v.resume(); assertEquals("+h -h +i -i", out()); press(KEYCODE_A, 0); assertEquals("+a -a", out());
    }
    @Test public void releasingTheCommandKeyFirstTypesNothing() { down(KEYCODE_META_LEFT, M); down(KEYCODE_P, M); up(KEYCODE_META_LEFT, 0); out(); key(ACTION_DOWN, KEYCODE_P, 0, 1); key(ACTION_DOWN, KEYCODE_P, 0, 2); assertEquals("", out()); }
    @Test public void clipboards() {
        Clip.reset(); v.sendClipboard("one"); assertTrue(Clip.ours); assertEquals("one", Clip.desktop);
        Clip.picture = "/x.png"; v.sendClipboard("two"); assertNull("text replaces a picture", Clip.picture); Clip.reset(); assertNull(Clip.desktop);
    }
    @Test public void aHeldShortcutDoesNotTypeIntoWhatItOpened() {
        down(KEYCODE_META_LEFT, M); down(KEYCODE_SPACE, M); assertEquals("SEARCH", acts());
        assertTrue(v.leftover(new KeyEvent(1, 2, ACTION_DOWN, KEYCODE_SPACE, 1))); assertFalse(v.leftover(new KeyEvent(1, 2, ACTION_DOWN, KEYCODE_A, 0)));
        assertTrue(v.leftover(new KeyEvent(1, 3, ACTION_UP, KEYCODE_SPACE, 0))); assertFalse("a new space is typed", v.leftover(new KeyEvent(4, 4, ACTION_DOWN, KEYCODE_SPACE, 0)));
    }
}
