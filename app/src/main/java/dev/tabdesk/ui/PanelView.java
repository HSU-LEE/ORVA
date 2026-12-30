package dev.tabdesk.ui;

import dev.tabdesk.R;
import android.content.Context;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.List;
import java.util.function.IntConsumer;

/** The control centre: switches, sliders and what the desktop's programs had to say. The caller fills it anew each time. */
public class PanelView extends FrameLayout {
    public static final class Notice {
        public final String title, body;
        public final long at;
        public Notice(String title, String body, long at) { this.title = title; this.body = body; this.at = at; }
    }
    private final LinearLayout col;
    private final Runnable onClose;
    private LinearLayout line;

    public PanelView(Context c, Runnable onClose) {
        super(c);
        this.onClose = onClose;
        setClickable(true);
        setOnClickListener(v -> hide());
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        col = new Column(c, 380);
        col.setPadding(Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16));
        col.setBackground(Ui.shape(c, Ui.light ? 0xf5f3f4f7 : 0xf5171b22, 28));
        col.setClickable(true);
        sv.addView(col);
        LayoutParams lp = new LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        lp.setMargins(Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 12), Ui.dp(c, 12));
        addView(sv, lp);
        setVisibility(GONE);
    }
    public boolean open() { return getVisibility() == VISIBLE; }
    public void begin() { col.removeAllViews(); line = null; }
    public void reveal() { if (!open()) { setBackgroundColor(Ui.light ? 0x1f000000 : 0x40000000); Ui.enter(this); } }
    public void hide() { if (open()) { setVisibility(GONE); onClose.run(); } }

    private LinearLayout.LayoutParams gap() { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = Ui.dp(getContext(), 10); return lp; }
    /** Two tiles share a row. */
    public void tile(int icon, String name, String state, boolean on, Runnable r) {
        Context c = getContext();
        LinearLayout t = new LinearLayout(c);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10));
        t.setMinimumHeight(Ui.dp(c, 64));
        int fg = on ? Ui.light ? 0xffffffff : 0xff14161b : Ui.TEXT;
        t.setBackground(Ui.pressable(c, on ? Ui.ACCENT : Ui.light ? 0xffffffff : 0x14ffffff, 20));
        t.addView(Ui.icon(c, icon, fg), new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24)));
        LinearLayout w = new LinearLayout(c);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setPadding(Ui.dp(c, 12), 0, 0, 0);
        TextView n = Ui.text(c, name, 14, fg);
        n.setMaxLines(2);
        w.addView(n);
        if (state != null) { TextView s = Ui.text(c, state, 12, on ? fg : Ui.SOFT); s.setSingleLine(true); w.addView(s); }
        t.addView(w, new LinearLayout.LayoutParams(0, -2, 1));
        t.setOnClickListener(v -> r.run());
        t.setContentDescription(name + (state == null ? "" : ", " + state));
        t.setSelected(on);
        boolean second = line != null && line.getChildCount() == 1;
        if (!second) { line = new LinearLayout(c); col.addView(line, gap()); }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        if (second) lp.leftMargin = Ui.dp(c, 10);
        line.addView(t, lp);
    }
    public void slider(int icon, String name, int max, int now, IntConsumer set) {
        Context c = getContext();
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 6), 0);
        r.setBackground(Ui.shape(c, Ui.light ? 0xffffffff : 0x14ffffff, 20));
        r.addView(Ui.icon(c, icon, Ui.TEXT), new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24)));
        SeekBar s = new SeekBar(c);
        s.setMax(max);
        s.setProgress(now);
        s.setContentDescription(name);
        s.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        s.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) { if (user) set.accept(v); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        r.addView(s, new LinearLayout.LayoutParams(0, Ui.dp(c, 54), 1));
        col.addView(r, gap());
        line = null;
    }
    public void note(String text) {
        TextView t = Ui.text(getContext(), text, 13, Ui.SOFT);
        t.setPadding(Ui.dp(getContext(), 8), Ui.dp(getContext(), 4), 0, 0);
        col.addView(t, gap());
        line = null;
    }
    public void notices(String title, String none, String clear, List<Notice> all, Runnable onClear) {
        Context c = getContext();
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), 0, 0);
        head.addView(Ui.bold(c, title, 17), new LinearLayout.LayoutParams(0, -2, 1));
        if (!all.isEmpty()) head.addView(Ui.button(c, clear, false, v -> onClear.run()));
        col.addView(head, gap());
        if (all.isEmpty()) note(none);
        for (Notice n : all) {
            LinearLayout b = new LinearLayout(c);
            b.setOrientation(LinearLayout.VERTICAL);
            b.setPadding(Ui.dp(c, 16), Ui.dp(c, 12), Ui.dp(c, 16), Ui.dp(c, 12));
            b.setBackground(Ui.shape(c, Ui.light ? 0xffffffff : 0x14ffffff, 20));
            b.addView(Ui.text(c, n.title, 15, Ui.TEXT));
            if (!n.body.isEmpty()) b.addView(Ui.text(c, n.body, 13, Ui.SOFT));
            b.addView(Ui.text(c, DateUtils.formatDateTime(c, n.at, DateUtils.FORMAT_SHOW_TIME | (DateUtils.isToday(n.at) ? 0 : DateUtils.FORMAT_SHOW_DATE)), 12, Ui.SOFT));
            col.addView(b, gap());
        }
        line = null;
    }
}
