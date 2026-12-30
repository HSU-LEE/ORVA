package dev.tabdesk.ui;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

/** A short line that names what a gesture just did. */
public class Hud {
    private final TextView t;
    private final Runnable gone;

    public Hud(FrameLayout parent) {
        Context c = parent.getContext();
        t = Ui.bold(c, "", 17);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setMaxWidth(Ui.dp(c, 520));
        t.setPadding(Ui.dp(c, 22), Ui.dp(c, 11), Ui.dp(c, 22), Ui.dp(c, 12));
        t.setBackground(Ui.shape(c, Ui.BAR, 24));
        t.setAlpha(0);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Ui.dp(c, 84);
        parent.addView(t, lp);
        gone = () -> t.animate().alpha(0).setDuration(200).start();
    }

    public void show(String s) {
        if (s == null || s.isEmpty()) return;
        t.setText(s);
        t.bringToFront();
        t.removeCallbacks(gone);
        t.animate().cancel();
        t.setAlpha(1);
        t.postDelayed(gone, 1100);
        t.announceForAccessibility(s);
    }
}
