package dev.tabdesk.ui;

import dev.tabdesk.R;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** One field that finds everything: programs, files, commands, Android apps, and sums. */
public class SearchView extends FrameLayout {
    public static final class Item {
        final Drawable picture;
        final int icon;
        final String name, about, end;
        final Runnable run;
        /** picture is shown as it is; icon is a line icon used without one. end stands at the right, such as a shortcut. */
        public Item(Drawable picture, int icon, String name, String about, String end, Runnable run) { this.picture = picture; this.icon = icon; this.name = name; this.about = about; this.end = end; this.run = run; }
    }
    public interface Source { List<Item> find(String q); }

    private final Source source;
    private final Runnable onClose;
    private final EditText field;
    private final LinearLayout list, card;
    private final ScrollView scroll;
    private final List<View> rows = new ArrayList<>();
    private List<Item> items = new ArrayList<>();
    private int at;

    public SearchView(Context c, Source source, Runnable onClose) {
        super(c);
        this.source = source;
        this.onClose = onClose;
        setClickable(true);
        setOnClickListener(v -> hide());
        card = new Column(c, 640);
        card.setBackground(Ui.shape(c, Ui.light ? 0xf7fbfbfd : 0xf51d222a, 24));
        card.setElevation(Ui.dp(c, 24));
        card.setClickable(true);
        card.setClipToOutline(true);
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(c, 20), 0, Ui.dp(c, 20), 0);
        top.addView(Ui.icon(c, R.drawable.i_search, Ui.SOFT), new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24)));
        field = new EditText(c);
        field.setHint(R.string.s_search_hint);
        field.setTextSize(21);
        field.setTextColor(Ui.TEXT);
        field.setHintTextColor(Ui.SOFT);
        field.setBackground(null);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        field.setPadding(Ui.dp(c, 14), 0, 0, 0);
        top.addView(field, new LinearLayout.LayoutParams(0, Ui.dp(c, 64), 1));
        card.addView(top);
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dp(c, 8), 0, Ui.dp(c, 8), Ui.dp(c, 8));
        scroll = new ScrollView(c) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(Math.min(Ui.dp(c, 440), MeasureSpec.getSize(h)), MeasureSpec.AT_MOST)); }
        };
        scroll.addView(list);
        card.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));
        LayoutParams lp = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.leftMargin = lp.rightMargin = Ui.dp(c, 16);
        addView(card, lp);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) { fill(); }
            @Override public void afterTextChanged(Editable s) { }
        });
        field.setOnEditorActionListener((v, a, e) -> { if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) run(at); return true; });
        field.setOnKeyListener((v, k, e) -> {
            if (k != KeyEvent.KEYCODE_DPAD_DOWN && k != KeyEvent.KEYCODE_DPAD_UP && k != KeyEvent.KEYCODE_ESCAPE) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN) { if (k == KeyEvent.KEYCODE_ESCAPE) hide(); else select(at + (k == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1)); }
            return true;
        });
        setVisibility(GONE);
    }

    public boolean open() { return getVisibility() == VISIBLE; }
    public void show() {
        ((LayoutParams) card.getLayoutParams()).topMargin = Math.max(Ui.dp(getContext(), 20), Math.round(getResources().getDisplayMetrics().heightPixels * 0.12f));
        setBackgroundColor(Ui.light ? 0x33000000 : 0x66000000);
        field.setText("");
        fill();
        Ui.enter(this);
        field.requestFocus();
        field.postDelayed(() -> getContext().getSystemService(InputMethodManager.class).showSoftInput(field, 0), 80);
    }
    public void hide() {
        if (!open()) return;
        getContext().getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
        setVisibility(GONE);
        onClose.run();
    }
    /** Looks again, for example when the list of files has been read. */
    public void fill() {
        items = source.find(field.getText().toString().trim());
        list.removeAllViews();
        rows.clear();
        Context c = getContext();
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            LinearLayout r = new LinearLayout(c);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(c, 12), Ui.dp(c, 8), Ui.dp(c, 14), Ui.dp(c, 8));
            r.setMinimumHeight(Ui.dp(c, 54));
            ImageView p = it.picture != null ? new ImageView(c) : Ui.icon(c, it.icon, Ui.TEXT);
            if (it.picture != null) p.setImageDrawable(it.picture);
            int size = Ui.dp(c, it.picture != null ? 32 : 24);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(size, size);
            ip.leftMargin = ip.rightMargin = (Ui.dp(c, 40) - size) / 2;
            r.addView(p, ip);
            LinearLayout words = new LinearLayout(c);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 10), 0);
            words.addView(line(it.name, 16, Ui.TEXT));
            if (it.about != null && !it.about.isEmpty()) words.addView(line(it.about, 13, Ui.SOFT));
            r.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            if (it.end != null) r.addView(Ui.text(c, it.end, 13, Ui.SOFT));
            int k = i;
            r.setOnClickListener(v -> run(k));
            list.addView(r);
            rows.add(r);
        }
        at = 0;
        select(0);
        scroll.scrollTo(0, 0);
    }
    private TextView line(String s, float size, int color) {
        TextView t = Ui.text(getContext(), s, size, color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        return t;
    }
    private void select(int i) {
        if (rows.isEmpty()) return;
        at = Math.max(0, Math.min(i, rows.size() - 1));
        for (int k = 0; k < rows.size(); k++) rows.get(k).setBackground(k == at ? Ui.pressable(getContext(), Ui.light ? 0x14000000 : 0x22ffffff, 14) : Ui.pressable(getContext(), 0, 14));
        View v = rows.get(at);
        if (v.getTop() < scroll.getScrollY()) scroll.smoothScrollTo(0, v.getTop());
        else if (v.getBottom() > scroll.getScrollY() + scroll.getHeight()) scroll.smoothScrollTo(0, v.getBottom() - scroll.getHeight());
    }
    private void run(int i) {
        if (i < 0 || i >= items.size()) return;
        Runnable r = items.get(i).run;
        hide();
        r.run();
    }
}
