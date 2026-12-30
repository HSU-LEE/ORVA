package dev.tabdesk.linux;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

import org.tukaani.xz.XZInputStream;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import dev.tabdesk.Clip;
import dev.tabdesk.MainActivity;
import dev.tabdesk.Prefs;
import dev.tabdesk.R;

/** Owns the PRoot process: first-time install, then the desktop session. */
public class LinuxService extends Service {
    public enum State { NOT_INSTALLED, INSTALLING, FAILED, OFF, STARTING, RUNNING, STOPPING, ERASING }
    public interface Observer {
        void onLinux(State s, int step, int total, String text);
        void onWindows(List<Win> top);
        void onHint(String text);
        void onSpaces(int now, int count);
        /** The input method in use, such as "keyboard-us" or "hangul". */
        void onInputMethod(String name);
        /** New lines in {@link #log}; at most a few times a second. */
        void onLog();
    }

    private static LinuxService live;
    private final List<Win> wins = new ArrayList<>();

    public static final String INSTALL = "install", START = "start", STOP = "stop";
    private static final int SETUP = 9;
    /** Optional programs, in the order of setup.sh. */
    public static final String ALL_PARTS = "claude,browser,vscode,java";
    private static final String TAG = "TabDesk", CHANNEL = "session";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static State state;
    private static int step, total;
    private static String text = "";
    private static Observer observer;
    private static final StringBuilder LOG = new StringBuilder();

    private ProotCommand pc;
    private Process process;
    private PowerManager.WakeLock wake;
    /** An optional part that could not be installed, or null. */
    public static String skipped;

    public static State state(Context c) {
        if (state == null) state = upToDate(c) ? State.OFF : State.NOT_INSTALLED;
        return state;
    }
    public static void observe(Observer o) { observer = o; if (o != null && state != null) o.onLinux(state, step, total, text); }
    /** Only the screen that is registered can sign off; an older one ending late must not silence its successor. */
    public static void unobserve(Observer o) { if (observer == o) observer = null; }
    public static String log() { synchronized (LOG) { return LOG.toString(); } }
    /** Runs a window action in the desktop, such as "next" or "focus 123". See windows.sh. */
    public static void act(String action) {
        LinuxService s = live;
        if (s != null) s.toSession("act " + action);
    }
    /** The current log, or the one kept from the last run if this process is new. */
    public static String savedLog(Context c) {
        String now = log();
        if (!now.isEmpty()) return now;
        try { return read(new File(c.getFilesDir(), "last.log")); } catch (IOException e) { return ""; }
    }
    /** Deletes the whole Linux system. Returns at once; the state is ERASING until it is done. */
    public static void erase(Context app) {
        State s = state(app);
        if (s != State.OFF && s != State.FAILED && s != State.NOT_INSTALLED) return;
        set(State.ERASING, 0, 0, "");
        new Thread(() -> {
            File b = base(app);
            // First what makes it count as installed, so that being stopped half way leaves "not installed".
            new File(b, "installed").delete();
            new File(b, "unpacked").delete();
            deleteTree(b);
            skipped = null;
            set(State.NOT_INSTALLED, 0, 0, "");
        }, "erase").start();
    }
    /** What was installed: setup version, language, input languages and programs, one per line. */
    private static String stamp(Context c) {
        Prefs p = new Prefs(Prefs.localized(c));
        return SETUP + "\n" + Prefs.posix(Prefs.localized(c).getResources().getConfiguration().getLocales().get(0)) + "\n" + p.inputs() + "\n" + p.get("parts", ALL_PARTS);
    }
    /** True if nothing is missing. Things that are no longer wanted are no reason to install. */
    static boolean covers(String have, String want) {
        String[] h = have.trim().split("\n", -1), w = want.trim().split("\n", -1);
        if (h.length < 4 || w.length < 4 || !h[0].equals(w[0]) || !h[1].equals(w[1])) return h.length == 4 && have.trim().equals(want.trim());
        for (int i = 2; i < 4; i++) for (String x : w[i].split(",")) if (!x.isEmpty() && !Arrays.asList(h[i].split(",")).contains(x)) return false;
        return true;
    }
    public static File socket(Context c) { return new File(base(c), "run/x.sock"); }
    /** Which setup finished on this device: 0 = none. A newer app adds its new stages on top. */
    public static int setupVersion(Context c) {
        try { return Integer.parseInt(read(new File(base(c), "installed")).trim().split("\n")[0]); } catch (IOException | NumberFormatException e) { return 0; }
    }
    private static boolean upToDate(Context c) {
        try { return covers(read(new File(base(c), "installed")), stamp(c)); } catch (IOException e) { return false; }
    }
    /** Looks again whether something is to be installed, after the language or the wanted programs changed. */
    public static void recheck(Context c) {
        State s = state(c);
        if (s == State.OFF || s == State.NOT_INSTALLED) set(upToDate(c) ? State.OFF : State.NOT_INSTALLED, 0, 0, "");
    }
    private static File base(Context c) { return new File(c.getApplicationInfo().dataDir, "linux"); }

    public static void send(Context c, String action, int w, int h, int dpi) {
        Intent i = new Intent(c, LinuxService.class).setAction(action).putExtra("w", w).putExtra("h", h).putExtra("dpi", dpi);
        if (action.equals(STOP)) c.startService(i); else c.startForegroundService(i);
    }

    @Override protected void attachBaseContext(Context base) { super.attachBaseContext(Prefs.localized(base)); }
    /** Applies changed appearance settings to a running desktop. */
    public static void look(Context c) {
        try { new Prefs(c).writeDesktop(new File(base(c), "run")); } catch (IOException e) { Log.w(TAG, "look", e); return; }
        act("look");
    }
    /** The desktop's file system, and the person's folder in it as Android sees it. */
    public static File root(Context c) { return new File(base(c), "debian"); }
    public static File home(Context c) { return new File(root(c), "home/" + login(c)); }
    /** The account as it is now; a new name chosen in the settings only counts from the next start. */
    public static String login(Context c) {
        try { String l = Account.current(read(new File(root(c), "etc/passwd"))); if (l != null) return l; } catch (IOException e) { /* not installed yet */ }
        return new Prefs(c).login();
    }
    /** What programs said, newest first. */
    public static final List<dev.tabdesk.ui.PanelView.Notice> NOTICES = new ArrayList<>();
    public static File wallpaper(Context c) { return new File(base(c), "run/wallpaper"); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        live = this;
        pc = new ProotCommand(new File(getApplicationInfo().nativeLibraryDir), base(this));
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, getString(R.string.t_status), NotificationManager.IMPORTANCE_LOW));
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("desktop", getString(R.string.s_from_desktop), NotificationManager.IMPORTANCE_DEFAULT));
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tabdesk:session");
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String a = i == null || i.getAction() == null ? "" : i.getAction();
        State s = state(this);
        boolean busy = s == State.INSTALLING || s == State.STARTING || s == State.RUNNING || s == State.STOPPING || s == State.ERASING;
        if (a.equals(STOP)) {
            if (s == State.RUNNING || s == State.STARTING) stopSession();
            else if (!busy) stopSelf();
            return START_NOT_STICKY;
        }
        Prefs prefs = new Prefs(this);
        pc.locale = Prefs.posix(getResources().getConfiguration().getLocales().get(0));
        pc.inputs = prefs.inputs();
        pc.zone = java.util.TimeZone.getDefault().getID();
        pc.parts = prefs.get("parts", ALL_PARTS);
        startForeground(1, notification(a.equals(INSTALL), a.equals(INSTALL) ? getString(R.string.t_installing_2) : getString(R.string.t_desktop_is_running)));
        if (busy) return START_NOT_STICKY;
        if (a.equals(INSTALL)) work("install", this::install);
        else if (a.equals(START)) {
            int w = i.getIntExtra("w", 1280), h = i.getIntExtra("h", 800), dpi = i.getIntExtra("dpi", 120);
            work("session", () -> session(w, h, dpi));
        } else finishWork();
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        live = null;
        writer.shutdown();
        Process p = process;
        if (p != null) p.destroy();
        if (wake.isHeld()) wake.release();
    }

    private static int boot(Context c) { return android.provider.Settings.Global.getInt(c.getContentResolver(), android.provider.Settings.Global.BOOT_COUNT, 0); }
    /** True after the desktop ended, for whatever reason. As the home screen it then waits to be started. */
    public static boolean stayOff(Context c) { return new Prefs(c).p.getInt("offSinceBoot", -1) == boot(c); }
    private void work(String name, Runnable r) {
        if (name.equals("session")) new Prefs(this).set("offSinceBoot", -1);
        set(name.equals("install") ? State.INSTALLING : State.STARTING, 0, 0, getString(R.string.t_getting_ready));
        synchronized (LOG) { LOG.setLength(0); }
        wake.acquire(24 * 3600 * 1000L);
        new Thread(() -> { try { r.run(); } finally { MAIN.post(this::finishWork); } }, name).start();
    }

    private void finishWork() {
        try { write(new File(getFilesDir(), "last.log"), log()); } catch (IOException e) { Log.w(TAG, "log", e); }
        if (wake.isHeld()) wake.release();
        stopForeground(true);
        stopSelf();
    }

    // ---- install ----

    private void install() {
        skipped = null;
        String wanted = stamp(this); // what is being installed now, whatever is chosen meanwhile
        try {
            if (base(this).getParentFile().getUsableSpace() < 6L << 30 && !pc.rootfs.exists())
                throw new IOException(getString(R.string.t_not_enough_storage_free_up_at));
            if (getSystemService(ConnectivityManager.class).getActiveNetwork() == null)
                throw new IOException(getString(R.string.t_no_internet_connection_turn_on_wi));
            File unpacked = new File(pc.base, "unpacked");
            if (!unpacked.exists()) {
                set(State.INSTALLING, 0, 0, getString(R.string.t_unpacking_the_base_system));
                deleteTree(pc.rootfs);
                pc.rootfs.mkdirs();
                try (InputStream in = new XZInputStream(new BufferedInputStream(getAssets().open("rootfs.tar.xz"), 1 << 16))) {
                    new TarExtractor(in, pc.rootfs, new TarExtractor.Fs() {
                        @Override public void symlink(String t, File l) throws IOException {
                            try { Os.symlink(t, l.getPath()); } catch (ErrnoException e) { throw new IOException(l + ": " + e.getMessage()); }
                        }
                        @Override public void chmod(File f, int m) throws IOException {
                            try { Os.chmod(f.getPath(), m); } catch (ErrnoException e) { throw new IOException(f + ": " + e.getMessage()); }
                        }
                    }).extract(n -> set(State.INSTALLING, 0, 0, getString(R.string.t_unpacking_the_base_system) + " · " + n));
                }
                unpacked.createNewFile();
            }
            prepare();
            Process p = spawn(true, Arrays.asList("/bin/bash", "/usr/local/share/tabdesk/setup.sh"));
            process = p;
            p.getOutputStream().close();
            boolean[] done = {false};
            Progress part = new Progress();
            pump(p, line -> {
                if (Progress.is(line)) {
                    if (part.take(line)) set(State.INSTALLING, step, total, text, part.percent());
                } else if (line.startsWith("@@STEP ")) {
                    part.next();
                    String[] f = line.split(" ", 4);
                    set(State.INSTALLING, Integer.parseInt(f[1]), Integer.parseInt(f[2]), stepName(f[3]));
                } else if (line.equals("@@DONE")) done[0] = true;
                else if (line.startsWith("@@SKIP ")) skipped = stepName(line.substring(7));
                else if (line.startsWith("@@FAIL ")) text = stepName(line.substring(7));
            });
            int code = p.waitFor();
            if (!done[0]) throw new IOException(code == 137 || code == 9
                    ? getString(R.string.t_android_ended_the_installation) : getString(R.string.t_stopped_at_1_s_if_it, text));
            write(new File(pc.base, "installed"), wanted);
            set(upToDate(this) ? State.OFF : State.NOT_INSTALLED, 0, 0, "");
        } catch (Exception e) {
            Log.e(TAG, "install", e);
            append(e.toString());
            set(State.FAILED, step, total, e.getMessage());
        } finally { process = null; }
    }

    private long updated() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime; }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { return System.nanoTime(); }
    }

    /** Refreshes everything that depends on the device or app version. */
    private void prepare() throws IOException {
        for (File d : new File[]{pc.tmp, pc.run, new File(pc.run, "open"), pc.shm, pc.fakeProc}) d.mkdirs();
        File guest = new File(pc.rootfs, "usr/local/share/tabdesk");
        // Only after an update of the app: copying takes a while, and the desktop applies its look again when these change.
        File copied = new File(pc.base, "guest");
        String version = String.valueOf(updated());
        if (!guest.isDirectory() || !copied.exists() || !read(copied).equals(version)) {
            copied.delete();
            deleteTree(guest); // files an older app version shipped must not linger
            copyAssets("guest", guest);
            File bin = new File(pc.rootfs, "usr/local/bin");
            if (new File(bin, "tabdesk-session").exists()) for (File f : list(new File(guest, "bin"))) { // setup.sh puts them there the first time
                File to = new File(bin, f.getName());
                Files.copy(f.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                to.setExecutable(true, false);
            }
            write(copied, version);
        }
        File session = new File(pc.rootfs, "usr/local/bin/tabdesk-session");
        if (session.exists()) write(session, read(new File(pc.rootfs, "usr/local/share/tabdesk/session.sh")));

        Set<String> dns = new LinkedHashSet<>();
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        Network n = cm.getActiveNetwork();
        LinkProperties lp = n == null ? null : cm.getLinkProperties(n);
        if (lp != null) for (InetAddress a : lp.getDnsServers()) if (!a.isLinkLocalAddress()) dns.add(a.getHostAddress());
        dns.add("1.1.1.1");
        dns.add("8.8.8.8");
        StringBuilder r = new StringBuilder();
        int c = 0;
        for (String d : dns) if (c++ < 3) r.append("nameserver ").append(d).append('\n');
        File resolv = new File(pc.rootfs, "etc/resolv.conf");
        resolv.delete();
        write(resolv, r.toString());
        write(new File(pc.rootfs, "etc/hosts"), "127.0.0.1 localhost orva\n::1 localhost ip6-localhost\n");
        write(new File(pc.rootfs, "etc/hostname"), "orva\n");
        // Android's supplementary groups have no names in Debian; naming them silences warnings.
        File group = new File(pc.rootfs, "etc/group");
        StringBuilder g = new StringBuilder(read(group));
        try {
            for (String s : read(new File("/proc/self/status")).split("\n"))
                if (s.startsWith("Groups:")) for (String id : s.substring(7).trim().split("\\s+"))
                    if (!id.isEmpty() && !g.toString().contains(":" + id + ":")) g.append("android_").append(id).append(":x:").append(id).append(":\n");
        } catch (IOException ignored) { }
        write(group, g.toString());

        int cpus = Runtime.getRuntime().availableProcessors();
        StringBuilder st = new StringBuilder("cpu  1000 0 1000 100000 0 0 0 0 0 0\n");
        for (int i = 0; i < cpus; i++) st.append("cpu").append(i).append(" 100 0 100 10000 0 0 0 0 0 0\n");
        st.append("intr 1\nctxt 1\nbtime ").append(System.currentTimeMillis() / 1000).append("\nprocesses 1\nprocs_running 1\nprocs_blocked 0\n");
        account();
        if (new File(pc.rootfs, "home/dev").exists()) new File(pc.rootfs, "home/dev/device").mkdirs();
        fake("stat", st.toString());
        fake("loadavg", "0.10 0.10 0.10 1/100 1000\n");
        fake("uptime", "1000.00 1000.00\n");
        fake("vmstat", "nr_free_pages 100000\npgpgin 0\npgpgout 0\npswpin 0\npswpout 0\n");
        fake("version", "Linux version " + System.getProperty("os.version") + " (tabdesk)\n");
    }

    /** Gives user 1000 the chosen name, and its folder too. /home/dev stays as a link for everything that knows the old path. */
    private void account() throws IOException {
        Prefs prefs = new Prefs(this);
        File etc = new File(pc.rootfs, "etc"), passwd = new File(etc, "passwd");
        String old = Account.current(read(passwd));
        if (old == null) return; // the user is created by setup.sh
        String login = prefs.login(), text = Account.passwd(read(passwd), login, prefs.name());
        if (!text.equals(read(passwd))) write(passwd, text);
        if (!old.equals(login)) for (String f : new String[]{"shadow", "group", "gshadow", "subuid", "subgid"}) {
            File x = new File(etc, f);
            if (x.exists()) write(x, Account.rename(read(x), old, login));
        }
        Account.moveHome(new File(pc.rootfs, "home"), login);
        pc.login = login;
        pc.name = prefs.name();
    }

    private void fake(String name, String body) throws IOException {
        File f = new File(pc.fakeProc, name);
        try (InputStream in = Files.newInputStream(new File("/proc", name).toPath())) {
            if (in.read() >= 0) { f.delete(); return; }
        } catch (IOException | SecurityException hidden) { /* provide our own */ }
        write(f, body);
    }

    // ---- session ----

    private void session(int w, int h, int dpi) {
        String problem = null;
        Clip.reset();
        android.os.FileObserver links = new android.os.FileObserver(new File(pc.run, "open").getPath(), android.os.FileObserver.MOVED_TO) {
            @Override public void onEvent(int e, String name) { if (name != null) link(new File(pc.run, "open/" + name)); }
        };
        Sound sound = new Sound(new File(pc.run, "a.sock"));
        boolean listening = false;
        try {
            prepare();
            socket(this).delete();
            new File(pc.run, "a.sock").delete();
            new Prefs(this).writeDesktop(pc.run);
            for (File f : list(new File(pc.run, "open"))) f.delete();
            if (state == State.STOPPING) return; // switched off while still getting ready
            Process p = spawn(false, Arrays.asList("/bin/bash", "/usr/local/bin/tabdesk-session", "" + w, "" + h, "" + dpi));
            process = p;
            if (state == State.STOPPING) quit(p);
            links.startWatching();
            sound.start();
            registerReceiver(battery, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            listening = true;
            boolean[] bye = {false};
            pump(p, line -> {
                if (line.equals("@@READY") && state == State.STARTING) set(State.RUNNING, 0, 0, "");
                else if (line.startsWith("@@WIN")) onWindowLine(line);
                else if (line.startsWith("@@SPC ")) {
                    String[] f = line.substring(6).split(" ");
                    try { int now = Integer.parseInt(f[0]), count = Integer.parseInt(f[1]); MAIN.post(() -> { if (observer != null) observer.onSpaces(now, count); }); } catch (RuntimeException e) { Log.w(TAG, line); }
                } else if (line.startsWith("@@IM ")) MAIN.post(() -> { if (observer != null) observer.onInputMethod(line.substring(5).trim()); });
                else if (line.startsWith("@@HUD ")) MAIN.post(() -> { if (observer != null) observer.onHint(line.substring(6)); });
                else if (line.equals("@@BYE")) bye[0] = true;
            });
            append("exit code " + p.waitFor());
            if (!bye[0] && state != State.STOPPING)
                problem = state == State.STARTING ? getString(R.string.t_the_desktop_could_not_start) : "killed";
        } catch (Exception e) {
            Log.e(TAG, "session", e);
            append(e.toString());
            // A shutdown that had to be forced ends in an exception, too; it is still a shutdown.
            if (state != State.STOPPING) problem = getString(R.string.t_the_desktop_could_not_start) + "\n" + e.getMessage();
        } finally {
            links.stopWatching();
            sound.end();
            if (listening) unregisterReceiver(battery);
            process = null;
            new Prefs(this).set("offSinceBoot", boot(this));
            // A language or program chosen meanwhile is installed before the next start.
            set(problem != null || upToDate(this) ? State.OFF : State.NOT_INSTALLED, 0, 0, problem == null ? "" : problem);
        }
    }

    private final java.util.concurrent.ExecutorService writer = java.util.concurrent.Executors.newSingleThreadExecutor();
    private void toSession(String line) {
        Process p = process;
        if (p == null || state != State.RUNNING) return;
        writer.execute(() -> {
            try {
                p.getOutputStream().write((line + "\n").getBytes(StandardCharsets.UTF_8));
                p.getOutputStream().flush();
            } catch (IOException e) { Log.w(TAG, "act", e); }
        });
    }

    private void onWindowLine(String line) {
        if (line.equals("@@WINEND")) {
            List<Win> copy = new ArrayList<>(wins);
            wins.clear();
            MAIN.post(() -> { if (observer != null) observer.onWindows(copy); });
        } else {
            Win w = Win.parse(line.substring(6));
            if (w != null) wins.add(w);
        }
    }

    private void stopSession() {
        Process p = process;
        set(State.STOPPING, 0, 0, getString(R.string.t_shutting_down_2));
        if (p != null) quit(p); // otherwise session() sees the state before it launches anything
    }
    private void quit(Process p) {
        new Thread(() -> {
            try {
                p.getOutputStream().write("quit\n".getBytes());
                p.getOutputStream().flush();
            } catch (IOException ignored) { }
            try {
                if (!p.waitFor(12, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly();
            } catch (InterruptedException ignored) { }
        }, "stop").start();
    }

    private final android.content.BroadcastReceiver battery = new android.content.BroadcastReceiver() {
        private String last = "";
        @Override public void onReceive(Context c, Intent i) {
            String now = batteryState(i);
            if (now == null || now.equals(last) || state != State.RUNNING) return;
            last = now;
            act("status " + now);
        }
    };
    /** "82 1": percent, and whether it is charging. */
    public static String batteryState(Intent i) {
        if (i == null) return null;
        int level = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1), of = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
        return level < 0 || of <= 0 ? null : level * 100 / of + " " + (i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0 ? 1 : 0);
    }

    /** A program in the desktop has something to say: on screen if the desktop is, otherwise as an Android notification. */
    private void notice(String json) {
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            String title = o.optString("title"), body = o.optString("body").replaceAll("<[^>]*>", "");
            MAIN.post(() -> {
                NOTICES.add(0, new dev.tabdesk.ui.PanelView.Notice(title, body, System.currentTimeMillis()));
                if (NOTICES.size() > 50) NOTICES.remove(50);
                if (new Prefs(this).on("quiet", false)) return;
                if (observer instanceof MainActivity && ((MainActivity) observer).showing()) { ((MainActivity) observer).say(body.isEmpty() ? title : title + " · " + body); return; }
                PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
                getSystemService(NotificationManager.class).notify("desktop", (int) (System.nanoTime() >> 20), new Notification.Builder(this, "desktop").setSmallIcon(R.drawable.ic_stat)
                        .setContentTitle(title).setContentText(body).setStyle(new Notification.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true).build());
            });
        } catch (org.json.JSONException e) { Log.w(TAG, "notice", e); }
    }

    /** Opens a link that open-android dropped into run/open. */
    private void link(File f) {
        if (f.getName().endsWith(".settings")) {
            f.delete();
            MAIN.post(() -> { if (observer instanceof MainActivity) ((MainActivity) observer).openFromDesktop(); });
            return;
        }
        if (f.getName().endsWith(".notify")) {
            try { notice(read(f)); } catch (IOException e) { Log.w(TAG, "notice", e); }
            f.delete();
            return;
        }
        if (!f.getName().endsWith(".url")) return;
        try {
            String url = read(f).trim();
            f.delete();
            if (url.startsWith("https://") || url.startsWith("http://"))
                MAIN.post(() -> { if (observer instanceof MainActivity) ((MainActivity) observer).openLink(Uri.parse(url)); });
        } catch (IOException e) { Log.w(TAG, "link", e); }
    }

    // ---- helpers ----

    private interface Line { void on(String line); }

    private Process spawn(boolean root, List<String> cmd) throws IOException {
        // Never expose shared storage to the installer: it changes ownership of the home folder recursively.
        boolean files = !root && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        ProcessBuilder b = new ProcessBuilder(pc.argv(root, files ? Environment.getExternalStorageDirectory() : null, cmd));
        b.environment().clear();
        b.environment().putAll(pc.env());
        return b.redirectErrorStream(true).directory(pc.base).start();
    }

    private void pump(Process p, Line l) throws IOException {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String s;
            while ((s = r.readLine()) != null) { if (Progress.is(s)) { l.on(s); continue; } if (!s.startsWith("@@WIN") && !s.startsWith("@@HUD") && !s.startsWith("@@SPC") && !s.startsWith("@@IM")) append(s); l.on(s); }
        }
    }

    private static final Runnable refresh = () -> { if (observer != null) observer.onLog(); };
    private String stepName(String key) {
        int id = getResources().getIdentifier("step_" + key.trim(), "string", R.class.getPackage().getName());
        if (id == 0) id = getResources().getIdentifier("step_" + key.trim(), "string", getPackageName());
        return id == 0 ? key : getString(id);
    }

    private void append(String s) {
        synchronized (LOG) {
            LOG.append(s).append('\n');
            if (LOG.length() > 60000) LOG.delete(0, 20000);
        }
        // The page shows the log at most a few times a second, however fast lines arrive.
        if (!MAIN.hasCallbacks(refresh)) MAIN.postDelayed(refresh, 300);
    }

    /** How far the current installation step is, 0 to 100. */
    public static int part() { return part; }
    private static int part;
    private static void set(State s, int st, int to, String t) { set(s, st, to, t, 0); }
    private static void set(State s, int st, int to, String t, int percent) {
        part = percent;
        state = s; step = st; total = to; text = t == null ? "" : t;
        MAIN.post(() -> { if (observer != null) observer.onLinux(state, step, total, text); });
    }

    private Notification notification(boolean installing, String title) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, LinuxService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title).setContentText(getString(R.string.t_tap_to_return)).setContentIntent(open).setOngoing(true);
        if (!installing) b.addAction(new Notification.Action.Builder(null, getString(R.string.t_shut_down), stop).build());
        return b.build();
    }

    private void copyAssets(String path, File to) throws IOException {
        String[] kids = getAssets().list(path);
        if (kids != null && kids.length > 0) {
            to.mkdirs();
            for (String k : kids) copyAssets(path + "/" + k, new File(to, k));
            return;
        }
        try (InputStream in = getAssets().open(path); OutputStream o = new FileOutputStream(to)) {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
        }
        to.setExecutable(true, false);
    }

    private static File[] list(File d) { File[] f = d.listFiles(); return f == null ? new File[0] : f; }
    private static String read(File f) throws IOException { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
    private static void write(File f, String s) throws IOException { Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8)); }
    private static void deleteTree(File f) {
        if (!Files.isSymbolicLink(f.toPath())) for (File k : list(f)) deleteTree(k);
        f.delete();
    }
}
