package dev.tabdesk.linux;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds the PRoot command line and environment. No Android dependencies. */
public final class ProotCommand {
    /** Follow the device: locale such as ko_KR, zone such as Asia/Seoul; parts to install. */
    public String locale = "en_US", zone = "UTC", parts = "", inputs = "", login = "dev", name = "";
    public final File libDir, base, rootfs, tmp, run, shm, fakeProc;

    public ProotCommand(File libDir, File base) {
        this.libDir = libDir;
        this.base = base;
        rootfs = new File(base, "debian");
        tmp = new File(base, "tmp");
        run = new File(base, "run");
        shm = new File(base, "shm");
        fakeProc = new File(base, "proc");
    }

    /** @param tablet shared storage folder, or null when not permitted. */
    public List<String> argv(boolean root, File tablet, List<String> cmd) {
        String home = root ? "/root" : "/home/" + login;
        List<String> a = new ArrayList<>(Arrays.asList(
                new File(libDir, "libproot.so").getPath(),
                "--kill-on-exit", "--link2symlink", "--sysvipc", "-L",
                "--change-id=" + (root ? "0:0" : "1000:1000"),
                "--rootfs=" + rootfs.getPath(), "--cwd=" + home,
                "--bind=/dev", "--bind=/dev/urandom:/dev/random", "--bind=/proc", "--bind=/sys",
                "--bind=/proc/self/fd:/dev/fd",
                "--bind=" + shm.getPath() + ":/dev/shm",
                "--bind=" + run.getPath() + ":/run/tabdesk"));
        // Android hides these from apps, yet Node.js and procps read them.
        for (String f : new String[]{"stat", "loadavg", "uptime", "vmstat", "version"}) {
            if (new File(fakeProc, f).exists()) a.add("--bind=" + new File(fakeProc, f).getPath() + ":/proc/" + f);
        }
        if (tablet != null) a.add("--bind=" + tablet.getPath() + ":/home/dev/tablet");
        // A clean environment. In particular ANDROID_ROOT must not reach the guest:
        // under PRoot it makes Bun 1.5.0 (Claude Code) abort, see oven-sh/bun#50912.
        a.addAll(Arrays.asList("/usr/bin/env", "-i",
                "HOME=" + home, "USER=" + (root ? "root" : login), "LOGNAME=" + (root ? "root" : login), "ORVA_NAME=" + name,
                "SHELL=/bin/bash", "LANG=" + locale + ".UTF-8", "TZ=" + zone, "ORVA_LOCALE=" + locale, "ORVA_PARTS=" + parts, "ORVA_INPUTS=" + inputs, "TERM=xterm-256color", "TMPDIR=/tmp",
                "PATH=/home/dev/.local/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"));
        a.addAll(cmd);
        return a;
    }

    public Map<String, String> env() {
        Map<String, String> e = new HashMap<>();
        e.put("LD_LIBRARY_PATH", libDir.getPath());
        e.put("PROOT_LOADER", new File(libDir, "libproot_loader.so").getPath());
        File l32 = new File(libDir, "libproot_loader32.so");
        if (l32.exists()) e.put("PROOT_LOADER_32", l32.getPath());
        e.put("PROOT_TMP_DIR", tmp.getPath());
        return e;
    }
}
