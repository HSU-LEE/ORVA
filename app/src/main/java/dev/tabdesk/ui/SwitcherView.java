package dev.tabdesk.ui;

import dev.tabdesk.R;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.util.LruCache;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

import dev.tabdesk.linux.Win;

/** All windows as a row of cards. Tap to open, flick a card up to close it. */
public class SwitcherView extends FrameLayout {
    public interface Host {
        /** A picture of this part of the desktop as shown right now, or null. */
        Bitmap crop(int x, int y, int w, int h, float scale);
        void focus(Win w);
        void close(Win w);
        void dismissed();
        /** "new", "remove" or the number of a desktop, from 0. */
        void space(String to);
    }

    private final Host host;
    private final LinearLayout row;
    private final HorizontalScrollView scroller;
    private final TextView empty;
    private final LinearLayout spaces;
    // Covered windows cannot be photographed, so remember how each looked when last visible.
    private final LruCache<Long, Bitmap> shots = new LruCache<>(16);
    private boolean fresh, closing;

    public SwitcherView(Context c, Host host) {
        super(c);
        this.host = host;
        setClickable(true);
        setOnClickListener(v -> hide());
        row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int side = Ui.dp(c, 56);
        row.setPadding(side, 0, side, 0);
        row.setClipToPadding(false);
        row.setClipChildren(false);
        row.setOnClickListener(v -> hide());
        scroller = new HorizontalScrollView(c);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setClipChildren(false);
        scroller.setFillViewport(true);
        scroller.addView(row, new FrameLayout.LayoutParams(-2, -1));
        addView(scroller, new LayoutParams(-1, -1));
        TextView hint = Ui.text(c, c.getString(R.string.t_tap_to_open_swipe_up_to), 14, Ui.SOFT);
        LayoutParams hp = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hp.bottomMargin = Ui.dp(c, 28);
        addView(hint, hp);
        empty = Ui.bold(c, c.getString(R.string.t_no_open_windows), 22);
        addView(empty, new LayoutParams(-2, -2, Gravity.CENTER));
        spaces = new LinearLayout(c);
        spaces.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams sp = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        sp.topMargin = Ui.dp(c, 24);
        HorizontalScrollView run = new HorizontalScrollView(c);
        run.setHorizontalScrollBarEnabled(false);
        run.addView(spaces);
        addView(run, sp);
        setVisibility(GONE);
    }
    /** The desktops there are, the one in view first counted from 0. */
    public void spaces(int now, int count) {
        Context c = getContext();
        spaces.removeAllViews();
        for (int i = 0; i < count; i++) {
            int k = i;
            chip(String.valueOf(i + 1), c.getString(R.string.s_desktop_n, i + 1), i == now, () -> { if (k != now) host.space(String.valueOf(k)); else hide(); });
        }
        if (count < 6) chip("＋", c.getString(R.string.c_space_new), false, () -> host.space("new"));
        if (count > 1) chip("－", c.getString(R.string.s_space_remove), false, () -> host.space("remove"));
    }
    private void chip(String s, String name, boolean on, Runnable r) {
        Context c = getContext();
        TextView t = Ui.text(c, s, 16, on ? Ui.INK : Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setContentDescription(name);
        t.setTooltipText(name);
        t.setBackground(Ui.pressable(c, on ? Ui.TEXT : Ui.GLASS, 14));
        t.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 56), Ui.dp(c, 44));
        lp.leftMargin = lp.rightMargin = Ui.dp(c, 5);
        spaces.addView(t, lp);
    }

    public boolean open() { return getVisibility() == VISIBLE && !closing; }

    /** Shows the dimmed page at once; cards follow with {@link #show}. */
    public void prepare() {
        fresh = true;
        closing = false;
        animate().cancel();
        row.removeAllViews();
        empty.setVisibility(GONE);
        setBackground(Ui.frosted(getContext(), host.crop(0, 0, 1 << 14, 1 << 14, 0.25f)));
        Ui.enter(this);
    }

    public void hide() {
        if (!open()) return;
        closing = true;
        Ui.leave(this, () -> { row.removeAllViews(); setBackground(null); });
        host.dismissed();
    }

    /** @param wins topmost first */
    public void show(List<Win> wins) {
        remember(wins);
        row.removeAllViews();
        empty.setVisibility(wins.isEmpty() ? VISIBLE : GONE);
        int i = 0;
        for (Win w : wins) {
            View card = card(w);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = lp.rightMargin = Ui.dp(getContext(), 14);
            row.addView(card, lp);
            if (fresh) {
                card.setTranslationY(Ui.dp(getContext(), 60));
                card.setAlpha(0);
                card.animate().translationY(0).alpha(1).setStartDelay(Math.min(i++, 5) * 35L).setDuration(420).setInterpolator(Ui.EASE).start();
            }
        }
        row.setGravity(Gravity.CENTER);
        fresh = false;
    }

    /** Takes a picture of every window nothing covers. */
    public void remember(List<Win> wins) {
        for (int i = 0; i < wins.size(); i++) {
            Win w = wins.get(i);
            boolean clear = !w.minimized;
            for (int k = 0; k < i && clear; k++) clear = !w.coveredBy(wins.get(k));
            if (!clear) continue;
            Bitmap b = host.crop(w.x, w.y, w.w, w.h, 0.5f);
            if (b != null) shots.put(w.id, b);
        }
    }

    private View card(Win w) {
        Context c = getContext();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView app = Ui.bold(c, Ui.appName(c, w.app), 15);
        TextView title = Ui.text(c, w.title, 13, Ui.SOFT);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setPadding(Ui.dp(c, 8), 0, 0, 0);
        head.addView(app);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        // Every card has the same height; the width follows the window's shape within limits.
        int vw = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels, vh = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;
        int h = Math.round(vh * 0.52f), wd = Math.max(Ui.dp(c, 220), Math.min(Math.round(h * (w.w / (float) Math.max(1, w.h))), Math.round(vw * 0.62f)));
        ImageView pic = new ImageView(c);
        Bitmap b = shots.get(w.id);
        pic.setBackgroundColor(Ui.CARD);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (b != null) pic.setImageBitmap(b);
        FrameLayout frame = new FrameLayout(c);
        frame.addView(pic, new LayoutParams(-1, -1));
        if (b == null) {
            TextView big = Ui.bold(c, Ui.appName(c, w.app), 24);
            frame.addView(big, new LayoutParams(-2, -2, Gravity.CENTER));
        }
        float r = Ui.dp(c, 20);
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r); }
        });
        frame.setClipToOutline(true);
        frame.setElevation(Ui.dp(c, 10));
        frame.setAlpha(w.minimized ? 0.6f : 1);
        box.addView(head, new LinearLayout.LayoutParams(wd, Ui.dp(c, 34)));
        box.addView(frame, new LinearLayout.LayoutParams(wd, h));
        box.setContentDescription(Ui.appName(c, w.app) + ", " + w.title);
        box.setOnTouchListener(new Flick(w));
        box.setOnClickListener(v -> { hide(); host.focus(w); });
        box.setClipChildren(false);
        return box;
    }

    /** Vertical drags move the card; far or fast enough upwards closes the window. */
    private final class Flick implements OnTouchListener {
        private final Win w;
        private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        private float x0, y0;
        private boolean vertical;
        private VelocityTracker v;
        Flick(Win w) { this.w = w; }

        @Override public boolean onTouch(View card, MotionEvent e) {
            // The card itself moves, so measure in screen coordinates.
            MotionEvent s = MotionEvent.obtain(e);
            s.setLocation(e.getRawX(), e.getRawY());
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getRawX(); y0 = e.getRawY(); vertical = false;
                    v = VelocityTracker.obtain();
                    v.addMovement(s);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (v != null) v.addMovement(s);
                    float dy = e.getRawY() - y0;
                    if (!vertical && Math.abs(dy) > slop && Math.abs(dy) > Math.abs(e.getRawX() - x0)) {
                        vertical = true;
                        card.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (vertical) {
                        card.setTranslationY(dy < 0 ? dy : dy / 4);
                        card.setAlpha(Math.max(0.25f, 1 + Math.min(0, dy) / card.getHeight()));
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    float moved = e.getRawY() - y0;
                    if (vertical) {
                        v.computeCurrentVelocity(1000);
                        if (moved < -card.getHeight() * 0.3f || moved < 0 && v.getYVelocity() < -Ui.dp(getContext(), 900))
                            card.animate().translationY(-card.getHeight() * 1.4f).alpha(0).setDuration(150).withEndAction(() -> { shots.remove(w.id); host.close(w); }).start();
                        else back(card);
                    } else if (Math.hypot(e.getRawX() - x0, moved) < slop) card.performClick();
                    // fall through
                case MotionEvent.ACTION_CANCEL:
                    if (e.getActionMasked() == MotionEvent.ACTION_CANCEL && vertical) back(card);
                    if (v != null) { v.recycle(); v = null; }
                    break;
                default:
            }
            s.recycle();
            return true;
        }
        private void back(View card) { card.animate().translationY(0).alpha(1).setDuration(180).start(); }
    }
}
