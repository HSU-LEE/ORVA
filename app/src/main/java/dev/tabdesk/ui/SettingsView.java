package dev.tabdesk.ui;

import dev.tabdesk.R;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** A plain settings page: sections of rows. The activity fills it. */
public class SettingsView extends FrameLayout {
    private final LinearLayout col;
    private final Runnable onClose;
    private LinearLayout group;
    private final Scroll sv;
    /** Every page keeps its place while the settings are open. */
    private final java.util.Map<String, Integer> places = new java.util.HashMap<>();
    private String shown = "";
    /** Room for the bars around the screen; it scrolls with the page. */
    @Override public void setPadding(int l, int t, int r, int b) { if (sv != null) sv.setPadding(l, t, r, b); }

    public SettingsView(Context c, Runnable onClose) {
        super(c);
        this.onClose = onClose;
        setBackground(Ui.page(c));
        setClickable(true);
        sv = new Scroll(c);
        FrameLayout mid = new FrameLayout(c);
        col = new Column(c, 760);
        col.setPadding(Ui.dp(c, 24), Ui.dp(c, 28), Ui.dp(c, 24), Ui.dp(c, 48));
        mid.addView(col, new LayoutParams(-1, -2, Gravity.CENTER_HORIZONTAL));
        sv.addView(mid);
        addView(sv, new LayoutParams(-1, -1));
        setVisibility(GONE);
    }

    public boolean open() { return getVisibility() == VISIBLE; }
    /** A page below the main one, with a way back to it. */
    public void begin(String title, Runnable back) {
        begin(title);
        TextView b = Ui.button(getContext(), "‹", false, v -> back.run());
        b.setContentDescription(getContext().getString(R.string.s_back));
        b.setTextSize(24);
        LinearLayout top = (LinearLayout) col.getChildAt(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Ui.dp(getContext(), 48));
        lp.rightMargin = Ui.dp(getContext(), 16);
        top.addView(b, 0, lp);
    }
    public void begin(String title) {
        places.put(shown, sv.getScrollY());
        shown = title;
        int y = places.getOrDefault(title, 0);
        sv.scrollTo(0, 0);
        if (y > 0) sv.post(() -> { if (title.equals(shown)) sv.scrollTo(0, y); });
        col.removeAllViews();
        LinearLayout top = new LinearLayout(getContext());
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.bold(getContext(), title, narrow() ? 22 : 28), new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(Ui.button(getContext(), getContext().getString(R.string.t_close), true, v -> hide()), new LinearLayout.LayoutParams(-2, Ui.dp(getContext(), 48)));
        col.addView(top);
    }
    public void reveal() { places.clear(); sv.scrollTo(0, 0); Ui.enter(this); }
    public void hide() { if (open()) { setVisibility(GONE); onClose.run(); } }

    public void section(String name) {
        Context c = getContext();
        TextView t = Ui.text(c, name, 14, Ui.SOFT);
        t.setPadding(Ui.dp(c, 6), Ui.dp(c, 26), 0, Ui.dp(c, 8));
        col.addView(t);
        group = new LinearLayout(c);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(Ui.shape(c, Ui.light ? 0xffffffff : 0x14ffffff, 20));
        group.setClipToOutline(true);
        col.addView(group, new LinearLayout.LayoutParams(-1, -2));
    }

    private int icon;
    private boolean below;
    private boolean narrow() { return getResources().getConfiguration().screenWidthDp < 600; }
    /** The icon of the row added next. */
    public SettingsView with(int res) { icon = res; return this; }

    private LinearLayout row(String name, String about, View end, OnClickListener l) {
        Context c = getContext();
        if (group.getChildCount() > 0) {
            View line = new View(c);
            line.setBackgroundColor(Ui.HAIR);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 1);
            lp.leftMargin = Ui.dp(c, icon != 0 ? 62 : 20);
            group.addView(line, lp);
        }
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Ui.dp(c, 64));
        r.setPadding(Ui.dp(c, 20), Ui.dp(c, 10), Ui.dp(c, 20), Ui.dp(c, 10));
        r.setBackground(Ui.pressable(c, 0, 0));
        LinearLayout words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(Ui.text(c, name, 17, Ui.TEXT));
        if (about != null) {
            TextView a = Ui.text(c, about, 14, Ui.SOFT);
            a.setPadding(0, Ui.dp(c, 3), Ui.dp(c, 16), 0);
            words.addView(a);
        }
        if (icon != 0) {
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24));
            ip.rightMargin = Ui.dp(c, 18);
            r.addView(Ui.icon(c, icon, Ui.TEXT), ip);
            icon = 0;
        }
        r.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        if (end != null && !(below && narrow())) {
            if (end instanceof TextView) {
                ((TextView) end).setMaxWidth(Math.round(Math.min(Ui.dp(c, 760), getResources().getDisplayMetrics().widthPixels) * 0.42f));
                ((TextView) end).setGravity(Gravity.END);
                end.setPadding(Ui.dp(c, 12), 0, 0, 0);
            }
            r.addView(end);
        }
        r.setOnClickListener(l);
        group.addView(r);
        if (end != null && below && narrow()) {
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setPadding(Ui.dp(c, 8), 0, Ui.dp(c, 20), Ui.dp(c, 16));
            hs.addView(end);
            group.addView(hs);
        }
        below = false;
        return r;
    }

    /** A row whose current value is shown at its end. */
    public void value(String name, String about, String value, Runnable run) { row(name, about, Ui.text(getContext(), value, 16, Ui.ACCENT), v -> run.run()); }
    public void info(String name, String value) { row(name, null, Ui.text(getContext(), value, 16, Ui.SOFT), null).setClickable(false); }
    public void action(String name, String about, Runnable run) { row(name, about, Ui.text(getContext(), "›", 24, Ui.SOFT), v -> run.run()); }

    /** Colour dots to pick from. */
    public void colors(String name, int[] colors, int now, IntConsumer set) { below = true; row(name, null, dots(getContext(), name, colors, now, set), null).setClickable(false); }
    public static View dots(Context c, String name, int[] colors, int now, IntConsumer set) {
        LinearLayout dots = new LinearLayout(c);
        for (int i = 0; i < colors.length; i++) {
            View d = new View(c);
            android.graphics.drawable.GradientDrawable g = Ui.shape(c, colors[i], 14);
            if (i == now) g.setStroke(Ui.dp(c, 3), Ui.TEXT);
            d.setBackground(g);
            d.setContentDescription(name + " " + (i + 1));
            int k = i;
            d.setOnClickListener(v -> set.accept(k));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 28), Ui.dp(c, 28));
            lp.leftMargin = Ui.dp(c, 12);
            dots.addView(d, lp);
        }
        return dots;
    }
    /** Pictures to pick from; a null picture is the "choose your own" tile. */
    public void pictures(String name, Bitmap[] pics, int now, IntConsumer set) {
        below = true;
        row(name, null, tiles(getContext(), name, pics, now, set), null).setClickable(false);
    }
    public static View tiles(Context c, String name, Bitmap[] pics, int now, IntConsumer set) {
        LinearLayout tiles = new LinearLayout(c);
        for (int i = 0; i < pics.length; i++) {
            FrameLayout t = new FrameLayout(c);
            t.setBackground(Ui.shape(c, i == now ? Ui.TEXT : Ui.GLASS, 12));
            int b = Ui.dp(c, 3);
            t.setPadding(b, b, b, b);
            if (pics[i] != null) {
                ImageView v = new ImageView(c);
                v.setScaleType(ImageView.ScaleType.CENTER_CROP);
                v.setImageBitmap(pics[i]);
                v.setBackground(Ui.shape(c, Ui.CARD, 10));
                v.setClipToOutline(true);
                t.addView(v, new LayoutParams(-1, -1));
            } else t.addView(Ui.text(c, "＋", 22, i == now ? Ui.INK : Ui.SOFT), new LayoutParams(-2, -2, Gravity.CENTER));
            t.setContentDescription(name + " " + (i + 1));
            int k = i;
            t.setOnClickListener(v -> set.accept(k));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 76), Ui.dp(c, 50));
            lp.leftMargin = Ui.dp(c, 8);
            tiles.addView(t, lp);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(tiles);
        return hs;
    }

    public void toggle(String name, String about, boolean on, Consumer<Boolean> set) {
        Switch s = new Switch(getContext());
        s.setChecked(on);
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new android.content.res.ColorStateList(states, new int[]{Ui.ACCENT, Ui.SOFT}));
        s.setTrackTintList(new android.content.res.ColorStateList(states, new int[]{Ui.ACCENT, Ui.SOFT}));
        s.setClickable(false);
        s.setFocusable(false);
        row(name, about, s, v -> { s.toggle(); set.accept(s.isChecked()); });
    }

    public void choice(String name, String about, String[] options, int now, IntConsumer set) {
        TextView value = Ui.text(getContext(), options[now], 16, Ui.ACCENT);
        int[] at = {now};
        row(name, about, value, v -> new AlertDialog.Builder(getContext()).setTitle(name).setSingleChoiceItems(options, at[0], (d, i) -> {
            at[0] = i;
            value.setText(options[i]);
            set.accept(i);
            d.dismiss();
        }).show());
    }
}
