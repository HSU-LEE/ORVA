package dev.tabdesk;

/** Turns an on-screen keyboard's changing composition (e.g. ㅎ → 하 → 한) into backspaces plus new characters. */
public final class ComposeDiff {
    public final int backspaces;
    public final String insert;

    public ComposeDiff(String before, String after) {
        int p = 0;
        while (p < before.length() && p < after.length() && before.charAt(p) == after.charAt(p)) p++;
        if (p > 0 && Character.isHighSurrogate(before.charAt(p - 1))) p--;
        backspaces = before.codePointCount(p, before.length());
        insert = after.substring(p);
    }
}
