package dev.tabdesk;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import dev.tabdesk.gesture.GestureEngine;
import dev.tabdesk.gesture.GestureEngine.Action;
import dev.tabdesk.linux.Account;
import dev.tabdesk.linux.LinuxService;
import dev.tabdesk.linux.LinuxService.State;
import dev.tabdesk.linux.Win;
import dev.tabdesk.ui.AppDrawer;
import dev.tabdesk.ui.GuideView;
import dev.tabdesk.ui.Hud;
import dev.tabdesk.ui.SettingsView;
import dev.tabdesk.ui.SetupView;
import dev.tabdesk.ui.SwitcherView;
import dev.tabdesk.ui.Ui;

/** The one screen: a start page, or the desktop with its overlays. */
public class MainActivity extends Activity implements LinuxService.Observer, DesktopView.Host, SwitcherView.Host {
    /** Desktop pixels per dp for each setting. Following dp keeps things the same physical size on every device. */
    private static final float[] SCALE = {0.5f, 0.75f, 1f};
    /** Screen pixels per desktop pixel. */
    private float ratio() { return Math.max(1, getResources().getDisplayMetrics().density * SCALE[scale()]); }
    /** Text size that makes desktop text match Android's, within what the programs' layouts can take. */
    private int dpi() { return Math.max(96, Math.min(192, Math.round(160 * getResources().getDisplayMetrics().density / ratio() * 0.6f / 4) * 4)); }
    private String[] scaleNames() { return new String[]{getString(R.string.t_sharp), getString(R.string.t_balanced), getString(R.string.t_large_and_fast)}; }
    private String[] touchNames() { return new String[]{getString(R.string.t_scroll), getString(R.string.t_drag), getString(R.string.t_trackpad)}; }

    final Handler main = new Handler(Looper.getMainLooper());
    Prefs set;
    private SharedPreferences prefs;
    FrameLayout root;
    DesktopView desktop;
    private SwitcherView switcher;
    private AppDrawer drawer;
    private GuideView guide;
    private SettingsView settings;
    private SetupView setup;
    Hud hud;
    private View page;
    private LinearLayout bar;
    private View tools;
    private ImageView mark, word;
    private TextView title, body, primary, second, third, log, unzoom, ctrl, alt;
    private ProgressBar progress;
    private ScrollView logBox;
    private boolean quitting, showLog;
    private Tools over;
    private KeyboardPages keyboard;

    @Override protected void attachBaseContext(android.content.Context base) { super.attachBaseContext(Prefs.localized(base)); }

    @Override protected void onCreate(Bundle b) {
        set = new Prefs(this);
        if (set.light()) setTheme(R.style.AppTheme_Light);
        super.onCreate(b);
        prefs = set.p;
        Ui.theme(set.light(), set.accent());
        // The whole screen belongs to the window, whatever the camera or the edges take; pages keep clear by themselves.
        if (Build.VERSION.SDK_INT >= 30) { WindowManager.LayoutParams lp = getWindow().getAttributes(); lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS; getWindow().setAttributes(lp); }
        getWindow().setLayout(-1, -1);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Ui.INK));
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.INK);
        desktop = new DesktopView(this);
        desktop.setHost(this);
        root.addView(desktop, new FrameLayout.LayoutParams(-1, -1));
        buildBar();
        buildPage();
        switcher = add(new SwitcherView(this, this));
        drawer = add(new AppDrawer(this, this::refresh));
        settings = add(new SettingsView(this, this::refresh));
        keyboard = new KeyboardPages(this, set, settings);
        guide = add(new GuideView(this));
        setup = add(new SetupView(this, new SetupPages()));
        if (!set.on("setupDone", false) || set.on("setupOpen", false)) setup.start(set.num("setupPage", 0, 8));
        over = new Tools(this, set, desktop, root);
        hud = new Hud(root);
        applyPrefs();
        root.setOnApplyWindowInsetsListener((v, in) -> {
            // Pages keep clear of the status bar, the camera and the keyboard; the desktop uses the whole screen.
            for (View o : new View[]{page, setup, settings, drawer, guide})
                o.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            for (View o : over.padded()) o.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            boolean shown; int covered;
            if (Build.VERSION.SDK_INT >= 30) { shown = in.isVisible(WindowInsets.Type.ime()); covered = in.getInsets(WindowInsets.Type.ime()).bottom; }
            else { covered = in.getSystemWindowInsetBottom() - in.getStableInsetBottom(); shown = covered > dp(80); }
            // The key row sits on the keyboard, and only while that types into the desktop.
            boolean row = shown && covered > 0 && desktop.softKeyboard && !overlay();
            over.strip.setVisibility(row ? View.VISIBLE : View.GONE);
            if (row) { over.strip.setTranslationY(-covered); over.strip.bringToFront(); }
            desktop.setKeyboard(shown, covered + (row ? dp(48) : 0));
            return in;
        });
        setContentView(root);
        LinuxService.state(this);
        night = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        smallest = getResources().getConfiguration().smallestScreenWidthDp;
        if (getIntent().getBooleanExtra("settings", false)) { getIntent().removeExtra("settings"); main.post(this::openSettings); }
        if (isHomeIntent(getIntent())) main.post(this::startAsHome);
    }
    private <T extends View> T add(T v) { root.addView(v, new FrameLayout.LayoutParams(-1, -1)); return v; }

    void applyPrefs() {
        int touch = Math.max(0, Math.min(2, prefs.getInt("touch", prefs.getBoolean("trackpad", false) ? 2 : 0)));
        desktop.gestures.mode = GestureEngine.Mode.values()[touch];
        desktop.gestures.multi = prefs.getBoolean("multi", true);
        desktop.hangulKey = set.inputs().contains("ko") || getResources().getConfiguration().getLocales().get(0).getLanguage().equals("ko");
        desktop.haptics = prefs.getBoolean("haptics", true);
        desktop.setDensity(ratio());
        KeyboardPages.apply(set, desktop);
        over.strip.fill(set.get("strip", dev.tabdesk.ui.KeyStrip.DEFAULT));
        over.tick();
    }

    private int night = -1;
    @Override public void onConfigurationChanged(android.content.res.Configuration n) {
        super.onConfigurationChanged(n);
        int now = n.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        if (night >= 0 && night != now && set.num("theme", 0, 3) == 0) restyle();
        night = now;
        // Split screen, a moved divider or a turned device: everything is measured again for the new window.
        root.requestLayout();
        root.requestApplyInsets();
        if (settings.open()) refillSettings();
        if (smallest != n.smallestScreenWidthDp) { getIntent().putExtra("settings", settings.open()); recreate(); } // folded, unfolded, or moved to another display
    }
    private int smallest;
    /** Rebuilds this screen and tells the desktop, so both change together. */
    void restyle() {
        LinuxService.look(this);
        boolean open = settings.open();
        getIntent().putExtra("settings", open);
        recreate();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (!isHomeIntent(i)) return;
        closeOverlays();
        startAsHome();
    }
    private static boolean isHomeIntent(Intent i) { return i != null && i.hasCategory(Intent.CATEGORY_HOME); }
    /** As the home screen the desktop comes up by itself, except after it was switched off or killed. */
    private void startAsHome() {
        if (LinuxService.state(this) == State.OFF && !LinuxService.stayOff(this) && prefs.getBoolean("autostart", true)) startDesktop();
    }

    /** The screen in front, for the key service of the "full" variant. */
    private static java.lang.ref.WeakReference<MainActivity> front = new java.lang.ref.WeakReference<>(null);
    static MainActivity front() { MainActivity a = front.get(); return a != null && a.hasWindowFocus() ? a : null; }
    private boolean typing() { return desktop.connected() && page.getVisibility() != View.VISIBLE && !overlay(); }
    /** A key before Android has had a look at it. Volume, power and the like stay Android's. */
    boolean earlyKey(KeyEvent e) {
        if (e.isSystem() || e.getKeyCode() == KeyEvent.KEYCODE_BACK || e.getKeyCode() == KeyEvent.KEYCODE_HOME) return false;
        if (typing()) return desktop.handleKey(e);
        desktop.watch(e);
        return false;
    }
    public boolean showing() { return started && desktop.connected() && hasWindowFocus(); }
    private boolean started;
    @Override protected void onStart() { super.onStart(); started = true; front = new java.lang.ref.WeakReference<>(this); over.tick(); refresh(); }
    @Override protected void onStop() {
        super.onStop();
        started = false;
        over.stop();
        desktop.releaseAll();
        // Nothing to draw while hidden; programs in the desktop keep running.
        desktop.disconnect();
    }
    @Override protected void onDestroy() { LinuxService.unobserve(this); over.end(); desktop.destroy(); super.onDestroy(); }
    void refresh() { if (!isDestroyed()) LinuxService.observe(this); }

    // ---- start page ----

    /** Phones and small windows. */
    private boolean small() { return getResources().getConfiguration().smallestScreenWidthDp < 600; }
    private int wide() { return getResources().getDisplayMetrics().widthPixels; }
    private int dp(float v) { return Ui.dp(this, v); }
    private int scale() { return Math.max(0, Math.min(prefs.getInt("scale", 1), 2)); }

    private void buildPage() {
        ScrollView sv = new dev.tabdesk.ui.Scroll(this);
        sv.setFillViewport(true);
        sv.setBackground(Ui.page(this));
        sv.setClickable(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(dp(24), dp(24), dp(24), dp(24));
        mark = Ui.mark(this);
        word = Ui.word(this);
        col.addView(mark, new LinearLayout.LayoutParams(dp(small() ? 76 : 116), dp(small() ? 76 : 116)));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-2, dp(small() ? 28 : 40));
        wp.topMargin = dp(28);
        col.addView(word, wp);
        title = Ui.text(this, "", 40, Ui.TEXT);
        title.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setGravity(Gravity.CENTER);
        body = Ui.text(this, "", 17, Ui.SOFT);
        body.setGravity(Gravity.CENTER);
        body.setLineSpacing(0, 1.3f);
        body.setMaxWidth(Math.min(dp(560), wide() - dp(64)));
        body.setPadding(0, dp(12), 0, dp(32));
        col.addView(title);
        col.addView(body);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.TEXT));
        progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.TEXT));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(Math.min(dp(360), wide() - dp(80)), dp(20));
        pp.bottomMargin = dp(20);
        col.addView(progress, pp);
        primary = Ui.button(this, "", true, null);
        primary.setTextSize(18);
        col.addView(primary, new LinearLayout.LayoutParams(dp(240), dp(56)));
        ViewGroup row = new dev.tabdesk.ui.Flow(this, 12, true);
        second = Ui.button(this, "", false, null);
        third = Ui.button(this, "", false, null);
        row.addView(second, new ViewGroup.LayoutParams(-2, -2));
        row.addView(third, new ViewGroup.LayoutParams(-2, -2));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = dp(20);
        col.addView(row, rp);
        log = Ui.text(this, "", 12, Ui.SOFT);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextIsSelectable(true);
        log.setPadding(dp(16), dp(12), dp(16), dp(12));
        logBox = new ScrollView(this);
        logBox.setBackground(Ui.shape(this, Ui.GLASS, 16));
        logBox.setOnTouchListener((v, e) -> { v.getParent().requestDisallowInterceptTouchEvent(true); return false; });
        logBox.addView(log);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(small() ? 130 : 200));
        lp.topMargin = dp(24);
        LinearLayout logCol = new dev.tabdesk.ui.Column(this, 680);
        logCol.addView(logBox, lp);
        col.addView(logCol, new LinearLayout.LayoutParams(-1, -2));
        sv.addView(col, new FrameLayout.LayoutParams(-1, -2));
        page = sv;
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
    }

    // Keys match setup.sh; names are the programs' own except the browser.
    private static final String[] PARTS = {"claude", "vscode", "browser", "java"};
    private String partName(String k) { return k.equals("claude") ? "Claude" : k.equals("vscode") ? "VS Code" : k.equals("java") ? "Java" : getString(R.string.t_browser); }
    private java.util.Set<String> chosen() {
        return new java.util.LinkedHashSet<>(java.util.Arrays.asList(prefs.getString("parts", LinuxService.ALL_PARTS).split(",")));
    }
    private void choose(String key, boolean on) {
        if (key.equals("claude") && on) choose("browser", true);
        if (key.equals("browser") && !on && chosen().contains("claude")) { toast(getString(R.string.s_claude_needs_browser)); return; }
        java.util.Set<String> c = chosen();
        if (on) c.add(key); else c.remove(key);
        prefs.edit().putString("parts", String.join(",", c)).apply();
    }
    private void addParts() {
        State s = LinuxService.state(this);
        if (s == State.NOT_INSTALLED || s == State.INSTALLING || s == State.ERASING) { toast(getString(R.string.s_install_first)); return; }
        if (s != State.OFF && s != State.FAILED) { toast(getString(R.string.t_shut_down_the_desktop_first)); return; }
        String[] names = new String[PARTS.length];
        boolean[] on = new boolean[PARTS.length];
        for (int i = 0; i < PARTS.length; i++) { names[i] = partName(PARTS[i]); on[i] = chosen().contains(PARTS[i]); }
        new AlertDialog.Builder(this).setTitle(getString(R.string.t_add_programs)).setMultiChoiceItems(names, on, (d, i, v) -> on[i] = v)
                .setPositiveButton(getString(R.string.t_install), (d, x) -> {
                    for (int i = 0; i < PARTS.length; i++) choose(PARTS[i], on[i]);
                    settings.hide();
                    install();
                }).setNegativeButton(getString(R.string.t_cancel), null).show();
    }

    private void set(TextView b, String t, Runnable r) {
        b.setVisibility(t == null ? View.GONE : View.VISIBLE);
        b.setText(t);
        b.setOnClickListener(r == null ? null : v -> r.run());
    }
    private void show(String t, String b, String p, Runnable pr, String s, Runnable sr, String u, Runnable ur) {
        boolean brand = t.equals("ORVA");
        word.setVisibility(brand ? View.VISIBLE : View.GONE);
        title.setVisibility(brand ? View.GONE : View.VISIBLE);
        title.setText(t);
        title.setTextSize(small() ? 28 : 34);
        title.setPadding(0, dp(24), 0, 0);
        if (homeMode() && s == null) { s = getString(R.string.t_android_apps); sr = this::openDrawer; }
        if (homeMode() && u == null) { u = getString(R.string.t_settings); ur = this::openSettings; }
        body.setText(b);
        set(primary, p, pr);
        set(second, s, sr);
        set(third, u, ur);
        progress.setVisibility(View.GONE);
        logBox.setVisibility(showLog ? View.VISIBLE : View.GONE);
        if (showLog) onLog();
    }
    @Override public void onLog() {
        if (!showLog || log.hasSelection()) return;
        String all = LinuxService.log();
        if (all.length() > 5000) all = all.substring(all.length() - 5000);
        if (all.contentEquals(log.getText())) return;
        // Follow the end, unless the person has scrolled up to read something.
        boolean end = log.getHeight() - logBox.getHeight() - logBox.getScrollY() < dp(40);
        log.setText(all);
        if (end) logBox.post(() -> logBox.scrollTo(0, log.getHeight()));
    }
    private void spin() { progress.setVisibility(View.VISIBLE); progress.setIndeterminate(true); }
    private void toggleLog() { showLog = !showLog; refresh(); }

    @Override public void onLinux(State s, int step, int total, String text) {
        boolean desk = s == State.RUNNING, live = desk && desktop.showing();
        if (live && page.getVisibility() == View.VISIBLE && page.getAlpha() == 1) page.animate().alpha(0).setDuration(350).withEndAction(() -> page.setVisibility(View.GONE)).start();
        else if (!live) { page.animate().cancel(); page.setAlpha(1); page.setVisibility(View.VISIBLE); }
        bar.setVisibility(live ? View.VISIBLE : View.GONE);
        if (!live) switcher.hide();
        immersive(desk);
        if (s == State.INSTALLING || live && set.on("awake", false)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        // A desktop in a phone's portrait shape is of no use.
        setRequestedOrientation(desk && small() ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        String details = showLog ? getString(R.string.t_hide_details) : getString(R.string.t_details);
        switch (s) {
            case NOT_INSTALLED:
                showLog = false;
                if (LinuxService.setupVersion(this) > 0)
                    show(getString(R.string.t_what_s_new), getString(R.string.t_only_new_items_will_be_installed), getString(R.string.t_continue), this::install, null, null, null, null);
                else show(getString(R.string.s_all_set), getString(R.string.t_the_desktop_is_downloaded_once_connect),
                        getString(R.string.t_install), this::install, null, null, getString(R.string.t_settings), this::openSettings);
                break;
            case INSTALLING:
                show(getString(R.string.t_installing), total == 0 ? text : text + (LinuxService.part() > 0 ? "  " + LinuxService.part() + "%" : "") + "\n" + step + " / " + total, null, null, details, this::toggleLog, null, null);
                progress.setVisibility(View.VISIBLE);
                progress.setIndeterminate(total == 0);
                progress.setMax(Math.max(total, 1) * 100);
                progress.setProgress(Math.max(0, step - 1) * 100 + LinuxService.part(), true);
                break;
            case FAILED:
                show(getString(R.string.t_paused), text + "\n" + getString(R.string.t_finished_steps_are_skipped_when_you), getString(R.string.t_resume), this::install, getString(R.string.t_copy_log), this::copyLog, getString(R.string.t_settings), this::openSettings);
                break;
            case OFF: off(text); break;
            case ERASING: show(getString(R.string.t_erasing), getString(R.string.t_this_takes_a_moment), null, null, null, null, null, null); spin(); break;
            case STARTING: show("ORVA", "Beyond the mobile", null, null, null, null, getString(R.string.t_cancel), () -> LinuxService.send(this, LinuxService.STOP, 0, 0, 0)); spin(); break;
            case STOPPING: desktop.disconnect(); show(getString(R.string.t_shutting_down), getString(R.string.t_closing_your_programs), null, null, null, null, null, null); spin(); break;
            case RUNNING:
                if (!live) {
                    show("ORVA", "Beyond the mobile", null, null, null, null, null, null);
                    spin();
                    if (started && !desktop.connected()) desktop.connect(LinuxService.socket(this));
                } else if (!prefs.getBoolean("guided", false) && !guide.open()) openGuide();
                break;
            default:
        }
    }

    private void off(String problem) {
        boolean asked = quitting;
        quitting = false;
        if (asked && problem.isEmpty() && !homeMode()) { finishAndRemoveTask(); return; }
        if (problem.equals("killed")) {
            prefs.edit().remove("limitKnown").apply();
            show(getString(R.string.t_the_desktop_closed), getString(R.string.t_android_may_have_ended_its_background),
                    getString(R.string.t_start_again), this::startDesktop, getString(R.string.t_keep_it_running), this::killerHelp, getString(R.string.t_copy_log), this::copyLog);
        } else if (!problem.isEmpty()) show(getString(R.string.t_couldn_t_start), problem, getString(R.string.t_try_again), this::startDesktop, getString(R.string.t_copy_log), this::copyLog, getString(R.string.t_settings), this::openSettings);
        else show("ORVA", "Beyond the mobile" + (LinuxService.skipped == null ? "" : "\n\n" + getString(R.string.t_skipped_because_it_could_not_be, LinuxService.skipped)),
                getString(R.string.t_start), this::startDesktop, getString(R.string.t_android_apps), this::openDrawer, getString(R.string.t_settings), this::openSettings);
    }

    private void install() {
        if (!prefs.getBoolean("asked", false) && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            prefs.edit().putBoolean("asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
            return;
        }
        LinuxService.send(this, LinuxService.INSTALL, 0, 0, 0);
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { if (code == 1) install(); else if (setup.open()) setup.refresh(); }

    private void startDesktop() {
        if (limited() && !prefs.getBoolean("limitKnown", false)) {
            new AlertDialog.Builder(this).setTitle(getString(R.string.t_one_setting_to_change_first))
                    .setMessage(getString(R.string.t_android_currently_limits_child_processes_so))
                    .setPositiveButton(getString(R.string.t_show_me_how), (d, i) -> killerHelp())
                    .setNegativeButton(getString(R.string.t_start_anyway), (d, i) -> { prefs.edit().putBoolean("limitKnown", true).apply(); startDesktop(); }).show();
            return;
        }
        LinuxService.send(this, LinuxService.START, desktop.desktopW(), desktop.desktopH(), dpi());
    }

    // ---- gestures and windows ----

    /** What the person gave a screen corner: 0 nothing, otherwise one of these. */
    static final Action[] CORNERS = {null, Action.SWITCHER, Action.SHOW_DESKTOP, Action.LAUNCHER, Action.SEARCH, Action.CONTROL, Action.SPACE_PREV, Action.SPACE_NEXT, Action.SHOT_AREA, Action.CLIPS};
    @Override public void onCorner(int i) { Action a = CORNERS[set.num("corner" + i, 0, CORNERS.length)]; if (a != null && !overlay()) perform(a); }
    @Override public void onExpand(String text, int typed) { over.expand(text, typed); }
    @Override public void onInputMethod(String name) { over.inputMethod(name); }
    @Override public void onSpaces(int now, int count) { switcher.spaces(now, count); }
    @Override public void onGesture(Action natural) { Action a = set.mapped(natural); if (a != null) perform(a); }
    private void perform(Action a) {
        switch (a) {
            case SWITCHER: openSwitcher(); break;
            case SHOW_DESKTOP: LinuxService.act("desktop"); hud.show(getString(R.string.t_desktop)); break;
            case NEXT_WINDOW: LinuxService.act("next"); snapshotSoon(); break;
            case PREV_WINDOW: LinuxService.act("prev"); snapshotSoon(); break;
            case COPY: LinuxService.act("copy"); hud.show(getString(R.string.t_copy)); break;
            case PASTE: shareClipboard(); main.postDelayed(() -> LinuxService.act("paste"), 120); hud.show(getString(R.string.t_paste)); break;
            case UNDO: LinuxService.act("undo"); hud.show(getString(R.string.t_undo)); break;
            case SNAP_LEFT: LinuxService.act("left"); hud.show(getString(R.string.t_left_half)); break;
            case SNAP_RIGHT: LinuxService.act("right"); hud.show(getString(R.string.t_right_half)); break;
            case MAXIMIZE: LinuxService.act("max"); hud.show(getString(R.string.t_maximize)); break;
            case MINIMIZE: LinuxService.act("min"); hud.show(getString(R.string.t_minimize)); break;
            case LAUNCHER: LinuxService.act("menu"); break;
            case SEARCH: over.search(); break;
            case CONTROL: over.panel(); break;
            case SPACE_NEXT: LinuxService.act("space next"); break;
            case SPACE_PREV: LinuxService.act("space prev"); break;
            case SHOT: over.shotAll(); break;
            case SHOT_AREA: over.shotArea(); break;
            case CLIPS: over.clips(); break;
            case EMOJI: over.emoji(); break;
            case HIDE: LinuxService.act("hide"); break;
            default:
        }
        main.postDelayed(this::updateZoom, 50);
    }
    @Override public void onCommand(Keys.Cmd c) { run(c); }
    /** Does what a shortcut, or a line found by the search, stands for. */
    void run(Keys.Cmd c) {
        switch (c) {
            case SEARCH: over.search(); break;
            case CONTROL: over.panel(); break;
            case SWITCHER: openSwitcher(); break;
            case FORCE_QUIT: over.forceQuit(); break;
            case PASTE: perform(Action.PASTE); break;
            case CLIPS: over.clips(); break;
            case EMOJI: over.emoji(); break;
            case SHOT: over.shotAll(); break;
            case SHOT_AREA: over.shotArea(); break;
            case SHOT_WINDOW: over.shotWindow(); break;
            case INPUT: desktop.tap(KeyMap.HANGUL); break;
            case SETTINGS: openSettings(); break;
            case HELP: keyboard.shortcuts(); settings.reveal(); break;
            default: LinuxService.act(c.act);
        }
    }
    String cmdName(Keys.Cmd c) {
        int id;
        switch (c) {
            case SEARCH: id = R.string.c_search; break; case MENU: id = R.string.t_menu; break; case CONTROL: id = R.string.c_control; break;
            case SWITCHER: id = R.string.t_all_windows; break; case SAME_APP: id = R.string.c_same_app; break; case DESKTOP: id = R.string.t_desktop; break;
            case SNAP_LEFT: id = R.string.t_left_half; break; case SNAP_RIGHT: id = R.string.t_right_half; break; case MAXIMIZE: id = R.string.t_maximize; break; case MINIMIZE: id = R.string.t_minimize; break;
            case HIDE: id = R.string.c_hide; break; case HIDE_OTHERS: id = R.string.c_hide_others; break; case QUIT: id = R.string.t_close; break; case FORCE_QUIT: id = R.string.c_force_quit; break;
            case SPACE_NEXT: id = R.string.c_space_next; break; case SPACE_PREV: id = R.string.c_space_prev; break; case SPACE_NEW: id = R.string.c_space_new; break;
            case SEND_NEXT: id = R.string.c_send_next; break; case SEND_PREV: id = R.string.c_send_prev; break;
            case COPY: id = R.string.t_copy; break; case PASTE: id = R.string.t_paste; break; case CUT: id = R.string.c_cut; break; case UNDO: id = R.string.t_undo; break; case REDO: id = R.string.c_redo; break;
            case ALL: id = R.string.c_all; break; case SAVE: id = R.string.c_save; break; case FIND: id = R.string.c_find; break; case TAB: id = R.string.c_tab; break; case NEW: id = R.string.c_new; break;
            case CLOSE_TAB: id = R.string.c_close_tab; break; case CLIPS: id = R.string.c_clips; break; case EMOJI: id = R.string.c_emoji; break;
            case SHOT: id = R.string.c_shot; break; case SHOT_AREA: id = R.string.c_shot_area; break; case SHOT_WINDOW: id = R.string.c_shot_window; break;
            case INPUT: id = R.string.s_switch_input; break; case SETTINGS: id = R.string.t_settings; break; default: id = R.string.s_shortcuts;
        }
        return getString(id);
    }
    private java.util.function.Consumer<List<Win>> asked;
    /** Hands the next list of windows to whoever needs it, instead of the switcher. */
    void nextWindows(String list, java.util.function.Consumer<List<Win>> then) { asked = then; LinuxService.act(list); }
    @Override public void space(String to) { LinuxService.act("space " + to); LinuxService.act("list"); }
    private void openSwitcher() { switcher.prepare(); LinuxService.act("list"); }
    /** Once the new window has been drawn, keep a picture of it for the switcher. */
    private void snapshotSoon() { main.postDelayed(() -> LinuxService.act("list"), 700); }
    @Override public void onWindows(List<Win> top) {
        if (asked != null) { java.util.function.Consumer<List<Win>> f = asked; asked = null; f.accept(top); return; }
        if (switcher.open()) switcher.show(top); else if (desktop.connected()) switcher.remember(top); }
    /** Words from a program, shown as they are. */
    public void say(String t) { hud.show(t); }
    @Override public void onHint(String t) {
        if (!t.startsWith("!")) { hud.show(t); return; }
        // Messages of windows.sh start with "!" and are translated here; anything else is a window title.
String[] f = t.split(" ");
        if (f.length == 0) return;
        switch (f[0]) {
            case "!nowindow": t = getString(R.string.t_no_open_windows); break;
            case "!noundo": t = getString(R.string.t_undo_is_not_used_in_the); break;
            case "!inserted": over.inserted(); return;
            case "!space": if (f.length < 3 || !f[1].matches("\\d+")) break; t = getString(R.string.s_desktop_n, Integer.parseInt(f[1])) + (f[2].equals("1") ? "" : " / " + f[2]); break;
            case "!spaces": t = getString(R.string.s_spaces_full); break;
            case "!create": t = getString(R.string.s_backed_up, f.length > 1 ? f[1] : ""); break;
            case "!restore": t = getString(R.string.s_restored, f.length > 1 ? f[1] : ""); break;
            case "!backupfail": t = getString(R.string.s_backup_failed); break;
            default:
        }
        hud.show(t);
    }
    @Override public Bitmap crop(int x, int y, int w, int h, float s) { return desktop.crop(x, y, w, h, s); }
    @Override public void focus(Win w) { LinuxService.act("focus " + w.id); snapshotSoon(); }
    @Override public void close(Win w) { LinuxService.act("close " + w.id); }
    @Override public void dismissed() { desktop.requestFocus(); }

    private Bitmap behind() { return desktop.connected() ? desktop.crop(0, 0, 1 << 14, 1 << 14, 0.25f) : null; }
    private void openDrawer() { drawer.show(behind()); }
    private void openGuide() { guide.start(() -> { prefs.edit().putBoolean("guided", true).apply(); desktop.requestFocus(); }); }
    private boolean closeOverlays() {
        if (setup.open()) { if (!setup.goBack() && set.on("setupDone", false)) { set.set("setupOpen", false); setup.setVisibility(View.GONE); refresh(); } return true; }
        if (guide.open()) { guide.finish(); return true; }
        if (settings.open()) { if (settingsPage == 2 || settingsPage == 4) keyboard.main(); else if (settingsPage != 0) fillSettings(); else settings.hide(); return true; }
        if (drawer.open()) { drawer.hide(); return true; }
        if (switcher.open()) { switcher.hide(); return true; }
        return over.close();
    }
    private boolean overlay() { return setup.open() || guide.open() || settings.open() || drawer.open() || switcher.open() || over.open(); }

    // ---- toolbar ----

    private void buildBar() {
        bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Ui.shape(this, Ui.BAR, 20));
        bar.setAlpha(0.55f);
        LinearLayout t = new LinearLayout(this);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(t);
        hs.setVisibility(View.GONE);
        tools = hs;
        View grip = new View(this) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c) {
                p.setColor(Ui.TEXT);
                float w = dp(22), h = dp(4), x = (getWidth() - w) / 2, y = (getHeight() - h) / 2;
                c.drawRoundRect(x, y, x + w, y + h, h / 2, h / 2, p);
            }
        };
        grip.setContentDescription(getString(R.string.t_toolbar));
        grip.setOnTouchListener(new View.OnTouchListener() {
            float x0, start; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); start = bar.getTranslationX(); moved = false; }
                else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                    if (Math.abs(e.getRawX() - x0) > dp(8)) moved = true;
                    float room = (root.getWidth() - bar.getWidth()) / 2f;
                    if (moved) bar.setTranslationX(Math.max(-room, Math.min(room, start + e.getRawX() - x0)));
                } else if (e.getAction() == MotionEvent.ACTION_UP && !moved) v.performClick();
                return true;
            }
        });
        grip.setOnClickListener(v -> openTools(tools.getVisibility() == View.GONE));
        bar.addView(grip, new LinearLayout.LayoutParams(dp(56), dp(26)));
        tool(t, R.drawable.i_windows, R.string.t_windows, v -> { openTools(false); openSwitcher(); });
        tool(t, R.drawable.i_search, R.string.c_search, v -> { openTools(false); over.search(); });
        tool(t, R.drawable.i_panel, R.string.c_control, v -> { openTools(false); over.panel(); });
        tool(t, R.drawable.i_keyboard, R.string.t_keyboard, v -> desktop.toggleSoftKeyboard());
        tool(t, getString(R.string.t_a), v -> desktop.tap(KeyMap.HANGUL));
        tool(t, "Esc", v -> desktop.tap(KeyMap.ESCAPE));
        tool(t, "Tab", v -> desktop.tap(KeyMap.TAB));
        ctrl = tool(t, "Ctrl", v -> arm(1));
        alt = tool(t, "Alt", v -> arm(2));
        tool(t, R.drawable.i_apps, R.string.t_android_apps, v -> { openTools(false); openDrawer(); });
        tool(t, R.drawable.i_settings, R.string.t_settings, v -> { openTools(false); openSettings(); });
        tool(t, R.drawable.i_power, R.string.t_shut_down, v -> confirmQuit());
        bar.addView(hs);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = dp(2);
        root.addView(bar, lp);
        bar.setVisibility(View.GONE);
        // Turning the device must not leave the grip outside the window.
        root.addOnLayoutChangeListener((v, l, t0, rr, b, ol, ot, or, ob) -> {
            float room = Math.max(0, (rr - l - bar.getWidth()) / 2f);
            if (Math.abs(bar.getTranslationX()) > room) bar.setTranslationX(Math.signum(bar.getTranslationX()) * room);
        });
        unzoom = Ui.button(this, getString(R.string.t_actual_size), false, v -> { desktop.resetZoom(); updateZoom(); });
        unzoom.setBackground(Ui.pressable(this, Ui.BAR, 24));
        FrameLayout.LayoutParams up = new FrameLayout.LayoutParams(-2, dp(44), Gravity.BOTTOM | Gravity.END);
        up.rightMargin = up.bottomMargin = dp(20);
        root.addView(unzoom, up);
        unzoom.setVisibility(View.GONE);
    }
    private void openTools(boolean on) {
        android.transition.TransitionManager.beginDelayedTransition(root, new android.transition.ChangeBounds().setDuration(260).setInterpolator(Ui.EASE).addTarget(bar));
        tools.setVisibility(on ? View.VISIBLE : View.GONE);
        bar.setAlpha(on ? 1 : 0.55f);
        if (on) bar.setTranslationX(0);
    }
    private void tool(LinearLayout to, int icon, int name, View.OnClickListener c) {
        ImageView b = Ui.icon(this, icon, Ui.TEXT);
        b.setPadding(dp(13), dp(11), dp(13), dp(11));
        b.setBackground(Ui.pressable(this, 0, 14));
        b.setContentDescription(getString(name));
        b.setTooltipText(getString(name)); // a long press names the button
        b.setOnClickListener(c);
        to.addView(b, new LinearLayout.LayoutParams(dp(50), dp(46)));
    }
    private TextView tool(LinearLayout to, String s, View.OnClickListener c) {
        TextView b = Ui.text(this, s, 15, Ui.TEXT);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), 0, dp(14), 0);
        b.setBackground(Ui.pressable(this, 0, 14));
        b.setOnClickListener(c);
        to.addView(b, new LinearLayout.LayoutParams(-2, dp(46)));
        return b;
    }
    void arm(int bit) { desktop.stickyMods ^= bit; onModsUsed(); }
    @Override public void onModsUsed() {
        over.strip.armed(desktop.stickyMods);
        ctrl.setTextColor((desktop.stickyMods & 1) != 0 ? Ui.ACCENT : Ui.TEXT);
        alt.setTextColor((desktop.stickyMods & 2) != 0 ? Ui.ACCENT : Ui.TEXT);
    }
    @Override public void onZoomChanged() { updateZoom(); }
    private void updateZoom() { unzoom.setVisibility(desktop.connected() && desktop.zoomed() ? View.VISIBLE : View.GONE); }

    private void confirmQuit() {
        new AlertDialog.Builder(this).setTitle(getString(R.string.t_shut_down_the_desktop))
                .setMessage(getString(R.string.t_unsaved_work_will_be_lost_to))
                .setPositiveButton(getString(R.string.t_shut_down), (d, i) -> { quitting = true; openTools(false); LinuxService.send(this, LinuxService.STOP, 0, 0, 0); })
                .setNegativeButton(getString(R.string.t_cancel), null).show();
    }

    // ---- first-run setup ----

    private static final int[] TOUCH_ABOUT = {R.string.s_touch_scroll, R.string.s_touch_drag, R.string.s_touch_pad};
    private final class SetupPages implements SetupView.Pages {
        @Override public int count() { return 8; }
        @Override public void moved(int page) { set.set("setupPage", page); }
        @Override public void done() {
            set.set("setupDone", true);
            set.set("setupOpen", false);
            set.set("setupPage", 0);
            LinuxService.look(MainActivity.this);
            LinuxService.recheck(getApplicationContext()); // programs or languages may have been added
            refresh();
        }
        @Override public void build(int page, SetupView v) {
            switch (page) {
                case 0: v.brand(getString(R.string.s_welcome), "Beyond the mobile"); break;
                case 1:
                    v.title(getString(R.string.s_pick_language), null);
                    for (int i = 0; i < Prefs.LANGS.length; i++) {
                        String tag = Prefs.LANGS[i];
                        v.option(i == 0 ? themes()[0] : Prefs.LANG_NAMES[i], null, tag.equals(set.get("lang", "")), () -> { set.set("lang", tag); LinuxService.recheck(getApplicationContext()); recreate(); });
                    }
                    break;
                case 2:
                    v.title(getString(R.string.s_make_yours), null);
                    for (int i = 0; i < 3; i++) { int k = i; v.option(themes()[i], null, set.num("theme", 0, 3) == i, () -> { set.set("theme", k); restyle(); }); }
                    v.custom(SettingsView.dots(MainActivity.this, "", Prefs.ACCENTS, set.num("accent", 0, Prefs.ACCENTS.length), i -> { set.set("accent", i); restyle(); }));
                    Bitmap[] all = papers();
                    v.custom(SettingsView.tiles(MainActivity.this, "", java.util.Arrays.copyOf(all, all.length - 1), java.util.Arrays.asList(Prefs.PAPERS).indexOf(set.paper()), i -> { set.set("paper", i); v.refresh(); }));
                    break;
                case 3: namePage(v); break;
                case 4:
                    v.title(getString(R.string.s_typing), null);
                    for (int i = 0; i < Prefs.INPUTS.length; i++) {
                        String k = Prefs.INPUTS[i];
                        java.util.Set<String> now = new java.util.LinkedHashSet<>(java.util.Arrays.asList(set.inputs().split(",")));
                        now.remove("");
                        boolean on = now.contains(k);
                        v.option(Prefs.INPUT_NAMES[i], null, on, () -> { if (on) now.remove(k); else now.add(k); set.set("inputs", String.join(",", now)); v.refresh(); });
                    }
                    String[] clocks = clockNames();
                    v.note(getString(R.string.t_clock));
                    for (int i = 0; i < 3; i++) { int k = i; v.option(clocks[i], null, set.num("clock", 0, 3) == i, () -> { set.set("clock", k); v.refresh(); }); }
                    break;
                case 5:
                    v.title(getString(R.string.s_touch_how), null);
                    for (int i = 0; i < 3; i++) { int k = i; v.option(touchNames()[i], getString(TOUCH_ABOUT[i]), desktop.gestures.mode.ordinal() == i, () -> { set.set("touch", k); applyPrefs(); v.refresh(); }); }
                    break;
                case 6:
                    v.title(getString(R.string.s_which_programs), getString(R.string.s_add_later));
                    int[] about = {R.string.s_p_claude, R.string.s_p_vscode, R.string.s_p_browser, R.string.s_p_java};
                    for (int i = 0; i < PARTS.length; i++) { String k = PARTS[i]; boolean on = chosen().contains(k); v.option(partName(k), getString(about[i]), on, () -> { choose(k, !on); v.refresh(); }); }
                    break;
                default:
                    v.title(getString(R.string.s_smooth), getString(R.string.s_smooth_why));
                    boolean files = checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
                    v.task(getString(R.string.s_files), getString(R.string.s_files_why), files, getString(R.string.s_allow), () ->
                            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE}, 2));
                    boolean ready = !limited() && getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
                    if (getResources().getConfiguration().keyboard == android.content.res.Configuration.KEYBOARD_QWERTY)
                        v.task(getString(R.string.s_command_keys), getString(R.string.s_command_why), CommandKey.works(set), getString(R.string.t_show_me_how), keyboard::commandHelp);
                    v.task(getString(R.string.t_keep_it_running), getString(ready ? R.string.t_all_set : R.string.t_needs_a_setting), ready, getString(R.string.t_show_me_how), MainActivity.this::killerHelp);
            }
        }
    }
    private void namePage(SetupView v) {
        v.title(getString(R.string.s_call_you), getString(R.string.s_name_why));
        android.widget.EditText[] login = new android.widget.EditText[1];
        TextView[] rule = new TextView[1];
        boolean[] own = {!set.get("login", "").isEmpty() && !set.get("login", "").equals(Account.suggest(set.name())), false};
        v.field(getString(R.string.s_name), set.name(), "", n -> {
            set.set("name", n);
            // Follow the name until the person edits the account themselves.
            if (!own[0]) { own[1] = true; login[0].setText(Account.suggest(n)); own[1] = false; }
        }).setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        login[0] = v.field(getString(R.string.s_account), set.login(), Account.DEFAULT, l -> {
            if (!own[1]) own[0] = true;
            boolean ok = Account.valid(l);
            if (ok) set.set("login", l);
            v.allowNext(ok);
            if (rule[0] != null) rule[0].setTextColor(ok ? Ui.SOFT : 0xffe5484d);
        });
        rule[0] = v.note(getString(R.string.s_account_rule));
    }
    private void editAccount() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(8), dp(24), 0);
        String[] v = {set.name(), set.login()};
        box.addView(Ui.text(this, getString(R.string.s_name), 14, Ui.SOFT));
        box.addView(SetupView.edit(this, v[0], "", s -> v[0] = s), new LinearLayout.LayoutParams(-1, dp(50)));
        TextView l = Ui.text(this, getString(R.string.s_account), 14, Ui.SOFT);
        l.setPadding(0, dp(14), 0, 0);
        box.addView(l);
        box.addView(SetupView.edit(this, v[1], Account.DEFAULT, s -> v[1] = s), new LinearLayout.LayoutParams(-1, dp(50)));
        TextView rule = Ui.text(this, getString(R.string.s_account_rule), 13, Ui.SOFT);
        rule.setPadding(0, dp(8), 0, 0);
        box.addView(rule);
        AlertDialog d = new AlertDialog.Builder(this).setTitle(R.string.s_name_account).setView(box).setPositiveButton(R.string.t_ok, null).setNegativeButton(R.string.t_cancel, null).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            if (!Account.valid(v[1])) { rule.setTextColor(0xffe5484d); return; }
            set.set("name", v[0]);
            set.set("login", v[1]);
            d.dismiss();
            fillSettings();
        });
    }
    private String[] clockNames() { return new String[]{getString(R.string.t_follow_the_device), getString(R.string.t_12_hour), getString(R.string.t_24_hour)}; }

    // ---- settings ----

    private void openSettings() { over.gone(); fillSettings(); settings.reveal(); }
    private String[] themes() { return new String[]{getString(R.string.t_follow_the_device), getString(R.string.t_light), getString(R.string.t_dark)}; }
    private static Bitmap[] papers;
    private Bitmap[] papers() {
        if (papers != null) return papers;
        Bitmap[] b = new Bitmap[Prefs.PAPERS.length];
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inSampleSize = 16;
        for (int i = 0; i < b.length - 1; i++) try (java.io.InputStream in = getAssets().open("guest/look/" + Prefs.PAPERS[i] + ".jpg")) { b[i] = android.graphics.BitmapFactory.decodeStream(in, null, o); }
        catch (java.io.IOException e) { b[i] = null; }
        return papers = b;
    }
    private void look(String key, int v) { set.set(key, v); LinuxService.look(this); }

    /** 0 = main page, 1 gestures, 2 shortcuts, 3 keyboard, 4 short forms, 5 corners: what to rebuild when something changed underneath. */
    int settingsPage;
    void refillSettings() {
        switch (settingsPage) {
            case 1: openGestureMap(); break; case 2: keyboard.shortcuts(); break; case 3: keyboard.main(); break;
            case 4: keyboard.snippets(); break; case 5: openCorners(); break; default: fillSettings();
        }
    }
    private void openCorners() {
        settingsPage = 5;
        settings.begin(getString(R.string.s_corners), this::fillSettings);
        settings.section(getString(R.string.s_corners_how));
        String[] names = new String[CORNERS.length];
        for (int i = 0; i < names.length; i++) names[i] = actionName(CORNERS[i]);
        int[] where = {R.string.s_top_left, R.string.s_top_right, R.string.s_bottom_left, R.string.s_bottom_right};
        for (int i = 0; i < 4; i++) { int k = i; settings.choice(getString(where[i]), null, names, set.num("corner" + i, 0, names.length), v -> set.set("corner" + k, v)); }
    }
    private void backup(String what) {
        if (LinuxService.state(this) != State.RUNNING) { toast(getString(R.string.s_start_first)); return; }
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) { toast(getString(R.string.s_files_why)); return; }
        new AlertDialog.Builder(this).setTitle(what.equals("create") ? R.string.s_backup : R.string.s_restore).setMessage(what.equals("create") ? R.string.s_backup_about : R.string.s_restore_about)
                .setPositiveButton(R.string.t_continue, (d, i) -> { settings.hide(); hud.show(getString(R.string.t_getting_ready)); LinuxService.act("backup " + what); }).setNegativeButton(R.string.t_cancel, null).show();
    }
    void fillSettings() {
        settingsPage = 0;
        settings.begin(getString(R.string.t_settings));
        settings.section(getString(R.string.s_user));
        settings.with(R.drawable.i_user).action(getString(R.string.s_name_account), (set.name().isEmpty() ? "" : set.name() + " · ") + set.login() + "\n" + getString(R.string.s_next_start), this::editAccount);
        settings.with(R.drawable.i_again).action(getString(R.string.s_setup_again), null, () -> { settings.hide(); set.set("setupOpen", true); set.set("setupPage", 0); setup.start(0); });
        settings.section(getString(R.string.t_appearance));
        settings.with(R.drawable.i_mode).choice(getString(R.string.t_mode), null, themes(), set.num("theme", 0, 3), i -> { set.set("theme", i); restyle(); });
        settings.with(R.drawable.i_drop).colors(getString(R.string.t_accent_color), Prefs.ACCENTS, set.num("accent", 0, Prefs.ACCENTS.length), i -> { set.set("accent", i); restyle(); });
        settings.with(R.drawable.i_picture).pictures(getString(R.string.t_wallpaper), papers(), java.util.Arrays.asList(Prefs.PAPERS).indexOf(set.paper()), i -> {
            if (Prefs.PAPERS[i].equals("custom")) { pickWallpaper(); return; }
            look("paper", i);
            fillSettings();
        });
        settings.with(R.drawable.i_size).choice(getString(R.string.t_display_size), getString(R.string.t_text_size_follows_at_the_next), scaleNames(), scale(), i -> { set.set("scale", i); applyPrefs(); });
        settings.with(R.drawable.i_sun).toggle(getString(R.string.s_awake), getString(R.string.s_awake_why), set.on("awake", false), on -> { set.set("awake", on); refresh(); });
        settings.with(R.drawable.i_spark).toggle(getString(R.string.t_visual_effects), getString(R.string.t_shadows_and_transparency_turn_off_if_2), set.on("effects", true), on -> { set.set("effects", on); LinuxService.look(this); });
        settings.with(R.drawable.i_moon).choice(getString(R.string.s_night), getString(R.string.s_night_why), new String[]{getString(R.string.s_off), getString(R.string.s_on), getString(R.string.s_night_auto)}, set.num("night", 0, 3), i -> { set.set("night", i); over.tick(); });
        settings.section(getString(R.string.t_dock_and_windows));
        settings.with(R.drawable.i_dock).choice(getString(R.string.t_dock_position), null, new String[]{getString(R.string.t_bottom), getString(R.string.t_left), getString(R.string.t_right)}, set.num("dock", 0, 3), i -> look("dock", i));
        settings.with(R.drawable.i_hide).choice(getString(R.string.t_hide_the_dock), null, new String[]{getString(R.string.t_never), getString(R.string.t_when_a_window_covers_it), getString(R.string.t_always)}, set.num("dockhide", 1, 3), i -> look("dockhide", i));
        settings.with(R.drawable.i_buttons).choice(getString(R.string.t_window_buttons), null, new String[]{getString(R.string.t_left), getString(R.string.t_right)}, set.on("buttonsRight", false) ? 1 : 0, i -> { set.set("buttonsRight", i == 1); LinuxService.look(this); });
        settings.with(R.drawable.i_corner).action(getString(R.string.s_corners), getString(R.string.s_corners_why), this::openCorners);
        settings.with(R.drawable.i_search).choice(getString(R.string.s_engine), null, Tools.ENGINES, set.num("engine", 0, Tools.ENGINES.length), i -> set.set("engine", i));
        settings.section(getString(R.string.t_touch));
        settings.with(R.drawable.i_touch).choice(getString(R.string.t_one_finger_swipe), getString(R.string.t_press_and_hold_then_move_always), touchNames(), desktop.gestures.mode.ordinal(), i -> { set.set("touch", i); applyPrefs(); });
        settings.with(R.drawable.i_fingers).toggle(getString(R.string.t_three_and_four_finger_gestures), getString(R.string.t_switch_and_arrange_windows_copy_and), set.on("multi", true), on -> { set.set("multi", on); applyPrefs(); });
        settings.with(R.drawable.i_settings).action(getString(R.string.t_customize_gestures), getString(R.string.t_choose_what_each_gesture_does), this::openGestureMap);
        settings.with(R.drawable.i_learn).action(getString(R.string.t_learn_the_gestures), getString(R.string.t_practice_them_yourself), this::openGuide);
        settings.with(R.drawable.i_vibrate).toggle(getString(R.string.t_vibration_feedback), null, set.on("haptics", true), on -> { set.set("haptics", on); applyPrefs(); });
        settings.section(getString(R.string.t_language_and_input));
        String[] langs = Prefs.LANG_NAMES.clone();
        langs[0] = getString(R.string.t_follow_the_device);
        settings.with(R.drawable.i_globe).choice(getString(R.string.t_language), getString(R.string.t_the_desktop_changes_at_the_next), langs, Math.max(0, java.util.Arrays.asList(Prefs.LANGS).indexOf(set.get("lang", ""))), i -> { set.set("lang", Prefs.LANGS[i]); LinuxService.recheck(getApplicationContext()); getIntent().putExtra("settings", true); recreate(); });
        settings.with(R.drawable.i_keyboard).action(getString(R.string.t_keyboard), getString(R.string.s_keyboard_about), keyboard::main);
        settings.with(R.drawable.i_clock).choice(getString(R.string.t_clock), null, clockNames(), set.num("clock", 0, 3), i -> look("clock", i));
        settings.section(getString(R.string.t_device));
        settings.with(R.drawable.i_home).toggle(getString(R.string.t_use_orva_as_the_home_screen), getString(R.string.t_orva_opens_when_you_turn_on), homeMode(), this::setHome);
        settings.with(R.drawable.i_play).toggle(getString(R.string.t_start_automatically_as_home_screen), null, set.on("autostart", true), on -> set.set("autostart", on));
        settings.with(R.drawable.i_shield).action(getString(R.string.t_keep_it_running), limited() ? getString(R.string.t_needs_a_setting) : getString(R.string.t_all_set), this::killerHelp);
        settings.section(getString(R.string.t_manage));
        settings.with(R.drawable.i_add).action(getString(R.string.t_add_programs), "Claude, VS Code, Firefox, Java", this::addParts);
        settings.with(R.drawable.i_archive).action(getString(R.string.s_backup), getString(R.string.s_backup_why), () -> backup("create"));
        settings.with(R.drawable.i_again).action(getString(R.string.s_restore), null, () -> backup("restore"));
        settings.with(R.drawable.i_copy).action(getString(R.string.t_copy_activity_log), getString(R.string.t_paste_it_into_a_message_when), this::copyLog);
        State s = LinuxService.state(this);
        if (s == State.OFF || s == State.FAILED || s == State.NOT_INSTALLED) settings.with(R.drawable.i_erase).action(getString(R.string.t_erase_and_start_over), getString(R.string.t_deletes_all_installed_programs_and_projects), this::confirmErase);
        settings.with(R.drawable.i_info).action(getString(R.string.t_about_orva), version(), this::about);
    }

    private String actionName(Action a) {
        if (a == null) return getString(R.string.t_nothing);
        switch (a) {
            case SWITCHER: return getString(R.string.t_all_windows);
            case SHOW_DESKTOP: return getString(R.string.t_desktop);
            case NEXT_WINDOW: return getString(R.string.t_next_window);
            case PREV_WINDOW: return getString(R.string.t_previous_window);
            case COPY: return getString(R.string.t_copy);
            case PASTE: return getString(R.string.t_paste);
            case UNDO: return getString(R.string.t_undo);
            case SNAP_LEFT: return getString(R.string.t_left_half);
            case SNAP_RIGHT: return getString(R.string.t_right_half);
            case MAXIMIZE: return getString(R.string.t_maximize);
            case MINIMIZE: return getString(R.string.t_minimize);
            case SEARCH: return cmdName(Keys.Cmd.SEARCH);
            case CONTROL: return cmdName(Keys.Cmd.CONTROL);
            case SPACE_NEXT: return cmdName(Keys.Cmd.SPACE_NEXT);
            case SPACE_PREV: return cmdName(Keys.Cmd.SPACE_PREV);
            case SHOT: return cmdName(Keys.Cmd.SHOT);
            case SHOT_AREA: return cmdName(Keys.Cmd.SHOT_AREA);
            case CLIPS: return cmdName(Keys.Cmd.CLIPS);
            case EMOJI: return cmdName(Keys.Cmd.EMOJI);
            case HIDE: return cmdName(Keys.Cmd.HIDE);
            default: return getString(R.string.t_menu);
        }
    }
    private void openGestureMap() {
        settingsPage = 1;
        settings.begin(getString(R.string.t_customize_gestures), this::fillSettings);
        String[] names = {getString(R.string.t_swipe_up), getString(R.string.t_swipe_down), getString(R.string.t_swipe_left), getString(R.string.t_swipe_right), getString(R.string.t_pinch), getString(R.string.t_spread), getString(R.string.t_double_tap)};
        Action[] three = {Action.SWITCHER, Action.SHOW_DESKTOP, Action.NEXT_WINDOW, Action.PREV_WINDOW, Action.COPY, Action.PASTE, Action.UNDO};
        Action[] four = {Action.MAXIMIZE, Action.MINIMIZE, Action.SNAP_LEFT, Action.SNAP_RIGHT, Action.LAUNCHER};
        settings.section(getString(R.string.t_three_fingers));
        for (int i = 0; i < three.length; i++) gestureRow(names[i], three[i]);
        settings.section(getString(R.string.t_four_fingers));
        for (int i = 0; i < four.length; i++) gestureRow(names[i], four[i]);
        settings.section(getString(R.string.t_manage));
        settings.action(getString(R.string.t_restore_defaults), null, () -> {
            SharedPreferences.Editor e = prefs.edit();
            for (Action a : Action.values()) e.remove("g_" + a.name());
            e.apply();
            openGestureMap();
        });
    }
    private void gestureRow(String name, Action natural) {
        Action[] all = Action.values();
        String[] names = new String[all.length + 1];
        names[0] = actionName(null);
        int now = 0;
        for (int i = 0; i < all.length; i++) { names[i + 1] = actionName(all[i]); if (all[i] == set.mapped(natural)) now = i + 1; }
        settings.choice(name, null, names, now, i -> set.set("g_" + natural.name(), i == 0 ? "" : all[i - 1].name()));
    }

    String inputNames() {
        StringBuilder b = new StringBuilder("English");
        java.util.List<String> on = java.util.Arrays.asList(set.inputs().split(","));
        for (int i = 0; i < Prefs.INPUTS.length; i++) if (on.contains(Prefs.INPUTS[i])) b.append(", ").append(Prefs.INPUT_NAMES[i]);
        return b.toString();
    }
    void chooseInputs() {
        State s = LinuxService.state(this);
        if (s != State.OFF && s != State.FAILED && s != State.NOT_INSTALLED) { toast(getString(R.string.t_shut_down_the_desktop_first)); return; }
        java.util.List<String> had = java.util.Arrays.asList(set.inputs().split(","));
        boolean[] on = new boolean[Prefs.INPUTS.length];
        for (int i = 0; i < on.length; i++) on[i] = had.contains(Prefs.INPUTS[i]);
        new AlertDialog.Builder(this).setTitle(getString(R.string.t_input_languages)).setMultiChoiceItems(Prefs.INPUT_NAMES, on, (d, i, v) -> on[i] = v)
                .setPositiveButton(getString(R.string.t_ok), (d, x) -> {
                    StringBuilder b = new StringBuilder();
                    boolean more = false;
                    for (int i = 0; i < on.length; i++) if (on[i]) { b.append(b.length() > 0 ? "," : "").append(Prefs.INPUTS[i]); more |= !had.contains(Prefs.INPUTS[i]); }
                    set.set("inputs", b.toString());
                    if (more && s != State.NOT_INSTALLED) { settings.hide(); install(); } else keyboard.main();
                }).setNegativeButton(getString(R.string.t_cancel), null).show();
    }

    private void pickWallpaper() {
        if (LinuxService.setupVersion(this) == 0) { toast(getString(R.string.t_you_can_choose_one_after_installing)); return; }
        try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 7); }
        catch (ActivityNotFoundException e) { toast(getString(R.string.t_this_device_cannot_open_it)); }
    }
    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (code != 7 || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri u = data.getData();
        new Thread(() -> {
            boolean ok = false;
            try {
                // Decode and store as JPEG: the desktop then never sees odd formats or huge pictures.
                Bitmap b = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(getContentResolver(), u), (d, info, src) -> {
                    int big = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    if (big > 2800) d.setTargetSampleSize((big + 2799) / 2800);
                    d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                });
                try (java.io.OutputStream o = new java.io.FileOutputStream(LinuxService.wallpaper(this))) { ok = b.compress(Bitmap.CompressFormat.JPEG, 90, o); }
            } catch (java.io.IOException | RuntimeException e) { android.util.Log.w("ORVA", "wallpaper", e); }
            boolean done = ok;
            main.post(() -> {
                if (isDestroyed()) return;
                if (!done) { toast(getString(R.string.t_this_picture_cannot_be_used)); return; }
                // Leaving the old picture first makes the desktop reload a file of the same name.
                look("paper", 0);
                main.postDelayed(() -> { look("paper", Prefs.PAPERS.length - 1); if (settings.open()) fillSettings(); }, 1500);
            });
        }, "wallpaper").start();
    }

    private ComponentName homeAlias() { return new ComponentName(this, "dev.tabdesk.Home"); }
    private boolean homeMode() { return getPackageManager().getComponentEnabledSetting(homeAlias()) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED; }
    private void setHome(boolean on) {
        getPackageManager().setComponentEnabledSetting(homeAlias(), on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        if (!on) { toast(getString(R.string.t_your_previous_home_screen_is_back)); return; }
        new AlertDialog.Builder(this).setTitle(getString(R.string.t_choose_orva_as_the_home_app))
                .setMessage(getString(R.string.t_on_the_next_screen_set_the))
                .setPositiveButton(getString(R.string.t_choose), (d, i) -> open(new Intent(Settings.ACTION_HOME_SETTINGS)))
                .setNegativeButton(getString(R.string.t_later), null).show();
    }
    private boolean isDefaultHome() {
        ResolveInfo r = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo.packageName.equals(getPackageName());
    }

    /** Android 12+ kills an app's programs above 32 unless this developer option is off. True = still limited. */
    boolean limited() {
        if (Build.VERSION.SDK_INT < 31) return false;
        try { return !"false".equals(Settings.Global.getString(getContentResolver(), "settings_enable_monitor_phantom_procs")); }
        catch (SecurityException e) { return true; }
    }
    private void killerHelp() {
        boolean dev = Settings.Global.getInt(getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1;
        boolean battery = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()), limit = limited();
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(getString(R.string.t_keep_it_running))
                .setMessage(getString(R.string.t_android_ends_an_app_s_programs) + "\n\n"
                        + (battery ? "✓ " : "1. ") + getString(R.string.t_unrestricted_battery_use) + (battery ? " " + getString(R.string.t_done) : "") + "\n\n"
                        + (limit ? "2. " : "✓ ") + getString(R.string.t_turn_off_the_child_process_limit) + (limit ? "\n" + (dev
                        ? getString(R.string.t_in_developer_options_turn_on_disable)
                        : getString(R.string.t_developer_options_must_be_enabled_first)) : " " + getString(R.string.t_done)));
        if (limit) b.setPositiveButton(dev ? getString(R.string.t_open_developer_options) : getString(R.string.t_open_about_device), (d, i) ->
                open(new Intent(dev ? Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS : Settings.ACTION_DEVICE_INFO_SETTINGS)));
        if (!battery) b.setNeutralButton(getString(R.string.t_allow_battery_use), (d, i) ->
                open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))));
        b.setNegativeButton(getString(R.string.t_close), null).show();
    }

    private void copyLog() {
        String l = LinuxService.savedLog(this);
        if (l.isEmpty()) { toast(getString(R.string.t_there_is_no_log_yet)); return; }
        if (l.length() > 30000) l = l.substring(l.length() - 30000);
        String head = "ORVA " + version() + " / " + Build.MODEL + " / Android " + Build.VERSION.RELEASE + "\n";
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("log", head + l));
        toast(getString(R.string.t_activity_log_copied));
    }
    private void confirmErase() {
        new AlertDialog.Builder(this).setTitle(getString(R.string.t_erase_everything))
                .setMessage(getString(R.string.t_all_programs_projects_and_sign_ins))
                .setPositiveButton(getString(R.string.t_erase), (d, i) -> {
                    settings.hide();
                    LinuxService.erase(getApplicationContext());
                })
                .setNegativeButton(getString(R.string.t_cancel), null).show();
    }
    private String version() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException e) { return "?"; }
    }
    private void about() {
        new AlertDialog.Builder(this).setTitle("ORVA " + version())
                .setMessage("Beyond the mobile\n\n" + getString(R.string.t_included_open_source) + "\n• PRoot (GPL-2.0) github.com/termux/proot\n• talloc (LGPL-3.0) talloc.samba.org\n"
                        + "• libandroid-shmem (BSD-3-Clause) github.com/termux/libandroid-shmem\n• XZ for Java (0BSD) tukaani.org\n"
                        + "• Debian (/usr/share/doc) debian.org\n\n" + getString(R.string.t_vs_code_claude_firefox_and_others))
                .setPositiveButton(getString(R.string.t_ok), null).show();
    }
    void open(Intent i) { try { startActivity(i); } catch (ActivityNotFoundException | SecurityException e) { toast(getString(R.string.t_this_device_cannot_open_it)); } }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    /** The desktop's own settings icon was opened. */
    public void openFromDesktop() { if (!overlay()) openSettings(); }
    public void openLink(Uri u) {
        // Android only lets a visible app open another one; otherwise leave the link on the clipboard.
        if (hasWindowFocus()) open(new Intent(Intent.ACTION_VIEW, u));
        else getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("link", u.toString()));
    }

    // ---- desktop host ----

    @Override public void onPainted() { refresh(); }
    @Override public void onConnected() { shareClipboard(); desktop.requestFocus(); refresh(); }
    @Override public void onDisconnected() {
        if (isFinishing() || isDestroyed()) return;
        // The session may still be coming up, or ending: look again shortly.
        main.postDelayed(() -> { if (!isDestroyed() && hasWindowFocus()) refresh(); }, 700);
    }
    @Override public void onDesktopClipboard(String t) {
        // Android passes clips through a small channel; a very long one would crash the app.
        if (t.length() > 200_000) { hud.show(getString(R.string.s_copy_too_long)); return; }
        Tools.remember(t);
        toClipboard(t);
    }
    void toClipboard(String t) {
        try { Clip.android = t; getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("ORVA", t)); }
        catch (RuntimeException e) { hud.show(getString(R.string.s_copy_too_long)); }
    }
    private void shareClipboard() {
        ClipData c = getSystemService(ClipboardManager.class).getPrimaryClip();
        if (c != null && c.getItemCount() > 0) {
            CharSequence s = c.getItemAt(0).coerceToText(this);
            if (s == null || s.toString().equals(Clip.android)) return; // nothing new: the desktop may hold something newer
            Clip.android = s.toString();
            // Password managers mark what must not be kept.
            android.os.PersistableBundle x = c.getDescription().getExtras();
            if (x == null || !x.getBoolean("android.content.extra.IS_SENSITIVE", false)) Tools.remember(s.toString());
            desktop.sendClipboard(s.toString());
        }
    }
    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (!f) { desktop.releaseAll(); return; }
        if (setup.open() && set.num("setupPage", 0, 8) == 7) setup.refresh();
        if (settings.open()) refillSettings(); // something may have changed in the system settings
        if (LinuxService.state(this) == State.RUNNING) { immersive(true); if (desktop.connected()) shareClipboard(); else refresh(); }
    }
    private void immersive(boolean on) {
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        getWindow().getDecorView().setSystemUiVisibility(!on ? View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | (Ui.light ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0) : View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_ESCAPE && overlay()) { desktop.watch(e); if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) closeOverlays(); return true; }
        if (typing()) {
            if (desktop.handleKey(e)) { lonely(e); return true; }
        } else {
            desktop.watch(e);
            if (desktop.leftover(e)) return true;
        }
        // As the command key Caps Lock must not turn on capitals in our own fields; Android switches it all the same.
        if (!desktop.keys.capsKept() && e.isCapsLockOn()) e = new KeyEvent(e.getDownTime(), e.getEventTime(), e.getAction(), e.getKeyCode(), e.getRepeatCount(), e.getMetaState() & ~KeyEvent.META_CAPS_LOCK_ON, e.getDeviceId(), e.getScanCode(), e.getFlags(), e.getSource());
        return super.dispatchKeyEvent(e);
    }
    /** The command key went down and up and nothing came with it: most likely Android kept the other key. Says so once. */
    private void lonely(KeyEvent e) {
        boolean meta = Keys.role(e.getKeyCode()) == Keys.META;
        if (!meta) { metaAt = 0; return; }
        if (e.getAction() == KeyEvent.ACTION_DOWN) { if (e.getRepeatCount() == 0) metaAt = e.getEventTime(); return; }
        if (metaAt == 0 || e.getEventTime() - metaAt < 150 || CommandKey.works(set) || set.on("metaTold", false) || desktop.keys.map(e.getKeyCode()) != e.getKeyCode()) return;
        set.set("metaTold", true);
        keyboard.commandHelp();
    }
    private long metaAt;
    @Override public void onBackPressed() {
        if (closeOverlays()) return;
        if (isDefaultHome()) return; // there is nothing behind the home screen
        if (LinuxService.state(this) == State.RUNNING) moveTaskToBack(true); else super.onBackPressed();
    }
}
