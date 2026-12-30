package dev.tabdesk.ui;

import android.content.Context;
import android.widget.LinearLayout;

/** A vertical list with a comfortable reading width that still fits when the window becomes narrower. */
public class Column extends LinearLayout {
    private final int max;
    public Column(Context c, int maxDp) {
        super(c);
        max = Ui.dp(c, maxDp);
        setOrientation(VERTICAL);
    }
    @Override protected void onMeasure(int w, int h) { super.onMeasure(MeasureSpec.makeMeasureSpec(Math.min(max, MeasureSpec.getSize(w)), MeasureSpec.EXACTLY), h); }
}
