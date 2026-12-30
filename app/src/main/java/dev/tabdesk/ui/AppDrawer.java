package dev.tabdesk.ui;

import dev.tabdesk.R;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The tablet's own apps, so nothing is out of reach when TabDesk is the home screen. */
public class AppDrawer extends FrameLayout {
    private static final class App { String name; ComponentName id; Drawable icon; ResolveInfo info; }
    private final List<App> all = new ArrayList<>(), shown = new ArrayList<>();
    private final EditText search;
    private final Adapter adapter = new Adapter();
    private final Runnable onClose;

    private GridView grid;
    /** The list of apps runs on behind the navigation bar. */
    @Override public void setPadding(int l, int t, int r, int b) {
        super.setPadding(l, t, r, 0);
        if (grid != null) grid.setPadding(0, Ui.dp(getContext(), 20), 0, b + Ui.dp(getContext(), 40));
    }
    public AppDrawer(Context c, Runnable onClose) {
        super(c);
        this.onClose = onClose;
        setClickable(true);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(c, 40);
        col.setPadding(p, Ui.dp(c, 28), p, 0);
        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.bold(c, c.getString(R.string.t_android_apps), 26), new LinearLayout.LayoutParams(0, -2, 1));
        search = new EditText(c);
        search.setHint(getContext().getString(R.string.t_find_an_app));
        search.setSingleLine(true);
        search.setTextColor(Ui.TEXT);
        search.setHintTextColor(Ui.SOFT);
        search.setTextSize(16);
        search.setPadding(Ui.dp(c, 20), 0, Ui.dp(c, 20), 0);
        search.setBackground(Ui.shape(c, Ui.GLASS, 24));
        boolean narrow = c.getResources().getConfiguration().screenWidthDp < 640;
        if (!narrow) top.addView(search, new LinearLayout.LayoutParams(Ui.dp(c, 300), Ui.dp(c, 48)));
        TextView x = Ui.button(c, c.getString(R.string.t_close), false, v -> hide());
        LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(-2, Ui.dp(c, 48));
        xp.leftMargin = Ui.dp(c, 12);
        top.addView(x, xp);
        col.addView(top);
        if (narrow) {
            col.setPadding(Ui.dp(c, 20), Ui.dp(c, 20), Ui.dp(c, 20), 0);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, Ui.dp(c, 48));
            sp.topMargin = Ui.dp(c, 14);
            col.addView(search, sp);
        }
        grid = new GridView(c);
        grid.setVerticalFadingEdgeEnabled(true);
        grid.setFadingEdgeLength(Ui.dp(c, 24));
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(Ui.dp(c, narrow ? 84 : 116));
        grid.setVerticalSpacing(Ui.dp(c, 8));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(Ui.clear());
        grid.setPadding(0, Ui.dp(c, 20), 0, Ui.dp(c, 40));
        grid.setClipToPadding(false);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((a, v, i, id) -> launch(shown.get(i)));
        col.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        addView(col, new LayoutParams(-1, -1));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) { filter(); }
            @Override public void afterTextChanged(Editable s) { }
        });
        search.setOnEditorActionListener((v, id, e) -> { if (!shown.isEmpty()) launch(shown.get(0)); return true; });
        setVisibility(GONE);
    }

    public boolean open() { return getVisibility() == VISIBLE; }

    public void show(Bitmap behind) {
        setBackground(Ui.frosted(getContext(), behind));
        Ui.enter(this);
        search.setText("");
        PackageManager pm = getContext().getPackageManager();
        new Thread(() -> {
            List<App> found = new ArrayList<>();
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                if (r.activityInfo.packageName.equals(getContext().getPackageName())) continue;
                App a = new App();
                a.name = r.loadLabel(pm).toString();
                a.id = new ComponentName(r.activityInfo.packageName, r.activityInfo.name);
                a.info = r;
                found.add(a);
            }
            Collator k = Collator.getInstance(getResources().getConfiguration().getLocales().get(0));
            found.sort((a, b) -> k.compare(a.name, b.name));
            post(() -> { all.clear(); all.addAll(found); filter(); });
            for (App a : found) { a.icon = a.info.loadIcon(pm); }
            post(adapter::notifyDataSetChanged);
        }, "apps").start();
    }

    public void hide() {
        if (!open()) return;
        getContext().getSystemService(InputMethodManager.class).hideSoftInputFromWindow(getWindowToken(), 0);
        setVisibility(GONE);
        onClose.run();
    }

    private void launch(App a) {
        hide();
        try { getContext().startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)); }
        catch (RuntimeException e) { android.widget.Toast.makeText(getContext(), getContext().getString(R.string.t_this_app_cannot_be_opened), android.widget.Toast.LENGTH_SHORT).show(); }
    }

    private void filter() {
        String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (App a : all) if (q.isEmpty() || a.name.toLowerCase(Locale.ROOT).contains(q)) shown.add(a);
        adapter.notifyDataSetChanged();
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View old, ViewGroup parent) {
            LinearLayout b = (LinearLayout) old;
            Context c = getContext();
            if (b == null) {
                b = new LinearLayout(c);
                b.setOrientation(LinearLayout.VERTICAL);
                b.setGravity(Gravity.CENTER_HORIZONTAL);
                b.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, 10));
                b.addView(new ImageView(c), new LinearLayout.LayoutParams(Ui.dp(c, 56), Ui.dp(c, 56)));
                TextView t = Ui.text(c, "", 13, Ui.TEXT);
                t.setGravity(Gravity.CENTER);
                t.setMaxLines(1);
                t.setEllipsize(TextUtils.TruncateAt.END);
                t.setPadding(Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 4), 0);
                b.addView(t);
            }
            App a = shown.get(i);
            ((ImageView) b.getChildAt(0)).setImageDrawable(a.icon);
            ((TextView) b.getChildAt(1)).setText(a.name);
            return b;
        }
    }
}
