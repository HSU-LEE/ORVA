package dev.tabdesk.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.Consumer;

/** Darkens the screen and lets the person draw a frame; what it holds becomes the picture. */
public class ShotView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Runnable onClose;
    private Consumer<RectF> take;
    private float x0, y0;
    private boolean drawing;

    public ShotView(Context c, Runnable onClose) { super(c); this.onClose = onClose; setFocusableInTouchMode(true); setVisibility(GONE); }
    public boolean open() { return getVisibility() == VISIBLE; }
    public void start(Consumer<RectF> take) { this.take = take; r.setEmpty(); drawing = false; setVisibility(VISIBLE); bringToFront(); requestFocus(); invalidate(); }
    public void hide() { if (open()) { setVisibility(GONE); onClose.run(); } }

    @Override public boolean onKeyDown(int k, KeyEvent e) { if (k == KeyEvent.KEYCODE_ESCAPE) { hide(); return true; } return super.onKeyDown(k, e); }
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0 = e.getX(); y0 = e.getY(); drawing = true; // fall through
            case MotionEvent.ACTION_MOVE: r.set(Math.min(x0, e.getX()), Math.min(y0, e.getY()), Math.max(x0, e.getX()), Math.max(y0, e.getY())); invalidate(); break;
            case MotionEvent.ACTION_UP:
                performClick();
                RectF got = new RectF(r);
                hide();
                // A tap is a way out, not a picture of nothing.
                if (got.width() > Ui.dp(getContext(), 16) && got.height() > Ui.dp(getContext(), 16)) take.accept(got);
                break;
            case MotionEvent.ACTION_CANCEL: hide(); break;
            default:
        }
        return true;
    }
    @Override public boolean performClick() { return super.performClick(); }
    @Override protected void onDraw(Canvas c) {
        int s = c.save();
        if (drawing) c.clipOutRect(r);
        c.drawColor(0x66000000);
        c.restoreToCount(s);
        if (!drawing) return;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(getContext(), 2));
        p.setColor(0xffffffff);
        c.drawRect(r, p);
    }
}
