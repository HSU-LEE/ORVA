package dev.tabdesk.linux;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;

/** The person's name inside the desktop. The user keeps id 1000 and its folder; only names change. */
public final class Account {
    public static final String DEFAULT = "user";
    private Account() { }

    public static boolean valid(String login) {
        return login.matches("[a-z][a-z0-9_-]{0,30}") && !RESERVED.contains(login);
    }
    // Names Debian and the desktop's packages use themselves.
    private static final java.util.Set<String> RESERVED = java.util.Set.of("root", "daemon", "bin", "sys", "sync", "games", "man", "lp", "mail", "news", "uucp",
            "proxy", "www-data", "backup", "list", "irc", "nobody", "messagebus", "sshd", "sudo", "adm", "staff", "users", "systemd-network", "systemd-timesync", "polkitd", "ssl-cert");

    /** A login that fits a display name: "Min-su Kim" gives min-su. Names without Latin letters give "user". */
    public static String suggest(String name) {
        String s = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD).toLowerCase(Locale.ROOT).trim().split("\\s+")[0].replaceAll("[^a-z0-9_-]", "").replaceAll("^[^a-z]+", "");
        if (s.length() > 24) s = s.substring(0, 24);
        return valid(s) ? s : DEFAULT;
    }

    /** Display names go into a colon separated file. */
    public static String clean(String name) {
        String s = name.replaceAll("[:,\\p{Cntrl}]", " ").trim();
        return s.length() > 60 ? s.substring(0, 60) : s;
    }

    /** /etc/passwd with user 1000 renamed. */
    public static String passwd(String file, String login, String name) {
        StringBuilder b = new StringBuilder();
        for (String l : file.split("\n")) {
            String[] f = l.split(":", -1);
            if (f.length == 7 && f[2].equals("1000")) l = login + ":x:1000:1000:" + clean(name) + ",,,:/home/" + login + ":/bin/bash";
            b.append(l).append('\n');
        }
        return b.toString();
    }
    /** The login of user 1000 in /etc/passwd, or null. */
    public static String current(String passwd) {
        for (String l : passwd.split("\n")) { String[] f = l.split(":", -1); if (f.length == 7 && f[2].equals("1000")) return f[0]; }
        return null;
    }
    /** For shadow, group, gshadow, subuid and subgid: renames the entry and memberships. */
    public static String rename(String file, String from, String to) {
        StringBuilder b = new StringBuilder();
        for (String l : file.split("\n")) {
            String[] f = l.split(":", -1);
            if (f[0].equals(from)) f[0] = to;
            if (f.length > 1) {
                String[] m = f[f.length - 1].split(",", -1);
                for (int i = 0; i < m.length; i++) if (m[i].equals(from)) m[i] = to;
                f[f.length - 1] = String.join(",", m);
            }
            b.append(String.join(":", f)).append('\n');
        }
        return b.toString();
    }
    /** Makes /home/login the real folder and /home/dev a link to it. */
    static void moveHome(File home, String login) throws IOException {
        File want = new File(home, login), dev = new File(home, "dev");
        File real = null; // the one folder that is not a link
        java.util.Set<String> names = new java.util.TreeSet<>(java.util.Set.of("dev"));
        for (File f : home.listFiles() == null ? new File[0] : home.listFiles()) {
            names.add(f.getName());
            if (Files.isSymbolicLink(f.toPath())) Files.delete(f.toPath());
            else if (f.isDirectory() && new File(f, ".bashrc").exists()) real = f;
        }
        if (real == null) real = dev;
        if (!real.exists()) return; // the user is still to be created
        if (!real.equals(want)) {
            // Something may already stand there, such as pictures saved under the new name too early. Nothing of it is lost.
            File aside = null;
            if (want.exists()) {
                for (int i = 1; aside == null || aside.exists(); i++) aside = new File(real, "Recovered" + (i == 1 ? "" : " " + i));
                if (!want.renameTo(aside)) throw new IOException("rename " + want + " to " + aside);
            }
            if (!real.renameTo(want)) throw new IOException("rename " + real + " to " + want);
        }
        // Programs such as Claude Code store full paths, so every earlier name keeps leading here.
        for (String n : names) if (!n.equals(login) && !new File(home, n).exists()) Files.createSymbolicLink(new File(home, n).toPath(), java.nio.file.Paths.get(login));
    }
}
