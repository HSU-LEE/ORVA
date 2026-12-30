package dev.tabdesk;
import static org.junit.Assert.*;
import android.content.*;
import android.graphics.Rect;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowLooper;

/** Opens every page in many window sizes, text sizes and languages, and looks for text or controls that are cut off. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 34) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ClippingTest {
    private final Context app = RuntimeEnvironment.getApplication();
    private final Set<String> bad = new TreeSet<>();
    private String where;

    private static String name(View v) { return v instanceof TextView ? "\"" + ((TextView) v).getText() + "\"" : v.getContentDescription() != null ? "[" + v.getContentDescription() + "]" : v.getClass().getSimpleName(); }
    /** sx, sy: an ancestor scrolls that way, so leaving the window is fine. */
    private void look(View v, Rect room, boolean sx, boolean sy) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() == 0) return;
        int[] at = new int[2]; v.getLocationInWindow(at);
        boolean content = v instanceof TextView && ((TextView) v).length() > 0 || v.hasOnClickListeners() && v.isClickable() && !(v instanceof FrameLayout);
        if (content) {
            if (!sx && (at[0] < room.left - 1 || at[0] + v.getWidth() > room.right + 1)) bad.add(where + ": " + name(v) + " leaves sideways");
            if (!sy && (at[1] < room.top - 1 || at[1] + v.getHeight() > room.bottom + 1)) bad.add(where + ": " + name(v) + " leaves above or below");
            if (v.getWidth() == 0 || v.getHeight() == 0) bad.add(where + ": " + name(v) + " has no room");
        }
        if (v instanceof TextView && !(v instanceof EditText)) {
            TextView t = (TextView) v; android.text.Layout l = t.getLayout();
            if (l != null && t.length() > 0) {
                boolean short_ = t.getEllipsize() != null;
                if (!short_ && l.getHeight() > t.getHeight() - t.getCompoundPaddingTop() - t.getCompoundPaddingBottom() + 1) bad.add(where + ": " + name(t) + " is cut in height");
                float w = 0; for (int i = 0; i < l.getLineCount(); i++) w = Math.max(w, l.getLineMax(i));
                if (!short_ && w > t.getWidth() - t.getCompoundPaddingLeft() - t.getCompoundPaddingRight() + 1.5f) bad.add(where + ": " + name(t) + " is cut in width");
                // One letter per line means the neighbour took all the room.
                if (l.getLineCount() > 3 && t.length() / l.getLineCount() < 4) bad.add(where + ": " + name(t) + " is squeezed");
            }
        }
        if (v instanceof ViewGroup) {
            boolean x = sx || v instanceof HorizontalScrollView, y = sy || v instanceof ScrollView || v instanceof AbsListView;
            Rect r = room;
            if (v instanceof ScrollView || v instanceof HorizontalScrollView) { r = new Rect(room); }
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) look(((ViewGroup) v).getChildAt(i), r, x, y);
        }
    }
    private MainActivity a;
    private void check(String page) {
        ShadowLooper.idleMainLooper(1500, java.util.concurrent.TimeUnit.MILLISECONDS);
        String base = where; where = base + " " + page;
        View top = a.getWindow().getDecorView();
        // Only the page in front counts; whatever lies under it is covered.
        View front = a.root;
        for (int i = 0; i < a.root.getChildCount(); i++) { View c = a.root.getChildAt(i); if (c.getVisibility() == View.VISIBLE && c.getWidth() == a.root.getWidth() && c.getHeight() == a.root.getHeight() && !(c instanceof DesktopView)) front = c; }
        look(front, new Rect(0, 0, top.getWidth(), top.getHeight()), false, false);
        where = base;
    }
    private static Object get(Object o, String n) throws Exception { java.lang.reflect.Field f = o.getClass().getDeclaredField(n); f.setAccessible(true); return f.get(o); }

    private void all(String qualifiers, float font) throws Exception {
        RuntimeEnvironment.setQualifiers(qualifiers); RuntimeEnvironment.setFontScale(font);
        where = qualifiers.replaceAll("-(land|port|.*dpi)", "") + " x" + font;
        SharedPreferences p = app.getSharedPreferences("ui", 0);
        p.edit().clear().putString("name", "Alexandra Konstantinidou").putInt("theme", 2).commit();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class).setup(); a = c.get();
        dev.tabdesk.ui.SetupView s = (dev.tabdesk.ui.SetupView) get(a, "setup");
        for (int i = 0; i < 8; i++) { s.start(i); check("setup " + i); }
        c.pause().stop().destroy();
        p.edit().putBoolean("setupDone", true).putString("snippets", ";address\tA rather long street name 123, 45678 Somewhere\n").commit();
        c = Robolectric.buildActivity(MainActivity.class).setup(); a = c.get();
        dev.tabdesk.ui.SettingsView v = (dev.tabdesk.ui.SettingsView) get(a, "settings"); KeyboardPages k = (KeyboardPages) get(a, "keyboard");
        for (dev.tabdesk.linux.LinuxService.State st : dev.tabdesk.linux.LinuxService.State.values()) { a.onLinux(st, 4, 11, st == dev.tabdesk.linux.LinuxService.State.OFF ? "" : a.getString(R.string.t_no_internet_connection_turn_on_wi)); check("state " + st); }
        a.onLinux(dev.tabdesk.linux.LinuxService.State.OFF, 0, 0, "killed"); check("killed");
        a.openFromDesktop(); check("settings"); k.main(); check("keyboard"); k.shortcuts(); check("shortcuts"); k.snippets(); check("snippets");
        for (String m : new String[]{"openGestureMap", "openCorners"}) { java.lang.reflect.Method x = MainActivity.class.getDeclaredMethod(m); x.setAccessible(true); x.invoke(a); check(m); }
        v.hide();
        dev.tabdesk.linux.LinuxService.NOTICES.clear(); for (int i = 0; i < 6; i++) dev.tabdesk.linux.LinuxService.NOTICES.add(new dev.tabdesk.ui.PanelView.Notice("Claude Code", "A longer message that says what has been done and what is still open", 1767000000000L));
        a.run(Keys.Cmd.CONTROL); check("panel"); a.onBackPressed();
        a.run(Keys.Cmd.EMOJI); check("emoji"); a.onBackPressed(); Tools.remember("a copied line that is long enough to need more than one row on a small screen, or even two"); a.run(Keys.Cmd.CLIPS); check("clips"); a.onBackPressed();
        a.run(Keys.Cmd.SEARCH); check("search"); a.onBackPressed();
        a.run(Keys.Cmd.SWITCHER); a.onSpaces(2, 5); a.onWindows(new ArrayList<>()); check("switcher"); a.onBackPressed();
        java.lang.reflect.Method d = MainActivity.class.getDeclaredMethod("openDrawer"); d.setAccessible(true); d.invoke(a); check("drawer"); a.onBackPressed();
        dev.tabdesk.ui.GuideView g = (dev.tabdesk.ui.GuideView) get(a, "guide"); g.start(() -> { }); for (int i = 0; i < 9; i++) { check("guide " + i); java.lang.reflect.Method m = g.getClass().getDeclaredMethod("go", int.class); m.setAccessible(true); if (i < 8) m.invoke(g, Math.min(i + 1, 7)); }
        c.pause().stop().destroy();
    }
    private void done() { if (!bad.isEmpty()) fail(bad.size() + " cut off:\n" + String.join("\n", bad)); }

    @Test public void tablet() throws Exception { all("ko-rKR-w1318dp-h824dp-land-340dpi", 1); all("de-rDE-w1318dp-h824dp-land-340dpi", 1.3f); done(); }
    @Test public void tabletUpright() throws Exception { all("ko-rKR-w824dp-h1318dp-port-340dpi", 1); all("fr-rFR-w824dp-h1318dp-port-340dpi", 1.3f); done(); }
    @Test public void halfAndThird() throws Exception { all("ko-rKR-w655dp-h824dp-port-340dpi", 1); all("ko-rKR-w400dp-h824dp-port-340dpi", 1); done(); }
    @Test public void phone() throws Exception { all("ko-rKR-w360dp-h780dp-port-xxhdpi", 1); all("de-rDE-w360dp-h780dp-port-xxhdpi", 1.3f); done(); }
    @Test public void phoneSideways() throws Exception { all("ko-rKR-w780dp-h360dp-land-xxhdpi", 1); all("pt-rBR-w780dp-h360dp-land-xxhdpi", 1.3f); done(); }
}
