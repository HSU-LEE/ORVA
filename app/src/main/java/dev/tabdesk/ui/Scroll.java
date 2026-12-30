package dev.tabdesk.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.widget.ScrollView;

/**
 * A scrolling page that uses the whole screen. Its padding (status bar, navigation bar) moves with the content, and
 * content fades out towards an edge it continues behind, instead of being cut off in a straight line.
 */
public class Scroll extends ScrollView {
    private final Paint p = new Paint();
    private final int soft;

    public Scroll(Context c) {
        super(c);
        soft = Ui.dp(c, 22);
        setClipToPadding(false);
        setVerticalScrollBarEnabled(false);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    @Override protected void dispatchDraw(Canvas c) {
        int y = getScrollY(), h = getHeight(), w = getWidth();
        int above = Math.max(0, y), below = getChildCount() == 0 ? 0 : Math.max(0, getChildAt(0).getHeight() + getPaddingTop() + getPaddingBottom() - y - h);
        if (above == 0 && below == 0) { super.dispatchDraw(c); return; }
        int layer = c.saveLayer(0, y, w, y + h, null);
        super.dispatchDraw(c);
        if (above > 0) edge(c, y, y + getPaddingTop() + soft, above, w);
        if (below > 0) edge(c, y + h, y + h - getPaddingBottom() - soft, below, w);
        c.restoreToCount(layer);
    }
    /** Transparent at the edge, solid where the clear area begins; comes in gently as scrolling starts. */
    private void edge(Canvas c, float from, float to, int hidden, int w) {
        int start = Math.round(255 * (1 - Math.min(1f, hidden / (float) soft)));
        p.setShader(new LinearGradient(0, from, 0, to, start << 24, 0xff000000, Shader.TileMode.CLAMP));
        c.drawRect(0, Math.min(from, to), w, Math.max(from, to), p);
    }
}
