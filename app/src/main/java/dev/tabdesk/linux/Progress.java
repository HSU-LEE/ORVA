package dev.tabdesk.linux;

/** Turns apt's status lines ("dlstatus:1:23.5:…", "pmstatus:name:40.1:…") into one figure per installation step. */
final class Progress {
    private int percent;
    static boolean is(String line) { return line.startsWith("dlstatus:") || line.startsWith("pmstatus:"); }
    void next() { percent = 0; }
    int percent() { return percent; }

    /** @return true if the figure moved. Downloading counts as the first 40, unpacking and setting up as the rest. */
    boolean take(String line) {
        String[] f = line.split(":");
        // Package names may contain a colon themselves (libc6:arm64), so look for the number.
        double v = -1;
        for (int i = 2; i < f.length && v < 0; i++) try { v = Double.parseDouble(f[i].trim()); } catch (NumberFormatException e) { /* next */ }
        if (v < 0 || v > 100) return false;
        int now = (int) (line.startsWith("dl") ? v * 0.4 : 40 + v * 0.6);
        // A step may call apt several times; going backwards would only confuse.
        if (now <= percent) return false;
        percent = Math.min(now, 99);
        return true;
    }
}
