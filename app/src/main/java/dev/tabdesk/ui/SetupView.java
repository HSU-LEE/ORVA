package dev.tabdesk.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Consumer;

import dev.tabdesk.R;

/** First-run setup: one question per page, each with a sensible answer already chosen. */
public class SetupView extends FrameLayout {
    /** Fills one page through the add methods below. */
    public interface Pages { int count(); void build(int page, SetupView to); void done(); void moved(int page); }

    private final Pages pages;
    private final LinearLayout content, dots;
    private final Scroll scroll;
    private final FrameLayout foot;
    /** Room for the bars around the screen: above it scrolls with the page, below it stays under the buttons. */
    @Override public void setPadding(int l, int t, int r, int b) {
        if (foot == null) return;
        int p = Ui.dp(getContext(), 24);
        scroll.setPadding(l, t, r, 0);
        foot.setPadding(l + p, Ui.dp(getContext(), 8), r + p, b + p);
    }
    private final TextView back, next;
    private int at;

    public SetupView(Context c, Pages pages) {
        super(c);
        this.pages = pages;
        setClickable(true);
        setBackground(Ui.page(c));
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        scroll = new Scroll(c);
        scroll.setFillViewport(true);
        FrameLayout mid = new FrameLayout(c);
        content = new Column(c, 640);
        content.setGravity(Gravity.CENTER);
        content.setPadding(Ui.dp(c, 24), Ui.dp(c, 28), Ui.dp(c, 24), Ui.dp(c, 16));
        mid.addView(content, new LayoutParams(-1, -1, Gravity.CENTER_HORIZONTAL));
        scroll.addView(mid, new LayoutParams(-1, -1));
        col.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        foot = new FrameLayout(c);
        int p = Ui.dp(c, 24);
        foot.setPadding(p, Ui.dp(c, 8), p, p);
        back = Ui.button(c, c.getString(R.string.t_back), false, v -> go(at - 1, -1));
        next = Ui.button(c, "", true, v -> { if (next().isEnabled()) go(at + 1, 1); });
        dots = new LinearLayout(c);
        foot.addView(back, new LayoutParams(-2, Ui.dp(c, 48), Gravity.START | Gravity.CENTER_VERTICAL));
        foot.addView(dots, new LayoutParams(-2, -2, Gravity.CENTER));
        foot.addView(next, new LayoutParams(-2, Ui.dp(c, 48), Gravity.END | Gravity.CENTER_VERTICAL));
        col.addView(foot);
        addView(col, new LayoutParams(-1, -1));
        setVisibility(GONE);
    }
    private TextView next() { return next; }

    public boolean open() { return getVisibility() == VISIBLE; }
    public void start(int page) {
        animate().cancel(); // leaving had faded it out
        setAlpha(1);
        setScaleX(1);
        setScaleY(1);
        setVisibility(VISIBLE);
        bringToFront();
        at = Math.max(0, Math.min(page, pages.count() - 1));
        fill();
    }
    public boolean goBack() { if (at == 0) return false; go(at - 1, -1); return true; }
    /** Rebuilds the current page after something on it changed. */
    public void refresh() { int y = scroll.getScrollY(); fill(); scroll.post(() -> scroll.scrollTo(0, y)); }
    public void allowNext(boolean ok) { next.setEnabled(ok); next.setAlpha(ok ? 1 : 0.35f); }

    private void go(int page, int way) {
        clearFocus();
        getContext().getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
        if (page < 0) return;
        if (page >= pages.count()) { Ui.leave(this, pages::done); return; }
        float d = Ui.dp(getContext(), 48) * way;
        content.animate().alpha(0).translationX(-d).setDuration(130).withEndAction(() -> {
            at = page;
            pages.moved(page);
            fill();
            scroll.scrollTo(0, 0);
            content.setTranslationX(d);
            content.animate().alpha(1).translationX(0).setDuration(320).setInterpolator(Ui.EASE).start();
        }).start();
    }

    private void fill() {
        Context c = getContext();
        content.removeAllViews();
        allowNext(true);
        next.setText(at == 0 ? R.string.s_start_now : R.string.t_continue);
        back.setVisibility(at == 0 ? INVISIBLE : VISIBLE);
        dots.removeAllViews();
        for (int i = 0; i < pages.count(); i++) {
            View d = new View(c);
            d.setBackground(Ui.shape(c, i == at ? Ui.TEXT : Ui.SOFT & 0x66ffffff, 4));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, i == at ? 20 : 7), Ui.dp(c, 7));
            lp.leftMargin = lp.rightMargin = Ui.dp(c, 3);
            dots.addView(d, lp);
        }
        pages.build(at, this);
    }

    // ---- building blocks ----

    private LinearLayout.LayoutParams under(int gap) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2); l.topMargin = Ui.dp(getContext(), gap); return l; }

    public void brand(String word, String line) {
        Context c = getContext();
        boolean low = c.getResources().getConfiguration().screenHeightDp < 480;
        content.addView(Ui.mark(c), new LinearLayout.LayoutParams(Ui.dp(c, low ? 72 : 128), Ui.dp(c, low ? 72 : 128)));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-2, Ui.dp(c, low ? 26 : 40));
        wp.topMargin = Ui.dp(c, low ? 14 : 30);
        content.addView(Ui.word(c), wp);
        TextView s = Ui.text(c, line, 17, Ui.SOFT);
        s.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, low ? 16 : 40));
        TextView w = Ui.bold(c, word, 24);
        for (TextView v : new TextView[]{s, w}) {
            v.setGravity(Gravity.CENTER);
            content.addView(v, new LinearLayout.LayoutParams(-1, -2));
        }
    }
    public void title(String t, String why) {
        Context c = getContext();
        TextView v = Ui.text(c, t, c.getResources().getConfiguration().smallestScreenWidthDp < 600 ? 26 : 32, Ui.TEXT);
        v.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        v.setGravity(Gravity.CENTER);
        content.addView(v, under(0));
        if (why != null) {
            TextView w = Ui.text(c, why, 16, Ui.SOFT);
            w.setGravity(Gravity.CENTER);
            w.setLineSpacing(0, 1.25f);
            content.addView(w, under(10));
        }
        content.addView(new View(c), new LinearLayout.LayoutParams(1, Ui.dp(c, 24)));
    }
    /** A selectable card. */
    public void option(String name, String about, boolean on, Runnable pick) {
        Context c = getContext();
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Ui.dp(c, 60));
        r.setPadding(Ui.dp(c, 20), Ui.dp(c, 10), Ui.dp(c, 20), Ui.dp(c, 10));
        r.setBackground(Ui.pressable(c, on ? Ui.ACCENT & 0x30ffffff : Ui.GLASS, 16));
        LinearLayout w = new LinearLayout(c);
        w.setOrientation(LinearLayout.VERTICAL);
        w.addView(Ui.text(c, name, 17, Ui.TEXT));
        if (about != null) { TextView a = Ui.text(c, about, 14, Ui.SOFT); a.setPadding(0, Ui.dp(c, 2), 0, 0); w.addView(a); }
        r.addView(w, new LinearLayout.LayoutParams(0, -2, 1));
        TextView tick = Ui.bold(c, on ? "✓" : "", 18);
        tick.setTextColor(Ui.ACCENT);
        r.addView(tick);
        r.setSelected(on);
        r.setOnClickListener(v -> pick.run());
        content.addView(r, under(8));
    }
    /** A row with a button that opens something, or a tick once it is done. */
    public void task(String name, String about, boolean done, String verb, Runnable run) {
        if (done) { option(name, about, true, () -> { }); return; }
        option(name, about, false, run);
        LinearLayout r = (LinearLayout) content.getChildAt(content.getChildCount() - 1);
        r.removeViewAt(1);
        TextView b = Ui.button(getContext(), verb, true, v -> run.run());
        b.setTextSize(14);
        r.addView(b, new LinearLayout.LayoutParams(-2, Ui.dp(getContext(), 40)));
    }
    public EditText field(String label, String value, String hint, Consumer<String> typed) {
        Context c = getContext();
        TextView l = Ui.text(c, label, 14, Ui.SOFT);
        content.addView(l, under(16));
        EditText e = edit(c, value, hint, typed);
        content.addView(e, new LinearLayout.LayoutParams(-1, Ui.dp(c, 54)));
        return e;
    }
    public static EditText edit(Context c, String value, String hint, Consumer<String> typed) {
        EditText e = new EditText(c);
        e.setText(value);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(18);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.SOFT);
        e.setPadding(Ui.dp(c, 18), 0, Ui.dp(c, 18), 0);
        e.setBackground(Ui.shape(c, Ui.GLASS, 14));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE);
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) { typed.accept(s.toString()); }
            @Override public void afterTextChanged(Editable s) { }
        });
        return e;
    }
    public TextView note(String s) {
        TextView t = Ui.text(getContext(), s, 14, Ui.SOFT);
        content.addView(t, under(8));
        return t;
    }
    /** Any other view, such as a row of pictures. */
    public void custom(View v) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.topMargin = Ui.dp(getContext(), 14); content.addView(v, l); }
}
