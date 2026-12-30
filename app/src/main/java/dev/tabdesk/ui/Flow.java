package dev.tabdesk.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Buttons side by side; those that find no room go on to the next line instead of being squeezed. */
public class Flow extends ViewGroup {
    private final int gap;
    private final boolean centered;
    public Flow(Context c, int gapDp) { this(c, gapDp, false); }
    public Flow(Context c, int gapDp, boolean centered) { super(c); gap = Ui.dp(c, gapDp); this.centered = centered; }

    /** Goes through the lines; returns the height they need. */
    private int place(int width, boolean really) {
        int y = 0;
        for (int from = 0; from < getChildCount(); ) {
            int to = from, used = 0, high = 0;
            for (; to < getChildCount(); to++) {
                View v = getChildAt(to);
                if (v.getVisibility() == GONE) continue;
                int next = used + (used > 0 ? gap : 0) + v.getMeasuredWidth();
                if (used > 0 && next > width) break;
                used = next;
                high = Math.max(high, v.getMeasuredHeight());
            }
            if (really) for (int x = centered ? (width - used) / 2 : 0; from < to; from++) {
                View v = getChildAt(from);
                if (v.getVisibility() == GONE) continue;
                v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
                x += v.getMeasuredWidth() + gap;
            }
            from = to;
            y += high > 0 ? high + gap : 0;
        }
        return Math.max(0, y - gap);
    }
    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED);
        setMeasuredDimension(w, place(w, false));
    }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) { place(r - l, true); }
}
