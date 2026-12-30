package dev.tabdesk;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.io.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;

/** Builds the real screens for different devices and languages; pictures go to build/screens for a look. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "ko-rKR-w1280dp-h800dp-land-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreensTest {
    private final Context app = RuntimeEnvironment.getApplication();
    private SharedPreferences p;
    @Before public void clean() { p = app.getSharedPreferences("ui", 0); p.edit().clear().putString("name", "Alex Kim").commit(); }

    private MainActivity open() {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        return c.get();
    }
    private static void shot(MainActivity a, String name) throws Exception {
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        View v = a.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        File f = new File("build/screens/" + name + ".png"); f.getParentFile().mkdirs();
        try (OutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }
    private static View find(View v, String text) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().equals(text)) return v;
        if (v instanceof ViewGroup) for (int i = ((ViewGroup) v).getChildCount() - 1; i >= 0; i--) { View r = find(((ViewGroup) v).getChildAt(i), text); if (r != null) return r; }
        return null;
    }
    private static void tap(MainActivity a, int text) { tap(a, a.getString(text)); }
    private static void tap(MainActivity a, String text) {
        View v = find(a.getWindow().getDecorView(), text);
        assertNotNull("no button " + text, v);
        while (!v.hasOnClickListeners()) v = (View) v.getParent();
        v.performClick();
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
    }
    private void wizard(String name) throws Exception {
        MainActivity a = open();
        shot(a, name + "-0");
        tap(a, R.string.s_start_now);
        for (int i = 1; i < 8; i++) { shot(a, name + "-" + i); tap(a, R.string.t_continue); }
        shot(a, name + "-done");
        assertTrue(p.getBoolean("setupDone", false));
        assertNotNull(find(a.getWindow().getDecorView(), a.getString(R.string.t_install)));
    }

    @Test public void setupOnTablet() throws Exception { wizard("tablet"); assertEquals("alex", new Prefs(app).login()); }
    @Test @Config(qualifiers = "ja-rJP-w411dp-h891dp-port-xhdpi") public void setupOnPhone() throws Exception { wizard("phone"); }
    @Test @Config(qualifiers = "de-rDE-w891dp-h411dp-land-xhdpi") public void setupOnPhoneSideways() throws Exception { p.edit().putInt("theme", 1).commit(); wizard("wide"); }
    @Test public void settingsAndGestures() throws Exception {
        p.edit().putBoolean("setupDone", true).putInt("theme", 2).commit();
        MainActivity a = open();
        shot(a, "start-dark");
        tap(a, R.string.t_settings); shot(a, "settings-dark");
        tap(a, R.string.t_customize_gestures); shot(a, "gestures");
        tap(a, R.string.t_close);
        assertNull(find(a.getWindow().getDecorView(), a.getString(R.string.t_customize_gestures)));
    }
    @Test @Config(qualifiers = "en-rUS-w1280dp-h800dp-land-hdpi") public void lightSettingsAndGuide() throws Exception {
        p.edit().putBoolean("setupDone", true).putInt("theme", 1).putInt("accent", 4).commit();
        MainActivity a = open();
        tap(a, R.string.t_settings); shot(a, "settings-light");
        tap(a, R.string.t_learn_the_gestures); shot(a, "guide");
    }
    @Test public void windowSwitcher() throws Exception {
        p.edit().putBoolean("setupDone", true).putInt("theme", 2).commit();
        MainActivity a = open();
        a.onGesture(dev.tabdesk.gesture.GestureEngine.Action.SWITCHER);
        a.onWindows(Arrays.asList(dev.tabdesk.linux.Win.parse("1|0|0|1000|700|0|Claude|Claude"), dev.tabdesk.linux.Win.parse("2|100|50|900|800|0|Code|main.py - ORVA"), dev.tabdesk.linux.Win.parse("3|0|0|700|900|1|Xfce4-terminal|~/projects | a")));
        shot(a, "switcher");
        assertNotNull(find(a.getWindow().getDecorView(), "VS Code"));
        a.onBackPressed(); ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertNull(find(a.getWindow().getDecorView(), "VS Code"));
    }
    /** The toolbar only shows over a running desktop, so draw it on its own. */
    @Test public void toolbar() throws Exception {
        p.edit().putBoolean("setupDone", true).putInt("theme", 2).commit();
        MainActivity a = open();
        java.lang.reflect.Field f = MainActivity.class.getDeclaredField("bar"), g = MainActivity.class.getDeclaredField("tools"), h = MainActivity.class.getDeclaredField("page");
        for (java.lang.reflect.Field x : new java.lang.reflect.Field[]{f, g, h}) x.setAccessible(true);
        ((View) f.get(a)).setVisibility(View.VISIBLE); ((View) f.get(a)).setAlpha(1); ((View) g.get(a)).setVisibility(View.VISIBLE); ((View) h.get(a)).setVisibility(View.GONE);
        shot(a, "toolbar");
        assertTrue(((View) f.get(a)).getWidth() <= a.getWindow().getDecorView().getWidth());
    }
    /** Setup shown a second time must be visible, and survive the restart that a theme or language choice causes. */
    @Test public void setupAgain() throws Exception {
        wizard("again");
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup();
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        MainActivity a = c.get();
        for (int round = 0; round < 2; round++) {
            tap(a, R.string.t_settings); tap(a, R.string.s_setup_again);
            View start = find(a.getWindow().getDecorView(), a.getString(R.string.s_start_now));
            assertNotNull(start);
            for (View v = start; v.getParent() instanceof View; v = (View) v.getParent()) assertEquals(1f, v.getAlpha(), 0.01f);
            if (round == 0) for (int i = 0; i < 8; i++) tap(a, i == 0 ? R.string.s_start_now : R.string.t_continue);
        }
        c.recreate(); ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertNotNull(find(c.get().getWindow().getDecorView(), c.get().getString(R.string.s_start_now)));
    }
    @Test @Config(qualifiers = "ko-rKR-w411dp-h891dp-port-xhdpi") public void narrowPages() throws Exception {
        p.edit().putBoolean("setupDone", true).putInt("theme", 2).commit();
        MainActivity a = open();
        tap(a, R.string.t_settings); shot(a, "narrow-settings");
        View close = find(a.getWindow().getDecorView(), a.getString(R.string.t_close)); int[] at = new int[2]; close.getLocationInWindow(at);
        assertTrue(at[0] >= 0 && at[0] + close.getWidth() <= a.getWindow().getDecorView().getWidth());
        View accent = find(a.getWindow().getDecorView(), a.getString(R.string.t_accent_color)); assertEquals(1, ((TextView) accent).getLineCount());
        tap(a, R.string.t_customize_gestures);
        a.onWindowFocusChanged(true); // what closing a dialog does
        assertNotNull("thrown back to the first page", find(a.getWindow().getDecorView(), a.getString(R.string.t_three_fingers)));
        tap(a, R.string.t_close);
        java.lang.reflect.Method m = MainActivity.class.getDeclaredMethod("openDrawer"); m.setAccessible(true); m.invoke(a); shot(a, "narrow-drawer");
        close = find(a.getWindow().getDecorView(), a.getString(R.string.t_close)); close.getLocationInWindow(at);
        assertTrue(at[0] + close.getWidth() <= a.getWindow().getDecorView().getWidth());
    }
    @Test public void oldScreenDoesNotSilenceTheNewOne() {
        dev.tabdesk.linux.LinuxService.Observer x = open(), y = open();
        dev.tabdesk.linux.LinuxService.observe(y); dev.tabdesk.linux.LinuxService.unobserve(x);
        assertNotNull(org.robolectric.util.ReflectionHelpers.getStaticField(dev.tabdesk.linux.LinuxService.class, "observer"));
    }
    @Test public void everyState() throws Exception {
        p.edit().putBoolean("setupDone", true).putInt("theme", 2).commit();
        MainActivity a = open();
        dev.tabdesk.linux.LinuxService.State[] all = dev.tabdesk.linux.LinuxService.State.values();
        for (dev.tabdesk.linux.LinuxService.State s : all) {
            a.onLinux(s, 4, 9, s == dev.tabdesk.linux.LinuxService.State.OFF ? "" : s == dev.tabdesk.linux.LinuxService.State.FAILED ? a.getString(R.string.t_no_internet_connection_turn_on_wi) : a.getString(R.string.step_desktop));
            shot(a, "state-" + s.name().toLowerCase(Locale.ROOT));
        }
        a.onLinux(dev.tabdesk.linux.LinuxService.State.OFF, 0, 0, "killed"); shot(a, "state-killed");
        a.run(Keys.Cmd.HELP); shot(a, "shortcuts");
    }
    @Test public void tools() throws Exception {
        p.edit().putBoolean("setupDone", true).putInt("theme", 2).putString("snippets", ";mail\tme@example.com\n;hi\tHello\\nthere\n").commit();
        MainActivity a = open();
        dev.tabdesk.linux.LinuxService.NOTICES.clear();
        dev.tabdesk.linux.LinuxService.NOTICES.add(new dev.tabdesk.ui.PanelView.Notice("Claude", "작업이 끝났습니다", 1767000000000L));
        a.run(Keys.Cmd.CONTROL); shot(a, "panel"); a.onBackPressed();
        a.run(Keys.Cmd.SEARCH);
        android.widget.EditText f = field(a.root); f.setText("(12+30)*2"); shot(a, "search-sum"); f.setText("캡처"); shot(a, "search"); a.onBackPressed();
        Tools.remember("git commit -m \"first\""); Tools.remember("https://debian.org"); a.run(Keys.Cmd.CLIPS); shot(a, "clips"); a.onBackPressed();
        a.run(Keys.Cmd.EMOJI); shot(a, "emoji"); a.onBackPressed();
        assertFalse(a.isFinishing());
        KeyboardPages k = new KeyboardPages(a, new Prefs(a), (dev.tabdesk.ui.SettingsView) get(a, "settings"));
        a.openFromDesktop(); shot(a, "settings"); k.main(); shot(a, "keyboard"); k.snippets(); shot(a, "snippets");
        dev.tabdesk.ui.SwitcherView w = (dev.tabdesk.ui.SwitcherView) get(a, "switcher"); a.onBackPressed(); a.onBackPressed(); a.onBackPressed();
        Tools over = (Tools) get(a, "over"); over.strip.setVisibility(android.view.View.VISIBLE); over.strip.bringToFront(); a.arm(DesktopView.S_CTRL); shot(a, "strip"); over.strip.setVisibility(android.view.View.GONE);
        a.run(Keys.Cmd.SWITCHER); a.onSpaces(1, 3); a.onWindows(new java.util.ArrayList<>()); shot(a, "spaces");
    }
    @Test @Config(qualifiers = "ko-rKR-w1318dp-h824dp-land-340dpi") public void edges() throws Exception {
        p.edit().putBoolean("setupDone", true).putInt("theme", 2).commit();
        MainActivity a = open(); a.openFromDesktop();
        android.view.View v = (android.view.View) get(a, "settings"); v.setPadding(0, 72, 0, 96);
        ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        android.widget.ScrollView sv = (android.widget.ScrollView) get(v, "sv"); sv.scrollTo(0, 900); shot(a, "edges");
        sv.fullScroll(android.view.View.FOCUS_DOWN); shot(a, "edges-end");
    }
    @Test public void oddWordsFromProgramsDoNoHarm() throws Exception {
        p.edit().putBoolean("setupDone", true).commit(); MainActivity a = open();
        for (String t : new String[]{" ", "", "!", "! ", "!space", "!space x y", "!space 2", "!space 2 3", "!create", "!restore", "!inserted", "!backupfail", "!nowindow", "plain"}) { a.onHint(t); a.say(t); }
        Tools.remember("x"); a.onDesktopClipboard("from the desktop"); assertEquals("from the desktop", Clip.android);
    }
    private static Object get(Object o, String name) throws Exception { java.lang.reflect.Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o); }
    private static android.widget.EditText field(android.view.ViewGroup g) {
        for (int i = g.getChildCount() - 1; i >= 0; i--) {
            android.view.View v = g.getChildAt(i);
            if (v.getVisibility() != android.view.View.VISIBLE) continue;
            if (v instanceof android.widget.EditText) return (android.widget.EditText) v;
            if (v instanceof android.view.ViewGroup) { android.widget.EditText e = field((android.view.ViewGroup) v); if (e != null) return e; }
        }
        return null;
    }
    private void opensEverything() throws Exception {
        p.edit().putBoolean("setupDone", true).commit();
        MainActivity a = open();
        tap(a, R.string.t_settings); tap(a, R.string.t_customize_gestures); tap(a, R.string.t_close);
        tap(a, R.string.t_settings); tap(a, R.string.t_learn_the_gestures); a.onBackPressed();
        a.onConfigurationChanged(a.getResources().getConfiguration());
    }
    @Test @Config(sdk = 29) public void oldestAndroid() throws Exception { opensEverything(); }
    @Test @Config(sdk = 35) public void newestAndroid() throws Exception { opensEverything(); }
    @Test public void remappedGesture() {
        Prefs s = new Prefs(app);
        assertEquals(dev.tabdesk.gesture.GestureEngine.Action.COPY, s.mapped(dev.tabdesk.gesture.GestureEngine.Action.COPY));
        s.set("g_COPY", "SWITCHER"); assertEquals(dev.tabdesk.gesture.GestureEngine.Action.SWITCHER, s.mapped(dev.tabdesk.gesture.GestureEngine.Action.COPY));
        s.set("g_COPY", ""); assertNull(s.mapped(dev.tabdesk.gesture.GestureEngine.Action.COPY));
    }
    @Test public void localeNames() {
        assertEquals("ko_KR", Prefs.posix(Locale.KOREA)); assertEquals("ja_JP", Prefs.posix(Locale.JAPANESE)); assertEquals("pt_BR", Prefs.posix(Locale.forLanguageTag("pt-BR")));
        assertEquals("zh_CN", Prefs.posix(Locale.forLanguageTag("zh-Hans-CN"))); assertEquals("en_US", Prefs.posix(Locale.ENGLISH)); assertEquals("en_US", Prefs.posix(new Locale("eo")));
    }
}
