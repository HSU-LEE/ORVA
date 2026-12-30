package dev.tabdesk.ui;

import dev.tabdesk.R;
import android.content.Context;
import android.animation.TimeInterpolator;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

/** The ORVA look: quiet graphite, generous space, white controls, the brand colours only as light. */
public final class Ui {
    /** Set by {@link #theme} before any view is built. */
    public static int INK, DEEP, CARD, ACCENT, TEXT, SOFT, GLASS, BAR, HAIR;
    public static boolean light;
    public static void theme(boolean lightMode, int accent) {
        light = lightMode;
        INK = DEEP = light ? 0xfff3f4f7 : 0xff101318;
        CARD = light ? 0xffe3e6eb : 0xff232830;
        TEXT = light ? 0xff1b1e24 : 0xfff5f6f8;
        SOFT = light ? 0xff646b77 : 0xff9aa1ac;
        GLASS = light ? 0x14000000 : 0x1affffff;
        HAIR = light ? 0x14000000 : 0x1affffff;
        BAR = light ? 0xe6fbfbfd : 0xd9262b33;
        // The accent as text must stay readable on white.
        ACCENT = light ? blend(accent, 0xff000000, 0.45f) : accent;
    }
    static int blend(int a, int b, float k) {
        int r = 0xff;
        for (int s = 16; s >= 0; s -= 8) r = r << 8 | Math.round((a >> s & 255) * (1 - k) + (b >> s & 255) * k);
        return r;
    }
    /** Leaves quickly and settles softly; used for everything that moves. */
    public static final TimeInterpolator EASE = new PathInterpolator(0.2f, 0.9f, 0.25f, 1f);
    private Ui() { }

    /** The page background: graphite with two faint pools of light. */
    public static Drawable page(Context c) {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, light ? new int[]{0xfffafbfc, 0xffeceff3} : new int[]{0xff181c23, 0xff0c0e12});
        return new LayerDrawable(new Drawable[]{base, glow(c, 0x2622d3ee, 0.12f, 0.04f), glow(c, 0x2e8b5cf6, 0.9f, 0.98f)});
    }
    private static Drawable glow(Context c, int color, float x, float y) {
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setColors(new int[]{color, color & 0xffffff});
        g.setGradientCenter(x, y);
        g.setGradientRadius(c.getResources().getDisplayMetrics().widthPixels * 0.55f);
        return g;
    }
    /** Frosted copy of what is behind: shrink hard, let filtering smooth it, then tint. */
    public static Drawable frosted(Context c, Bitmap behind) {
        if (behind == null) return page(c);
        Bitmap b = behind;
        for (int w = b.getWidth() / 2; w > 36; w /= 2) b = Bitmap.createScaledBitmap(b, w, Math.max(1, b.getHeight() * w / b.getWidth()), true);
        for (int w = b.getWidth() * 2; w < 500; w *= 2) b = Bitmap.createScaledBitmap(b, w, Math.max(1, b.getHeight() * w / b.getWidth()), true);
        BitmapDrawable d = new BitmapDrawable(c.getResources(), b);
        d.setGravity(android.view.Gravity.FILL);
        d.setFilterBitmap(true);
        return new LayerDrawable(new Drawable[]{d, new ColorDrawable(light ? 0xb8f3f4f7 : 0xa60e1116)});
    }
    public static void enter(View v) {
        v.setAlpha(0);
        v.setScaleX(1.03f);
        v.setScaleY(1.03f);
        v.setVisibility(View.VISIBLE);
        v.bringToFront();
        v.animate().alpha(1).scaleX(1).scaleY(1).setDuration(280).setInterpolator(EASE).start();
    }
    public static void leave(View v, Runnable after) {
        v.animate().alpha(0).scaleX(1.02f).scaleY(1.02f).setDuration(180).setInterpolator(EASE).withEndAction(() -> {
            v.setVisibility(View.GONE);
            if (after != null) after.run();
        }).start();
    }

    public static ImageView icon(Context c, int res, int color) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
        return v;
    }
    public static ImageView mark(Context c) { ImageView v = new ImageView(c); v.setImageResource(R.drawable.orva_mark); return v; }
    /** The ORVA lettering, in the colour of the text around it. */
    public static ImageView word(Context c) {
        ImageView v = new ImageView(c);
        v.setImageResource(R.drawable.orva_word);
        v.setAdjustViewBounds(true);
        v.setImageTintList(ColorStateList.valueOf(TEXT));
        v.setContentDescription("ORVA");
        return v;
    }
    public static String appName(Context c, String cls) {
        String k = cls.toLowerCase(java.util.Locale.ROOT);
        if (k.contains("claude")) return "Claude";
        if (k.equals("code")) return "VS Code";
        if (k.contains("terminal")) return c.getString(R.string.t_terminal);
        if (k.contains("firefox")) return c.getString(R.string.t_browser);
        if (k.contains("thunar")) return c.getString(R.string.t_files);
        if (k.contains("mousepad")) return c.getString(R.string.t_text_editor);
        return cls.isEmpty() ? c.getString(R.string.t_program) : cls;
    }
    public static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    public static GradientDrawable shape(Context c, int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radius));
        return g;
    }
    public static Drawable pressable(Context c, int color, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(light ? 0x1f000000 : 0x33ffffff), color == 0 ? null : shape(c, color, radius), shape(c, Color.WHITE, radius));
    }
    public static TextView text(Context c, String s, float size, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }
    public static TextView bold(Context c, String s, float size) {
        TextView t = text(c, s, size, TEXT);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setLetterSpacing(-0.01f);
        return t;
    }
    public static TextView button(Context c, String s, boolean strong, View.OnClickListener l) {
        TextView t = text(c, s, 16, strong ? INK : TEXT);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 22), 0, dp(c, 22), 0);
        t.setMinHeight(dp(c, 48));
        t.setBackground(pressable(c, strong ? TEXT : GLASS, 24));
        t.setOnClickListener(l);
        t.setFocusable(true);
        // A press gives way slightly instead of flashing.
        t.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
            else if (e.getActionMasked() != android.view.MotionEvent.ACTION_MOVE) v.animate().scaleX(1).scaleY(1).setDuration(260).setInterpolator(EASE).start();
            return false;
        });
        return t;
    }
    public static Drawable clear() { return new ColorDrawable(0); }
}
