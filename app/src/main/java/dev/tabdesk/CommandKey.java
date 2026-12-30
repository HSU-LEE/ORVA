package dev.tabdesk;

/** Whether the real command key reaches us. Only the "full" variant has the service that can make it so. */
final class CommandKey {
    private CommandKey() { }
    static boolean on;
    /** The service exists in this variant. */
    static final boolean POSSIBLE = exists();
    private static boolean exists() { try { Class.forName("dev.tabdesk.KeyService", false, CommandKey.class.getClassLoader()); return true; } catch (ClassNotFoundException e) { return false; } }
    /** By the service, or because another key was made the command key. */
    static boolean works(Prefs p) {
        if (on) return true;
        for (Keys.Mod m : Keys.Mod.values()) if (m != Keys.Mod.META && p.num("mod_" + m.name(), 0, Keys.Role.values().length) == Keys.Role.META.ordinal()) return true;
        return false;
    }
}
