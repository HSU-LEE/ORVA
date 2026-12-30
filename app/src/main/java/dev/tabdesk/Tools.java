package dev.tabdesk;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.StatFs;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import dev.tabdesk.linux.Catalog;
import dev.tabdesk.linux.LinuxService;
import dev.tabdesk.linux.Win;
import dev.tabdesk.ui.KeyStrip;
import dev.tabdesk.ui.PanelView;
import dev.tabdesk.ui.PickerView;
import dev.tabdesk.ui.SearchView;
import dev.tabdesk.ui.SearchView.Item;
import dev.tabdesk.ui.ShotView;
import dev.tabdesk.ui.Ui;

/** Search, control centre, pictures of the screen, earlier copies and emoji: what lies over the desktop. */
final class Tools {
    private final MainActivity a;
    private final Prefs set;
    private final DesktopView desktop;
    private final SearchView search;
    private final PanelView panel;
    private final PickerView picker;
    private final ShotView area;
    final KeyStrip strip;
    private LinearLayout card; // the picture just taken

    Tools(MainActivity a, Prefs set, DesktopView desktop, FrameLayout root) {
        this.a = a; this.set = set; this.desktop = desktop;
        FrameLayout.LayoutParams all = new FrameLayout.LayoutParams(-1, -1);
        root.addView(area = new ShotView(a, this::closed), all);
        root.addView(panel = new PanelView(a, this::closed), all);
        root.addView(picker = new PickerView(a, this::closed), all);
        root.addView(search = new SearchView(a, this::find, this::closed), all);
        strip = new KeyStrip(a, new KeyStrip.Out() {
            @Override public void key(int keysym) { desktop.tap(keysym); }
            @Override public void modifier(int bit) { a.arm(bit); }
        });
        if (brightness >= 0) shine();
        root.addView(strip, new FrameLayout.LayoutParams(-1, dp(48), Gravity.BOTTOM));
    }
    private int dp(float v) { return Ui.dp(a, v); }
    private String s(int id) { return a.getString(id); }
    private void closed() { desktop.requestFocus(); }
    View[] padded() { return new View[]{search, panel, picker}; }
    boolean open() { return search.open() || panel.open() || picker.open() || area.open(); }
    boolean close() {
        gone();
        if (!open()) return false;
        search.hide(); panel.hide(); picker.hide(); area.hide();
        return true;
    }

    // ---- search ----

    private static Catalog catalog;
    private static List<ResolveInfo> apps;
    void search() {
        close();
        File root = LinuxService.root(a);
        Catalog c = new Catalog(root, LinuxService.login(a));
        if (catalog == null) catalog = c;
        search.show();
        Locale l = a.getResources().getConfiguration().getLocales().get(0);
        new Thread(() -> {
            c.load(l);
            List<ResolveInfo> found = a.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
            a.main.post(() -> { catalog = c; apps = found; if (search.open()) search.fill(); });
        }, "catalog").start();
    }
    static final String[] ENGINES = {"Google", "Bing", "DuckDuckGo", "Naver", "Baidu"};
    private static final String[] ENGINE_URLS = {"https://www.google.com/search?q=", "https://www.bing.com/search?q=", "https://duckduckgo.com/?q=", "https://search.naver.com/search.naver?query=", "https://www.baidu.com/s?wd="};

    private List<Item> find(String q) {
        List<Item> out = new ArrayList<>();
        if (q.isEmpty()) return out;
        String sum = Calc.of(q);
        if (sum != null) out.add(new Item(null, R.drawable.i_calc, sum, s(R.string.s_copy_result), null, () -> { a.toClipboard(sum); desktop.sendClipboard(sum); a.hud.show(s(R.string.t_copy)); }));
        String low = q.toLowerCase(Locale.ROOT);
        if (catalog != null) for (Catalog.Entry e : catalog.find(q, true, 5)) out.add(new Item(picture(e.icon), R.drawable.i_windows, e.name, e.about, null, () -> LinuxService.act("open " + e.path)));
        int n = 0;
        for (Keys.Cmd c : Keys.Cmd.values()) {
            if (c == Keys.Cmd.SEARCH || n >= 4 || !a.cmdName(c).toLowerCase(Locale.ROOT).contains(low)) continue;
            n++;
            out.add(new Item(null, R.drawable.i_keyboard, a.cmdName(c), null, Keys.label(desktop.keys.chordOf(c)), () -> a.run(c)));
        }
        n = 0;
        PackageManager pm = a.getPackageManager();
        if (apps != null) for (ResolveInfo r : apps) {
            String name = r.loadLabel(pm).toString();
            if (n >= 3 || !name.toLowerCase(Locale.ROOT).contains(low) || r.activityInfo.packageName.equals(a.getPackageName())) continue;
            n++;
            out.add(new Item(r.loadIcon(pm), 0, name, "Android", null, () -> a.open(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(r.activityInfo.packageName, r.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))));
        }
        if (catalog != null && q.length() > 1) for (Catalog.Entry e : catalog.find(q, false, 8)) out.add(new Item(null, R.drawable.i_file, e.name, e.about, null, () -> LinuxService.act("open " + e.path)));
        int engine = set.num("engine", 0, ENGINES.length);
        out.add(new Item(null, R.drawable.i_globe, a.getString(R.string.s_search_web, q), ENGINES[engine], null, () -> LinuxService.act("open " + ENGINE_URLS[engine] + Uri.encode(q))));
        return out;
    }
    private Drawable picture(File f) {
        if (f == null) return null;
        Bitmap b = BitmapFactory.decodeFile(f.getPath());
        return b == null ? null : new BitmapDrawable(a.getResources(), b);
    }

    // ---- control centre ----

    void panel() { gone(); search.hide(); picker.hide(); fillPanel(); panel.reveal(); }
    private void fillPanel() {
        panel.begin();
        panel.tile(R.drawable.i_mode, s(R.string.t_dark), null, !set.light(), () -> { set.set("theme", set.light() ? 2 : 1); a.restyle(); });
        int night = set.num("night", 0, 3);
        panel.tile(R.drawable.i_moon, s(R.string.s_night), night == 2 ? s(R.string.s_night_auto) : null, warm() > 0, () -> { set.set("night", warm() > 0 ? 0 : 1); tick(); fillPanel(); });
        boolean quiet = set.on("quiet", false);
        panel.tile(R.drawable.i_quiet, s(R.string.s_quiet), null, quiet, () -> { set.set("quiet", !quiet); fillPanel(); });
        boolean awake = set.on("awake", false);
        panel.tile(R.drawable.i_sun, s(R.string.s_awake), null, awake, () -> { set.set("awake", !awake); a.refresh(); fillPanel(); });
        panel.tile(R.drawable.i_wifi, "Wi-Fi", null, false, () -> a.open(new Intent(Build.VERSION.SDK_INT >= 29 ? Settings.Panel.ACTION_INTERNET_CONNECTIVITY : Settings.ACTION_WIFI_SETTINGS)));
        panel.tile(R.drawable.i_bluetooth, "Bluetooth", null, false, () -> a.open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        panel.tile(R.drawable.i_camera, a.cmdName(Keys.Cmd.SHOT_AREA), null, false, this::shotArea);
        panel.tile(R.drawable.i_copy, a.cmdName(Keys.Cmd.CLIPS), null, false, this::clips);
        float b = a.getWindow().getAttributes().screenBrightness;
        int system = Settings.System.getInt(a.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128) * 100 / 255;
        panel.slider(R.drawable.i_sun, s(R.string.s_brightness), 100, b < 0 ? Math.min(100, system) : Math.round(b * 100), v -> {
            brightness = Math.max(0.02f, v / 100f);
            shine();
        });
        AudioManager am = a.getSystemService(AudioManager.class);
        panel.slider(R.drawable.i_volume, s(R.string.s_volume), am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), am.getStreamVolume(AudioManager.STREAM_MUSIC), v -> am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0));
        panel.note(usage());
        panel.notices(s(R.string.s_from_desktop), s(R.string.s_no_notices), s(R.string.s_clear), LinuxService.NOTICES, () -> { LinuxService.NOTICES.clear(); fillPanel(); });
    }
    private static float brightness = -1; // the device's own; ours lasts as long as the app
    private void shine() { WindowManager.LayoutParams lp = a.getWindow().getAttributes(); lp.screenBrightness = brightness; a.getWindow().setAttributes(lp); }
    private String usage() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        a.getSystemService(ActivityManager.class).getMemoryInfo(m);
        StatFs f = new StatFs(a.getFilesDir().getPath());
        float g = 1 << 30;
        // Android shows an app only its own processes, which is what the limit counts.
        File[] own = new File("/proc").listFiles((d, n) -> n.matches("\\d+"));
        int n = own == null ? 0 : Math.max(0, own.length - 1);
        return a.getString(R.string.s_usage, String.format(Locale.getDefault(), "%.1f / %.1f GB", (m.totalMem - m.availMem) / g, m.totalMem / g),
                String.format(Locale.getDefault(), "%.0f GB", f.getAvailableBytes() / g), a.limited() ? n + " / 32" : String.valueOf(n));
    }

    // ---- evening colours ----

    private float warm() {
        int n = set.num("night", 0, 3);
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return n == 1 || n == 2 && (h >= 21 || h < 7) ? 1 : 0;
    }
    private final Runnable minute = this::tick;
    void tick() {
        desktop.setWarm(warm());
        a.main.removeCallbacks(minute);
        if (set.num("night", 0, 3) == 2) a.main.postDelayed(minute, 60_000);
    }
    void stop() { a.main.removeCallbacks(minute); }
    void end() { for (Runnable x : new Runnable[]{minute, late, goOn, gone}) a.main.removeCallbacks(x); }

    // ---- earlier copies, emoji, short forms ----

    /** Kept in memory only: copied text may be a password. */
    private static final ArrayDeque<String> CLIPS = new ArrayDeque<>();
    static void remember(String t) {
        if (t.trim().isEmpty() || t.length() > 100_000) return;
        CLIPS.remove(t);
        CLIPS.addFirst(t);
        if (CLIPS.size() > 30) CLIPS.removeLast();
    }
    void clips() { gone(); search.hide(); panel.hide(); picker.lines(a.cmdName(Keys.Cmd.CLIPS), s(R.string.s_no_clips), new ArrayList<>(CLIPS), this::insert); }

    private static final String[] EMOJI = {
            "😀 😄 😁 😅 😂 🙂 😉 😊 😍 😘 😋 😎 🤩 🤔 🤨 😐 😏 🙄 😬 😌 😴 😷 🤒 🥳 😇 🥲 😢 😭 😤 😡 😱 😳 🤯 🥺 🤗 🤫",
            "👍 👎 👌 ✌️ 🤞 🤟 👋 🙌 👏 🙏 💪 👀 🧠 👤 👥 👨‍💻 👩‍💻 🤝 ✍️ 🫶 ☝️ 👇 👈 👉 ✋ 🖐️ 👊",
            "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 💔 💯 ✨ 🔥 ⭐ 🎉 🎁 🏆 🥇 ⚡ ☀️ 🌙 🌈 ☔ ❄️ 🌸 🌱 🌳 🌍",
            "💻 🖥️ ⌨️ 🖱️ 📱 🔋 🔌 💾 📷 🎧 🎵 📁 📂 📄 📝 📌 📎 ✂️ 🔍 🔒 🔑 🔧 🔨 ⚙️ 🧪 🧰 📦 🚀 🐛 🤖 💡 ⏰ 📅 📈 📉 📊",
            "✅ ❌ ⚠️ ❓ ❗ ⛔ 🚫 ➕ ➖ ➡️ ⬅️ ⬆️ ⬇️ 🔄 🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪ 🚧 🏁 💬 🔔 🔕",
            "☕ 🍵 🍺 🍷 🍎 🍌 🍓 🍞 🍕 🍔 🍜 🍣 🍚 🍰 🍫 🐶 🐱 🐻 🐼 🦊 🐧 🐢 🦉 🏠 🏢 🚗 ✈️"};
    void emoji() {
        gone();
        search.hide(); panel.hide();
        List<String> groups = new ArrayList<>(Arrays.asList(EMOJI));
        groups.add(0, set.get("emoji", ""));
        picker.grid(a.cmdName(Keys.Cmd.EMOJI), groups, e -> {
            List<String> last = new ArrayList<>(Arrays.asList(set.get("emoji", "").split(" ")));
            last.remove(e);
            last.remove("");
            last.add(0, e);
            set.set("emoji", String.join(" ", last.subList(0, Math.min(18, last.size()))));
            insert(e);
        });
    }
    private Runnable restore;
    private String hadText, hadPicture;
    /** Puts text where the cursor is, by way of the clipboard: that works in every program and with every input method. */
    void insert(String text) {
        if (restore == null) { hadText = Clip.desktop; hadPicture = Clip.picture; } else a.main.removeCallbacks(restore);
        desktop.sendClipboard(text);
        a.main.postDelayed(() -> LinuxService.act("insert"), 120);
        restore = () -> {
            restore = null;
            if (!text.equals(Clip.desktop)) return; // something new was copied meanwhile
            if (hadPicture != null) picture(hadPicture); else if (hadText != null && !hadText.equals(text)) desktop.sendClipboard(hadText);
        };
        a.main.postDelayed(restore, 8000); // normally much earlier, see inserted()
    }
    /** The desktop has pressed the paste key. The program fetches the text right after that. */
    void inserted() {
        a.main.postDelayed(desktop::resume, 150);
        if (restore == null) return;
        a.main.removeCallbacks(restore);
        a.main.postDelayed(restore, 1200);
    }
    private void picture(String path) { Clip.picture = path; Clip.desktop = null; Clip.ours = false; LinuxService.act("image " + path); }

    private String pending;
    private int typed;
    /** A short form was typed. Only when letters are really letters: the same keys spell something else in Hangul. */
    void expand(String text, int length) {
        pending = text;
        typed = length;
        desktop.pause(); // what is typed from now on belongs behind the text
        LinuxService.act("im");
        a.main.postDelayed(late, 900);
        a.main.removeCallbacks(goOn);
        a.main.postDelayed(goOn, 4000);
    }
    private final Runnable late = () -> inputMethod("?"), goOn = () -> desktopGoOn();
    private void desktopGoOn() { desktop.resume(); }
    void inputMethod(String name) {
        if (pending == null) return;
        a.main.removeCallbacks(late);
        String text = pending;
        pending = null;
        if (!name.isEmpty() && !name.startsWith("keyboard")) { desktop.tapNow(' '); desktop.resume(); return; }
        for (int i = 0; i < typed; i++) desktop.tapNow(KeyMap.BACKSPACE);
        insert(text + " ");
    }

    // ---- pictures of the screen ----

    void shotAll() { close(); keep(desktop.crop(0, 0, 1 << 14, 1 << 14, 1)); }
    void shotArea() {
        close();
        a.hud.show(s(R.string.s_draw_area));
        area.start(v -> { Rect r = desktop.toDesktop(v); keep(desktop.crop(r.left, r.top, r.width(), r.height(), 1)); });
    }
    void shotWindow() { close(); a.nextWindows("list", w -> { w.removeIf(x -> x.minimized); if (w.isEmpty()) a.hud.show(s(R.string.t_no_open_windows)); else keep(desktop.crop(w.get(0).x, w.get(0).y, w.get(0).w, w.get(0).h, 1)); }); }

    private void keep(Bitmap b) {
        if (b == null) return;
        String name = "screenshot-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + ".png";
        File dir = new File(LinuxService.home(a), "Pictures"), f = new File(dir, name);
        String inside = "/home/" + LinuxService.login(a) + "/Pictures/" + name;
        new Thread(() -> {
            boolean ok = false;
            dir.mkdirs();
            try (OutputStream o = Files.newOutputStream(f.toPath())) { ok = b.compress(Bitmap.CompressFormat.PNG, 100, o); } catch (IOException e) { android.util.Log.w("ORVA", "picture", e); }
            boolean done = ok;
            a.main.post(() -> {
                if (a.isDestroyed()) return;
                if (!done) { a.hud.show(s(R.string.s_shot_failed)); return; }
                picture(inside); // ready to paste, for instance into Claude
                show(b, f, inside);
            });
        }, "picture").start();
    }
    private void show(Bitmap b, File f, String inside) {
        gone();
        card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(10), dp(10), dp(10), dp(10));
        card.setBackground(Ui.shape(a, Ui.BAR, 20));
        card.setElevation(dp(12));
        ImageView v = new ImageView(a);
        v.setImageBitmap(b);
        v.setAdjustViewBounds(true);
        v.setMaxHeight(dp(150));
        v.setMaxWidth(dp(240));
        v.setContentDescription(s(R.string.s_saved_pictures));
        v.setOnClickListener(x -> { gone(); LinuxService.act("open " + inside); });
        card.addView(v, new LinearLayout.LayoutParams(dp(240), -2));
        card.addView(Ui.text(a, s(R.string.s_saved_pictures), 13, Ui.SOFT));
        dev.tabdesk.ui.Flow row = new dev.tabdesk.ui.Flow(a, 8);
        row.addView(Ui.button(a, s(R.string.s_open), false, x -> { gone(); LinuxService.act("open " + inside); }));
        row.addView(Ui.button(a, s(R.string.s_share), false, x -> { gone(); share(f); }));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(dp(240), -2);
        rp.topMargin = dp(8);
        card.addView(row, rp);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        at.setMargins(0, 0, dp(20), dp(20));
        a.root.addView(card, at);
        a.main.removeCallbacks(gone);
        a.main.postDelayed(gone, 6000);
    }
    private final Runnable gone = this::gone;
    void gone() { if (card != null) { a.root.removeView(card); card = null; } }
    private void share(File f) {
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, f.getName());
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            if (Build.VERSION.SDK_INT >= 29) v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ORVA");
            Uri u = a.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (u == null) throw new IOException("no place for it");
            try (OutputStream o = a.getContentResolver().openOutputStream(u)) { Files.copy(f.toPath(), o); }
            a.open(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null));
        } catch (IOException | RuntimeException e) { android.util.Log.w("ORVA", "share", e); a.hud.show(s(R.string.s_share_failed)); }
    }

    // ---- a program that hangs ----

    void forceQuit() {
        close();
        a.nextWindows("list all", w -> {
            if (w.isEmpty()) { a.hud.show(s(R.string.t_no_open_windows)); return; }
            String[] names = new String[w.size()];
            for (int i = 0; i < names.length; i++) { Win x = w.get(i); names[i] = Ui.appName(a, x.app) + "  ·  " + x.title; }
            int[] at = {0};
            new AlertDialog.Builder(a).setTitle(a.cmdName(Keys.Cmd.FORCE_QUIT)).setSingleChoiceItems(names, 0, (d, i) -> at[0] = i)
                    .setPositiveButton(a.cmdName(Keys.Cmd.FORCE_QUIT), (d, i) -> LinuxService.act("kill " + w.get(at[0]).id)).setNegativeButton(R.string.t_cancel, null).show();
        });
    }
}
