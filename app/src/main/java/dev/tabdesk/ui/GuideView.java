package dev.tabdesk.ui;

import dev.tabdesk.R;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import dev.tabdesk.gesture.GestureEngine;
import dev.tabdesk.gesture.GestureEngine.Action;

/** Teaches the gestures by letting people do them, with the same recogniser the desktop uses. */
public class GuideView extends FrameLayout {
    /** What the drawing shows: fingers, direction and whether they close (<1) or open (>1). */
    static final class Step {
        final int title, why, fingers; final float dx, dy, scale; final boolean hold; final List<String> ok;
        Step(int title, int why, int fingers, float dx, float dy, float scale, boolean hold, String... ok) {
            this.title = title; this.why = why; this.fingers = fingers; this.dx = dx; this.dy = dy; this.scale = scale; this.hold = hold; this.ok = Arrays.asList(ok);
        }
    }
    static final Step[] STEPS = {
            new Step(R.string.t_swipe_with_one_finger, R.string.t_content_scrolls_along_with_your_finger, 1, 0, -1, 1, false, "scroll1"),
            new Step(R.string.t_press_hold_and_lift, R.string.t_opens_the_right_click_menu_keep, 1, 0, 0, 1, true, "right", "drag"),
            new Step(R.string.t_spread_two_fingers, R.string.t_zooms_in_up_to_four_times, 2, 0, 0, 1.9f, false, "zoom"),
            new Step(R.string.t_three_fingers_up, R.string.t_see_all_open_windows_at_once, 3, 0, -1, 1, false, Action.SWITCHER.name()),
            new Step(R.string.t_three_fingers_sideways, R.string.t_go_straight_to_the_next_or, 3, -1, 0, 1, false, Action.NEXT_WINDOW.name(), Action.PREV_WINDOW.name()),
            new Step(R.string.t_pinch_three_fingers, R.string.t_copies_the_selection_spread_to_paste, 3, 0, 0, 0.45f, false, Action.COPY.name()),
            new Step(R.string.t_four_fingers_sideways, R.string.t_puts_the_window_on_half_of, 4, -1, 0, 1, false, Action.SNAP_LEFT.name(), Action.SNAP_RIGHT.name()),
            new Step(R.string.t_pinch_four_fingers, R.string.t_opens_the_main_menu_spread_to, 4, 0, 0, 0.45f, false, Action.LAUNCHER.name()),
    };

    private final LinearLayout row;
    private final Scroll left;
    private final TextView count, title, why, result, skip, prev, next;
    private final Pad pad;
    private Runnable onDone;
    private int at;
    private boolean passed;
    private final Runnable advance = () -> go(at + 1);

    public GuideView(Context c) {
        super(c);
        setBackground(Ui.page(c));
        setClickable(true);
        row = new LinearLayout(c);
        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_VERTICAL);
        count = Ui.text(c, "", 14, Ui.ACCENT);
        title = Ui.bold(c, "", 30);
        title.setPadding(0, Ui.dp(c, 8), 0, Ui.dp(c, 10));
        why = Ui.text(c, "", 17, Ui.SOFT);
        why.setLineSpacing(0, 1.25f);
        result = Ui.bold(c, "", 17);
        result.setTextColor(Ui.ACCENT);
        result.setPadding(0, Ui.dp(c, 18), 0, Ui.dp(c, 18));
        Flow nav = new Flow(c, 10);
        prev = Ui.button(c, c.getString(R.string.t_back), false, v -> go(at - 1));
        next = Ui.button(c, c.getString(R.string.t_next), false, v -> go(at + 1));
        skip = Ui.button(c, c.getString(R.string.t_skip), false, v -> finish());
        for (TextView b : new TextView[]{prev, next, skip}) {
            nav.addView(b, new android.view.ViewGroup.LayoutParams(-2, -2));
        }
        left.addView(count); left.addView(title); left.addView(why); left.addView(result); left.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        // On a low screen, or with large text, the words scroll.
        Scroll words = new Scroll(c);
        words.setFillViewport(true);
        words.addView(left, new LayoutParams(-1, -1));
        this.left = words;
        pad = new Pad(c);
        row.addView(words);
        row.addView(pad);
        addView(row, new LayoutParams(-1, -1));
        setVisibility(GONE);
    }

    private int shape = -1;
    /** Words beside the practice area, or above it on tall screens. Decided before measuring, so nothing is laid out twice. */
    @Override protected void onMeasure(int ws, int hs) {
        Context c = getContext();
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        boolean tall = h > w, small = Math.min(w, h) < Ui.dp(c, 480);
        int now = (tall ? 1 : 0) + (small ? 2 : 0);
        if (now != shape) {
            shape = now;
            int p = Ui.dp(c, small ? 20 : 44), gap = Ui.dp(c, small ? 16 : 32);
            row.setPadding(p, p, p, p);
            row.setOrientation(tall ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            title.setTextSize(small ? 24 : 32);
            why.setTextSize(small ? 15 : 17);
            left.setLayoutParams(tall ? new LinearLayout.LayoutParams(-1, -2) : new LinearLayout.LayoutParams(0, -1, 2));
            LinearLayout.LayoutParams pp = tall ? new LinearLayout.LayoutParams(-1, 0, 1) : new LinearLayout.LayoutParams(0, -1, 3);
            if (tall) pp.topMargin = gap; else pp.leftMargin = gap;
            pad.setLayoutParams(pp);
        }
        super.onMeasure(ws, hs);
    }

    public boolean open() { return getVisibility() == VISIBLE; }

    public void start(Runnable done) {
        onDone = done;
        Ui.enter(this);
        go(0);
    }
    public void finish() {
        removeCallbacks(advance);
        setVisibility(GONE);
        Runnable r = onDone;
        onDone = null;
        if (r != null) r.run();
    }

    void go(int i) {
        removeCallbacks(advance);
        if (i >= STEPS.length) { finish(); return; }
        at = Math.max(0, i);
        passed = false;
        Step s = STEPS[at];
        count.setText((at + 1) + " / " + STEPS.length);
        title.setText(s.title);
        why.setText(s.why);
        result.setText(getContext().getString(R.string.t_try_it_in_the_practice_area));
        prev.setVisibility(at == 0 ? GONE : VISIBLE);
        next.setText(at == STEPS.length - 1 ? getContext().getString(R.string.t_done_2) : getContext().getString(R.string.t_next));
        pad.invalidate();
    }

    private void did(String what) {
        if (passed || !STEPS[at].ok.contains(what)) return;
        passed = true;
        result.setText(getContext().getString(R.string.t_well_done));
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        pad.invalidate();
        postDelayed(advance, 1100);
    }

    /** Draws the example and recognises the attempt. */
    private final class Pad extends View implements GestureEngine.Out {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final GestureEngine g;
        private final float[] xs = new float[16], ys = new float[16];
        private final List<float[]> touches = new ArrayList<>();
        private float zoomed = 1, scrolled;
        private int fingers;
        private final Runnable hold = () -> { gTick(); };

        Pad(Context c) {
            super(c);
            g = new GestureEngine(this, ViewConfiguration.get(c).getScaledTouchSlop(), Ui.dp(c, 56));
        }
        private void gTick() { g.tick(SystemClock.uptimeMillis()); }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), u = Ui.dp(getContext(), 1);
            r.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setColor(passed ? Ui.ACCENT & 0x33ffffff : Ui.GLASS);
            cv.drawRoundRect(r, 28 * u, 28 * u, p);
            if (!touches.isEmpty()) {
                p.setColor(Ui.TEXT & 0x99ffffff);
                for (float[] t : touches) cv.drawCircle(t[0], t[1], 30 * u, p);
                return;
            }
            if (passed) return;
            // The example loops: rest, move, rest.
            Step s = STEPS[at];
            float k = (SystemClock.uptimeMillis() % 2200) / 2200f, m = Math.max(0, Math.min(1, (k - 0.2f) / 0.45f));
            m = m * m * (3 - 2 * m);
            float cx = w / 2 + s.dx * (m - 0.5f) * 200 * u, cy = h / 2 + s.dy * (m - 0.5f) * 200 * u, scale = 1 + (s.scale - 1) * m;
            float ring = s.fingers == 1 ? 0 : s.fingers == 2 ? 62 * u : 84 * u;
            int fade = (int) (255 * Math.min(1, Math.min(k / 0.12f, (1 - k) / 0.15f)));
            for (int i = 0; i < s.fingers; i++) {
                double a = s.fingers == 2 ? -Math.PI / 4 + Math.PI * i : -Math.PI / 2 + 2 * Math.PI * i / s.fingers;
                // For swipes fingers sit side by side; for pinches they sit around the middle.
                float x = s.scale == 1 && s.fingers > 1 ? cx + (i - (s.fingers - 1) / 2f) * 74 * u : cx + (float) Math.cos(a) * ring * scale;
                float y = s.scale == 1 && s.fingers > 1 ? cy + Math.abs(i - (s.fingers - 1) / 2f) * 16 * u : cy + (float) Math.sin(a) * ring * scale;
                p.setColor(Ui.TEXT);
                p.setAlpha(fade * (s.hold ? 120 + (int) (135 * m) : 230) / 255);
                cv.drawCircle(x, y, 26 * u, p);
                if (s.hold) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(4 * u);
                    r.set(x - 42 * u, y - 42 * u, x + 42 * u, y + 42 * u);
                    cv.drawArc(r, -90, 360 * m, false, p);
                    p.setStyle(Paint.Style.FILL);
                }
            }
            if (isShown()) postInvalidateOnAnimation();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked(), skip = -1, n = 0, type = GestureEngine.CANCEL;
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) type = GestureEngine.DOWN;
            else if (a == MotionEvent.ACTION_MOVE) type = GestureEngine.MOVE;
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) { type = GestureEngine.UP; skip = e.getActionIndex(); }
            touches.clear();
            for (int i = 0; i < e.getPointerCount() && n < xs.length; i++) if (i != skip) {
                xs[n] = e.getX(i); ys[n++] = e.getY(i);
                touches.add(new float[]{e.getX(i), e.getY(i)});
            }
            if (a == MotionEvent.ACTION_CANCEL) touches.clear();
            if (a == MotionEvent.ACTION_DOWN) { zoomed = 1; scrolled = 0; getParent().requestDisallowInterceptTouchEvent(true); }
            g.event(type, e.getEventTime(), n, xs, ys);
            removeCallbacks(hold);
            if (g.deadline() >= 0) postDelayed(hold, Math.max(0, g.deadline() - SystemClock.uptimeMillis()));
            invalidate();
            return true;
        }

        @Override public void point(float x, float y) { }
        @Override public void pointBy(float dx, float dy) { }
        @Override public void click(boolean secondary) { if (secondary) did("right"); }
        @Override public void dragStart() { did("drag"); }
        @Override public void dragEnd() { }
        @Override public void scroll(float dx, float dy, int n) { scrolled += Math.abs(dx) + Math.abs(dy); if (scrolled > Ui.dp(getContext(), 60)) did("scroll" + n); }
        @Override public void fling(float vx, float vy, int n) { }
        @Override public void stopFling() { }
        @Override public void zoom(float f, float cx, float cy, float dx, float dy) { zoomed *= f; if (zoomed > 1.25f) did("zoom"); }
        @Override public void zoomEnd() { }
        @Override public void action(Action a) { did(a.name()); }
        @Override public void held() { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); }
    }
}
