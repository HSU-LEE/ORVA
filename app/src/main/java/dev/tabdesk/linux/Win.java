package dev.tabdesk.linux;

/** A desktop window as reported by windows.sh; positions are in desktop pixels, title bar included. */
public final class Win {
    public final long id;
    public final int x, y, w, h;
    public final boolean minimized;
    /** app is the X11 class; {@link dev.tabdesk.ui.Ui#appName} turns it into a name. */
    public final String app, title;

    public Win(long id, int x, int y, int w, int h, boolean minimized, String app, String title) {
        this.id = id; this.x = x; this.y = y; this.w = w; this.h = h;
        this.minimized = minimized; this.app = app; this.title = title;
    }

    /** id|x|y|w|h|minimized|class|title, or null if it does not look like that. */
    public static Win parse(String s) {
        String[] f = s.split("\\|", 8);
        if (f.length < 8) return null;
        try {
            return new Win(Long.parseLong(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]),
                    f[5].equals("1"), f[6], f[7].trim());
        } catch (NumberFormatException e) { return null; }
    }

    /** True if any window in the list above this one covers part of it. */
    public boolean coveredBy(Win o) {
        return !o.minimized && o.x < x + w && x < o.x + o.w && o.y < y + h && y < o.y + o.h;
    }
}
