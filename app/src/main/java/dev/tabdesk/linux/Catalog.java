package dev.tabdesk.linux;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** The desktop's programs and the person's files, read straight from the app's folder. Needs no running desktop and starts no process. */
public final class Catalog {
    public static final class Entry {
        /** path is the one inside the desktop; file is where Android finds it; icon may be null. */
        public final String name, about, path;
        public final File file, icon;
        public final boolean program;
        final String key;
        Entry(String name, String about, String path, File file, File icon, boolean program) {
            this.name = name; this.about = about; this.path = path; this.file = file; this.icon = icon; this.program = program;
            key = (name + (program ? " " + file.getName() : "")).toLowerCase(Locale.ROOT);
        }
    }
    private static final int MAX_FILES = 20000;
    private final File root;
    private final String login;
    private volatile List<Entry> programs = new ArrayList<>(), files = new ArrayList<>();

    public Catalog(File root, String login) { this.root = root; this.login = login; }
    public File home() { return new File(root, "home/" + login); }

    /** Reads everything; takes a moment, so not on the main thread. */
    public void load(Locale l) {
        Map<String, Entry> m = new TreeMap<>();
        // The person's own entries come last and win, as in the menu.
        for (String d : new String[]{"usr/share/applications", "home/" + login + "/.local/share/applications"}) {
            File[] all = new File(root, d).listFiles((x, n) -> n.endsWith(".desktop"));
            if (all != null) for (File f : all) { Entry e = program(f, "/" + d + "/" + f.getName(), l); if (e == null) m.remove(f.getName()); else m.put(f.getName(), e); }
        }
        List<Entry> p = new ArrayList<>(m.values());
        p.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        programs = p;
        files = walk();
    }

    Entry program(File f, String path, Locale l) {
        String name = null, local = null, about = null, icon = null;
        try {
            boolean main = false;
            for (String s : new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n")) {
                if (s.startsWith("[")) { main = s.trim().equals("[Desktop Entry]"); continue; }
                if (!main) continue;
                if (s.equals("NoDisplay=true") || s.equals("Hidden=true") || s.startsWith("Type=") && !s.equals("Type=Application")) return null;
                if (s.startsWith("Name=")) name = s.substring(5).trim();
                else if (s.startsWith("Name[" + l.getLanguage() + "]=") || s.startsWith("Name[" + l.getLanguage() + "_" + l.getCountry() + "]=")) local = s.substring(s.indexOf('=') + 1).trim();
                else if (s.startsWith("GenericName=")) about = s.substring(12).trim();
                else if (s.startsWith("Icon=")) icon = s.substring(5).trim();
            }
        } catch (IOException e) { return null; }
        return name == null ? null : new Entry(local != null ? local : name, local != null && !local.equals(name) ? name : about, path, f, icon(icon), true);
    }
    private File icon(String n) {
        if (n == null || n.isEmpty() || n.contains("..")) return null;
        if (n.startsWith("/")) { File f = new File(root, n.substring(1)); return n.endsWith(".png") && f.isFile() ? f : null; }
        for (String t : new String[]{"usr/share/icons/hicolor/128x128/apps/", "usr/share/icons/hicolor/64x64/apps/", "usr/share/icons/hicolor/48x48/apps/", "usr/share/icons/hicolor/256x256/apps/", "usr/share/pixmaps/"}) {
            File f = new File(root, t + n + ".png");
            if (f.isFile()) return f;
        }
        return null;
    }
    private static final java.util.Set<String> SKIP = java.util.Set.of("node_modules", "__pycache__", "device", "tablet", "target", "venv");
    /** The person's files, nearest to the home folder first. Hidden ones and the device's own storage are left out. */
    private List<Entry> walk() {
        List<Entry> out = new ArrayList<>();
        ArrayDeque<File> todo = new ArrayDeque<>();
        int from = home().getPath().length();
        todo.add(home());
        while (!todo.isEmpty() && out.size() < MAX_FILES) {
            File[] all = todo.poll().listFiles();
            if (all == null) continue;
            java.util.Arrays.sort(all);
            for (File f : all) {
                if (f.getName().startsWith(".") || Files.isSymbolicLink(f.toPath())) continue;
                boolean dir = f.isDirectory();
                if (dir && SKIP.contains(f.getName())) continue;
                String rel = f.getPath().substring(from), up = rel.substring(0, rel.lastIndexOf('/'));
                out.add(new Entry(f.getName(), "~" + up, "/home/" + login + rel, f, null, false));
                if (dir) todo.add(f);
            }
        }
        return out;
    }

    /** Best matches: names that start with the words first, then names that contain them. */
    public List<Entry> find(String q, boolean program, int max) {
        String[] words = q.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Entry> first = new ArrayList<>(), rest = new ArrayList<>();
        for (Entry e : program ? programs : files) {
            boolean all = true;
            for (String w : words) all &= e.key.contains(w);
            if (!all) continue;
            if (e.key.startsWith(words[0]) || e.key.contains(" " + words[0])) first.add(e); else if (rest.size() < max) rest.add(e);
            if (first.size() >= max) break;
        }
        first.addAll(rest);
        return first.size() > max ? new ArrayList<>(first.subList(0, max)) : first;
    }
}
