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
