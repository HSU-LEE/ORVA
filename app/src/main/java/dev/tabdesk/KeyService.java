package dev.tabdesk;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Android keeps every combination with the command key to itself. An accessibility service sees keys before that
 * happens. The person switches it on; it asks for no window content, and takes keys only while the desktop is in front.
 */
public class KeyService extends AccessibilityService {
    private static boolean on;
    /** Whether the person has switched it on. */
    static boolean on() { return on; }
    @Override protected void onServiceConnected() { on = true; }
    @Override public boolean onUnbind(Intent i) { on = false; return super.onUnbind(i); }
    @Override public void onDestroy() { on = false; super.onDestroy(); }
    @Override protected boolean onKeyEvent(KeyEvent e) { MainActivity a = MainActivity.front(); return a != null && a.earlyKey(e); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }
}
