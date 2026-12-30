package dev.tabdesk.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** The row above Android's keyboard with the keys it lacks. */
public class KeyStrip extends HorizontalScrollView {
    public interface Out { void key(int keysym); /** bit as in DesktopView.stickyMods */ void modifier(int bit); }
    /** Every key there is; the values above {@link #MOD} are modifiers. */
    public static final Map<String, Integer> KEYS = new LinkedHashMap<>();
    private static final int MOD = 0x10000;
    public static final String DEFAULT = "Esc Tab Ctrl Alt ⌘ ← ↓ ↑ → | / - ~ ` { } [ ] ( ) < > = \" ' ; & $ # Home End";
    static {
        Object[] t = {"Esc", 0xff1b, "Tab", 0xff09, "Ctrl", MOD + 1, "Alt", MOD + 2, "⇧", MOD + 4, "⌘", MOD + 8, "←", 0xff51, "↓", 0xff54, "↑", 0xff52, "→", 0xff53};
        for (int i = 0; i < t.length; i += 2) KEYS.put((String) t[i], (Integer) t[i + 1]);
        for (char c : "|/\\-_~`{}[]()<>=+\"';:&$#*!?%@^".toCharArray()) KEYS.put(String.valueOf(c), (int) c);
        Object[] u = {"Home", 0xff50, "End", 0xff57, "PgUp", 0xff55, "PgDn", 0xff56, "Ins", 0xff63, "Del", 0xffff};
        for (int i = 0; i < u.length; i += 2) KEYS.put((String) u[i], (Integer) u[i + 1]);
        for (int i = 1; i <= 12; i++) KEYS.put("F" + i, 0xffbd + i);
    }

    private final Out out;
    private final LinearLayout row;
    private final Map<Integer, TextView> mods = new HashMap<>();

    public KeyStrip(Context c, Out out) {
        super(c);
        this.out = out;
        setHorizontalScrollBarEnabled(false);
        setBackgroundColor(Ui.light ? 0xfff0f1f4 : 0xff1a1e25);
        row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 6), 0);
        addView(row, new LayoutParams(-2, -1));
        setVisibility(GONE);
    }
    public void fill(String keys) {
        row.removeAllViews();
        mods.clear();
        Context c = getContext();
        for (String k : keys.split(" ")) {
            Integer v = KEYS.get(k);
            if (v == null) continue;
            TextView t = Ui.text(c, k, 16, Ui.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setMinWidth(Ui.dp(c, 44));
            t.setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 10), 0);
            t.setBackground(Ui.pressable(c, Ui.light ? 0xffffffff : 0x1fffffff, 9));
            if (v > MOD) { int bit = v - MOD; mods.put(bit, t); t.setOnClickListener(x -> out.modifier(bit)); }
            else { t.setOnTouchListener(new Repeat(v)); t.setOnClickListener(x -> out.key(v)); }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Ui.dp(c, 38));
            lp.leftMargin = lp.rightMargin = Ui.dp(c, 3);
            row.addView(t, lp);
        }
    }
    public void armed(int bits) { for (Map.Entry<Integer, TextView> e : mods.entrySet()) e.getValue().setTextColor((bits & e.getKey()) != 0 ? Ui.ACCENT : Ui.TEXT); }

    /** Holding a key repeats it; moving sideways scrolls the row instead. */
    private final class Repeat implements OnTouchListener, Runnable {
        private final int key;
        private boolean ran;
        Repeat(int key) { this.key = key; }
        @Override public void run() { ran = true; out.key(key); postDelayed(this, 55); }
        @Override public boolean onTouch(android.view.View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: ran = false; v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); postDelayed(this, 420); return false;
                case MotionEvent.ACTION_UP: removeCallbacks(this); if (ran) v.setPressed(false); return ran;
                case MotionEvent.ACTION_CANCEL: removeCallbacks(this); return false;
                default: return false;
            }
        }
    }
}
