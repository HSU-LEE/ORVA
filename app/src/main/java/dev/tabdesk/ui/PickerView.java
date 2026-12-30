package dev.tabdesk.ui;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;

/** A card to pick a piece of text from: earlier copies as lines, or emoji as a grid. */
public class PickerView extends FrameLayout {
    private final LinearLayout col;
    private final Runnable onClose;
    private final ScrollView scroll;
    private final android.graphics.Paint glyphs = new android.graphics.Paint();

    public PickerView(Context c, Runnable onClose) {
        super(c);
        this.onClose = onClose;
        setClickable(true);
        setOnClickListener(v -> hide());
        setFocusableInTouchMode(true);
        scroll = new Scroll(c) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(Math.min(Ui.dp(c, 460), MeasureSpec.getSize(h)), MeasureSpec.AT_MOST)); }
        };
        scroll.setBackground(Ui.shape(c, Ui.light ? 0xf7fbfbfd : 0xf51d222a, 24));
        scroll.setClipToOutline(true);
        scroll.setElevation(Ui.dp(c, 24));
        scroll.setClickable(true);
        col = new Column(c, 460);
        col.setPadding(Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16));
        scroll.addView(col);
        LayoutParams lp = new LayoutParams(-2, -2, Gravity.CENTER);
        lp.leftMargin = lp.rightMargin = Ui.dp(c, 12);
        addView(scroll, lp);
        setVisibility(GONE);
    }
    public boolean open() { return getVisibility() == VISIBLE; }
    public void hide() { if (open()) { setVisibility(GONE); onClose.run(); } }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_ESCAPE) { if (e.getAction() == KeyEvent.ACTION_DOWN) hide(); return true; }
        return super.dispatchKeyEvent(e);
    }
    private void begin(String title) {
        col.removeAllViews();
        col.addView(Ui.bold(getContext(), title, 18));
        scroll.scrollTo(0, 0);
    }
    private void reveal() { setBackgroundColor(Ui.light ? 0x1f000000 : 0x40000000); Ui.enter(this); requestFocus(); }

    public void lines(String title, String none, List<String> texts, Consumer<String> use) {
        Context c = getContext();
        begin(title);
        if (texts.isEmpty()) { TextView t = Ui.text(c, none, 15, Ui.SOFT); t.setPadding(0, Ui.dp(c, 12), 0, 0); col.addView(t); }
        for (String s : texts) {
            TextView t = Ui.text(c, s.length() > 400 ? s.substring(0, 400) : s, 15, Ui.TEXT);
            t.setMaxLines(3);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12));
            t.setBackground(Ui.pressable(c, Ui.light ? 0x0d000000 : 0x14ffffff, 14));
            t.setFocusable(true);
            t.setOnClickListener(v -> { hide(); use.accept(s); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(c, 8);
            col.addView(t, lp);
        }
        reveal();
    }
    /** @param groups each a row of emoji separated by spaces */
    public void grid(String title, List<String> groups, Consumer<String> use) {
        Context c = getContext();
        begin(title);
        int room = Math.min(getResources().getDisplayMetrics().widthPixels - Ui.dp(c, 56), Ui.dp(c, 428)), cell = room / 9;
        for (String g : groups) {
            if (g.isEmpty()) continue;
            GridLayout grid = new GridLayout(c);
            grid.setColumnCount(9);
            grid.setPadding(0, Ui.dp(c, 10), 0, 0);
            for (String e : g.split(" ")) {
                if (!glyphs.hasGlyph(e)) continue; // newer than this Android
                TextView t = Ui.text(c, e, 24, Ui.TEXT);
                t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, cell * 0.56f); // follows the cell, not the text size
                t.setIncludeFontPadding(false);
                t.setGravity(Gravity.CENTER);
                t.setBackground(Ui.pressable(c, 0, 12));
                t.setFocusable(true);
                t.setOnClickListener(v -> { hide(); use.accept(e); });
                grid.addView(t, new android.view.ViewGroup.LayoutParams(cell, cell));
            }
            col.addView(grid);
        }
        reveal();
    }
}
