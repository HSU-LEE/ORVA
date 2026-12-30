package dev.tabdesk;

import java.util.LinkedHashMap;
import java.util.Map;

/** Short forms that turn into longer text when a space follows. Stored as "short TAB text" lines, with \n for line breaks. */
public final class Snippets {
    private final Map<String, String> all = new LinkedHashMap<>();
    private final StringBuilder word = new StringBuilder();

    public void load(String s) {
        all.clear();
        word.setLength(0);
        for (String l : s.split("\n")) {
            int t = l.indexOf('\t');
            if (t > 0 && t < l.length() - 1) all.put(l.substring(0, t), plain(l.substring(t + 1)));
        }
    }
    private static String plain(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) { c = s.charAt(++i); if (c == 'n') c = '\n'; }
            b.append(c);
        }
        return b.toString();
    }
    public String save() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : all.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue().replace("\\", "\\\\").replace("\n", "\\n")).append('\n');
        return b.toString();
    }
    public Map<String, String> all() { return all; }
    /** One word of at least two characters. */
    public static boolean valid(String shortForm) { return shortForm.length() >= 2 && shortForm.length() <= 30 && shortForm.chars().noneMatch(Character::isWhitespace); }

    /** A character was typed. Returns the text that replaces the word before this space, or null. */
    String typed(int cp) {
        if (all.isEmpty()) return null;
        if (cp == ' ') { String hit = all.get(word.toString()); if (hit == null) word.setLength(0); return hit; }
        if (Character.isWhitespace(cp)) word.setLength(0); else if (word.length() < 64) word.appendCodePoint(cp);
        return null;
    }
    /** How many characters the short form has on screen; forgets it. */
    int take() { int n = word.codePointCount(0, word.length()); word.setLength(0); return n; }
    void backspace() { if (word.length() > 0) word.setLength(word.offsetByCodePoints(word.length(), -1)); }
    /** The cursor went somewhere else. */
    void forget() { word.setLength(0); }
}
