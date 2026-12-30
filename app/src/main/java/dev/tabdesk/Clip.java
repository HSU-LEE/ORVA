package dev.tabdesk;

/** What the two clipboards hold, as far as we know. Outlives activities and connections, but not a desktop session. */
public final class Clip {
    private Clip() { }
    /** The last text seen on Android's clipboard; only something new there is offered to the desktop. */
    static String android;
    /** The text on the desktop's clipboard; null if there is none, or something that is not text. */
    static String desktop;
    /** That text came from us, so a new connection has to offer it again. */
    static boolean ours;
    /** The picture we put on the desktop's clipboard, as a path inside the desktop. */
    static String picture;
    /** A new desktop starts with an empty clipboard. */
    public static void reset() { android = desktop = picture = null; ours = false; }
}
