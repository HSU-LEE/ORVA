package dev.tabdesk.linux;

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
            "proxy", "www-data", "backup", "list", "irc", "nobody", "messagebus", "sshd", "sudo", "adm", "staff", "users", "systemd-network", "systemd-timesync", "polkitd", "ssl-cert", "tablet");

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
}
