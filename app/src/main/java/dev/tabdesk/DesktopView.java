package dev.tabdesk;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.SparseIntArray;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.ViewConfiguration;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

import dev.tabdesk.gesture.GestureEngine;
import dev.tabdesk.rfb.RfbClient;

/** Shows the desktop and turns touch, pen, mouse and keyboards into desktop input. */
public class DesktopView extends SurfaceView implements SurfaceHolder.Callback, RfbClient.Listener, GestureEngine.Out {
    interface Host { void onConnected(); void onDisconnected(); void onDesktopClipboard(String text); void onGesture(GestureEngine.Action a); void onModsUsed(); void onZoomChanged(); void onCommand(String action); }

    private static final int LEFT = 1, MIDDLE = 2, RIGHT = 4, UP = 8, DOWN = 16;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect dst = new Rect();
    private final float minFling;
    private final Handler renderer;
    private final java.util.concurrent.atomic.AtomicBoolean drawPending = new java.util.concurrent.atomic.AtomicBoolean();
    // View zoom: magnifies the picture only. panX/panY are the picture's offset in view pixels.
    private volatile float zoom = 1, panX, panY;
    private volatile int keyboardInset;
    private volatile boolean fresh;
    private Host host;
    private volatile RfbClient rfb;
    private Bitmap bmp;
    private volatile int fw = 1, fh = 1;
    private boolean surface;
    private float density = 1.5f;
    boolean softKeyboard, haptics = true;
    final GestureEngine gestures;
    int stickyMods; // bit 0 Ctrl, bit 1 Alt: set from the toolbar, applied to the next key

    public DesktopView(Context c) {
        super(c);
        float dp = c.getResources().getDisplayMetrics().density;
        gestures = new GestureEngine(this, ViewConfiguration.get(c).getScaledTouchSlop(), 56 * dp);
        minFling = 60 * dp;
        android.os.HandlerThread t = new android.os.HandlerThread("render", android.os.Process.THREAD_PRIORITY_DISPLAY);
        t.start();
        renderer = new Handler(t.getLooper());
        setFocusable(true);
        setFocusableInTouchMode(true);
        setDefaultFocusHighlightEnabled(false);
        setPointerIcon(PointerIcon.getSystemIcon(c, PointerIcon.TYPE_NULL)); // the desktop draws its own
        getHolder().addCallback(this);
    }

    void setHost(Host h) { host = h; }
    boolean connected() { return rfb != null; }

    /** @param d screen pixels per desktop pixel; larger means bigger and faster, smaller means sharper. */
    void setDensity(float d) { density = d; askSize(); }
    /** Small screens get at least 540 desktop lines, whatever the setting says: dialogs need that much. */
    private float ratio() { return Math.max(1, Math.min(density, Math.min(getWidth(), getHeight()) / 540f)); }
    int desktopW() { return Math.max(640, Math.round(getWidth() / ratio())) & ~1; }
    int desktopH() { return Math.max(400, Math.round(getHeight() / ratio())) & ~1; }

    void connect(File socket) {
        if (rfb != null) return;
        new Thread(() -> {
            LocalSocket s = new LocalSocket();
            try {
                s.connect(new LocalSocketAddress(socket.getPath(), LocalSocketAddress.Namespace.FILESYSTEM));
                s.setReceiveBufferSize(1 << 20);
                RfbClient c = new RfbClient(s.getInputStream(), s.getOutputStream(), () -> {
                    try { s.shutdownInput(); s.shutdownOutput(); } catch (IOException ignored) { }
                    s.close();
                }, this);
                main.post(() -> {
                    if (rfb != null) { c.close(); return; }
                    rfb = c;
                    c.start();
                    askSize();
                    if (host != null) host.onConnected();
                });
            } catch (IOException e) {
                try { s.close(); } catch (IOException ignored) { }
            }
        }, "rfb-connect").start();
    }

    void disconnect() { RfbClient c = rfb; rfb = null; if (c != null) c.close(); }
    void sendClipboard(String t) { RfbClient c = rfb; if (c != null) c.setClipboard(t); }
    private void askSize() { RfbClient c = rfb; if (c != null && getWidth() > 0) c.resize(desktopW(), desktopH()); }

    // ---- RfbClient.Listener (reader thread) ----

    @Override public void onSize(int w, int h) { fw = w; fh = h; }
    @Override public void onFrame() { fresh = true; draw(); }
    @Override public void onClipboard(String t) { main.post(() -> { if (host != null) host.onDesktopClipboard(t); }); }
    @Override public void onClosed(Throwable cause) { main.post(() -> { rfb = null; if (host != null) host.onDisconnected(); }); }

    /** Many small updates become one frame, drawn off the network and touch threads. */
    private void draw() { if (drawPending.compareAndSet(false, true)) renderer.post(this::render); }

    private synchronized void render() {
        drawPending.set(false);
        RfbClient c = rfb;
        if (!surface || c == null) return;
        // Panning, zooming and redraws reuse the picture; only new pixels are copied.
        if (fresh) c.withFrame((px, w, h) -> {
            fresh = false;
            if (w == 0) return;
            if (bmp == null || bmp.getWidth() != w || bmp.getHeight() != h) {
                bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                bmp.setHasAlpha(false);
            }
            bmp.copyPixelsFromBuffer(ByteBuffer.wrap(px));
        });
        if (bmp == null) return;
        Canvas cv = getHolder().lockHardwareCanvas();
        if (cv == null) return;
        try {
            place(cv.getWidth(), cv.getHeight(), bmp.getWidth(), bmp.getHeight());
            cv.drawColor(0xff000000);
            cv.drawBitmap(bmp, null, dst, paint);
        } finally { getHolder().unlockCanvasAndPost(cv); }
    }

    private void place(int vw, int vh, int w, int h) {
        float s = Math.min(vw / (float) w, vh / (float) h) * zoom;
        float dw = w * s, dh = h * s;
        // Keep the picture against the edges when it is larger than the view, centred when smaller.
        // An open keyboard adds room below, so that the lowest lines can be moved above it.
        panX = dw <= vw ? (vw - dw) / 2 : Math.max(vw - dw, Math.min(0, panX));
        float low = Math.min(vh - dh, (vh - dh) / 2) - keyboardInset, high = Math.max(0, (vh - dh) / 2);
        panY = keyboardInset == 0 && dh <= vh ? (vh - dh) / 2 : Math.max(low, Math.min(high, panY));
        dst.set(Math.round(panX), Math.round(panY), Math.round(panX + dw), Math.round(panY + dh));
    }

    boolean zoomed() { return zoom > 1.01f; }
    void resetZoom() { zoom = 1; panX = panY = 0; draw(); }

    /** Height covered by the on-screen keyboard. Moves the picture so the last clicked spot stays visible. */
    void setKeyboardInset(int px) {
        if (px == keyboardInset) return;
        boolean closed = px == 0;
        keyboardInset = px;
        if (closed) {
            if (softKeyboard) { softKeyboard = false; getContext().getSystemService(InputMethodManager.class).restartInput(this); }
            if (!zoomed()) panY = 0;
        } else {
            float y = dst.top + (py + 0.5f) * dst.height() / Math.max(1, fh), limit = (getHeight() - px) * 0.8f;
            if (y > limit) panY -= y - limit;
        }
        draw();
    }

    /** Part of the desktop as it looks now, scaled down; null if it is off screen or nothing was drawn yet. */
    synchronized Bitmap crop(int x, int y, int w, int h, float scale) {
        if (bmp == null) return null;
        int x0 = Math.max(0, x), y0 = Math.max(0, y), x1 = Math.min(bmp.getWidth(), x + w), y1 = Math.min(bmp.getHeight(), y + h);
        if (x1 - x0 < 16 || y1 - y0 < 16) return null;
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(scale, scale);
        return Bitmap.createBitmap(bmp, x0, y0, x1 - x0, y1 - y0, m, true);
    }

    @Override public void surfaceCreated(SurfaceHolder h) { synchronized (this) { surface = true; } draw(); }
    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) {
        // Do not shrink the desktop just because the on-screen keyboard slid in.
        if (!softKeyboard) askSize();
        draw();
    }
    @Override public void surfaceDestroyed(SurfaceHolder h) { synchronized (this) { surface = false; } }

    // ---- pointer ----

    private int buttons, px, py;           // desktop state
    private float scroll, scrollX;

    private int dx(float x) { return dst.width() == 0 ? 0 : Math.round((x - dst.left) * fw / dst.width()); }
    private int dy(float y) { return dst.height() == 0 ? 0 : Math.round((y - dst.top) * fh / dst.height()); }

    private void send(int b, int x, int y) {
        buttons = b;
        px = Math.max(0, Math.min(x, fw - 1));
        py = Math.max(0, Math.min(y, fh - 1));
        RfbClient c = rfb;
        if (c != null) c.pointer(buttons, px, py);
    }
    private void click(int b) { send(b, px, py); send(0, px, py); }

    private static int mouseButtons(MotionEvent e) {
        int s = e.getButtonState(), b = 0;
        if ((s & MotionEvent.BUTTON_PRIMARY) != 0) b |= LEFT;
        if ((s & MotionEvent.BUTTON_TERTIARY) != 0) b |= MIDDLE;
        if ((s & MotionEvent.BUTTON_SECONDARY) != 0) b |= RIGHT;
        return b;
    }

    @Override public boolean onGenericMotionEvent(MotionEvent e) {
        if (!e.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) return super.onGenericMotionEvent(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_SCROLL:
                wheel(e.getAxisValue(MotionEvent.AXIS_VSCROLL), -e.getAxisValue(MotionEvent.AXIS_HSCROLL));
                return true;
            case MotionEvent.ACTION_HOVER_MOVE: case MotionEvent.ACTION_HOVER_ENTER:
                send(e.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE ? mouseButtons(e) : 0, dx(e.getX()), dy(e.getY()));
                return true;
            case MotionEvent.ACTION_BUTTON_PRESS: case MotionEvent.ACTION_BUTTON_RELEASE:
                if (e.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) send(mouseButtons(e), dx(e.getX()), dy(e.getY()));
                return true;
        }
        return true;
    }

    private void wheel(float v, float hz) {
        scroll += v;
        scrollX += hz;
        while (Math.abs(scroll) >= 1) { click(scroll > 0 ? UP : DOWN); scroll -= Math.signum(scroll); }
        while (Math.abs(scrollX) >= 1) { click(scrollX > 0 ? 64 : 32); scrollX -= Math.signum(scrollX); }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        requestFocus();
        int tool = e.getToolType(0);
        if (tool == MotionEvent.TOOL_TYPE_MOUSE) {
            send(e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL ? 0 : mouseButtons(e), dx(e.getX()), dy(e.getY()));
            return true;
        }
        if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) {
            boolean up = e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL;
            boolean side = (e.getButtonState() & (MotionEvent.BUTTON_STYLUS_PRIMARY | MotionEvent.BUTTON_SECONDARY)) != 0;
            send(up ? 0 : side ? RIGHT : LEFT, dx(e.getX()), dy(e.getY()));
            return true;
        }
        finger(e);
        return true;
    }

    private final float[] xs = new float[16], ys = new float[16];
    private final Runnable hold = this::holdTimer;
    private void holdTimer() { gestures.tick(android.os.SystemClock.uptimeMillis()); }

    private void finger(MotionEvent e) {
        int a = e.getActionMasked(), type, skip = -1, n = 0;
        switch (a) {
            case MotionEvent.ACTION_DOWN: case MotionEvent.ACTION_POINTER_DOWN: type = GestureEngine.DOWN; break;
            case MotionEvent.ACTION_MOVE: type = GestureEngine.MOVE; break;
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_POINTER_UP: type = GestureEngine.UP; skip = e.getActionIndex(); break;
            default: type = GestureEngine.CANCEL;
        }
        for (int i = 0; i < e.getPointerCount() && n < xs.length; i++) if (i != skip) { xs[n] = e.getX(i); ys[n++] = e.getY(i); }
        if (a == MotionEvent.ACTION_DOWN) requestUnbufferedDispatch(e);
        gestures.event(type, e.getEventTime(), n, xs, ys);
        removeCallbacks(hold);
        long d = gestures.deadline();
        if (d >= 0) postDelayed(hold, Math.max(0, d - android.os.SystemClock.uptimeMillis()));
    }

    // ---- GestureEngine.Out ----

    private boolean dragging;
    @Override public void point(float x, float y) { send(dragging ? LEFT : 0, dx(x), dy(y)); }
    private float restX, restY;
    @Override public void pointBy(float dx, float dy) {
        float k = 1.3f * fw / Math.max(1, dst.width());
        restX += dx * k; restY += dy * k;
        int ix = (int) restX, iy = (int) restY;
        restX -= ix; restY -= iy;
        if (ix != 0 || iy != 0) send(dragging ? LEFT : 0, px + ix, py + iy);
    }
    @Override public void click(boolean secondary) { click(secondary ? RIGHT : LEFT); }
    @Override public void dragStart() { dragging = true; send(LEFT, px, py); }
    @Override public void dragEnd() { dragging = false; send(0, px, py); }
    @Override public void held() { buzz(android.view.HapticFeedbackConstants.LONG_PRESS); }
    @Override public void zoomEnd() { if (zoom < 1.08f) resetZoom(); if (host != null) host.onZoomChanged(); }
    @Override public void zoom(float f, float cx, float cy, float dx, float dy) {
        float z = Math.max(1, Math.min(4, zoom * f)), k = z / zoom;
        panX = cx - (cx - panX) * k + dx;
        panY = cy - (cy - panY) * k + dy;
        zoom = z;
        draw();
    }
    @Override public void scroll(float dx, float dy, int fingers) {
        if (fingers == 2 && (zoomed() || keyboardInset > 0)) { panX += dx; panY += dy; draw(); return; }
        // One wheel step moves most programs by about 50 desktop pixels, so content keeps up with the finger.
        float step = 50f * dst.width() / Math.max(1, fw);
        if (step > 0) wheel(dy / step, -dx / step);
    }
    @Override public void action(GestureEngine.Action a) {
        buzz(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
        if (host != null) host.onGesture(a);
    }
    private void buzz(int kind) { if (haptics) performHapticFeedback(kind); }

    private float flingX, flingY;
    private int flingFingers;
    private long flingAt;
    private final Runnable flingStep = new Runnable() {
        @Override public void run() {
            long now = android.os.SystemClock.uptimeMillis();
            float dt = Math.min(48, now - flingAt) / 1000f;
            flingAt = now;
            scroll(flingX * dt, flingY * dt, flingFingers);
            float k = (float) Math.exp(-3.2f * dt);
            flingX *= k; flingY *= k;
            if (Math.hypot(flingX, flingY) > minFling) postOnAnimation(this);
        }
    };
    @Override public void fling(float vx, float vy, int fingers) {
        flingX = vx; flingY = vy; flingFingers = fingers;
        flingAt = android.os.SystemClock.uptimeMillis();
        postOnAnimation(flingStep);
    }
    @Override public void stopFling() { removeCallbacks(flingStep); scroll = scrollX = 0; }

    // ---- keyboard ----

    private final SparseIntArray held = new SparseIntArray(); // key code -> keysym sent on press

    /** Called for every key before Android's own handling. */
    boolean handleKey(KeyEvent e) {
        int code = e.getKeyCode();
        if (e.isSystem() && code != KeyEvent.KEYCODE_BACK && code != KeyEvent.KEYCODE_MENU) return false;
        if (code == KeyEvent.KEYCODE_BACK) return e.isFromSource(InputDevice.SOURCE_MOUSE); // stray right clicks
        if (code >= KeyEvent.KEYCODE_BRIGHTNESS_DOWN && code <= KeyEvent.KEYCODE_BRIGHTNESS_UP) return false;
        RfbClient c = rfb;
        if (c == null) return false;
        if (e.getAction() == KeyEvent.ACTION_MULTIPLE) { if (e.getCharacters() != null) type(e.getCharacters()); return true; }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            int k = held.get(code, 0);
            held.delete(code);
            if (k != 0) c.key(k, false);
            return true;
        }
        if (e.isMetaPressed() && !KeyEvent.isModifierKey(code)) {
            String cmd = KeyMap.command(code, e.isShiftPressed());
            if (cmd != null) {
                releaseMeta(c);
                if (e.getRepeatCount() == 0 && host != null) host.onCommand(cmd);
                return true;
            }
        }
        int k = KeyMap.special(code);
        if (k == 0) {
            int u = e.getUnicodeChar(e.getMetaState() & (KeyEvent.META_SHIFT_MASK | KeyEvent.META_CAPS_LOCK_ON | KeyEvent.META_NUM_LOCK_ON));
            if (u == 0) return code != KeyEvent.KEYCODE_UNKNOWN && !KeyEvent.isGamepadButton(code) && e.isPrintingKey();
            k = KeyMap.fromChar(u & 0x7fffffff);
        }
        if (stickyMods != 0 && !KeyEvent.isModifierKey(code)) { tap(k); return true; }
        held.put(code, k);
        c.key(k, true);
        return true;
    }

    /** The desktop must not see the command key as held, or it would open its own menu. */
    private void releaseMeta(RfbClient c) {
        for (int code : new int[]{KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT}) {
            int k = held.get(code, 0);
            if (k != 0) { c.key(k, false); held.delete(code); }
        }
    }

    /** One press and release, with any modifiers armed from the toolbar. */
    void tap(int keysym) {
        RfbClient c = rfb;
        if (c == null) return;
        int m = stickyMods;
        stickyMods = 0;
        if ((m & 1) != 0) c.key(KeyMap.CTRL, true);
        if ((m & 2) != 0) c.key(KeyMap.ALT, true);
        c.key(keysym, true);
        c.key(keysym, false);
        if ((m & 2) != 0) c.key(KeyMap.ALT, false);
        if ((m & 1) != 0) c.key(KeyMap.CTRL, false);
        if (m != 0 && host != null) host.onModsUsed();
    }

    private void type(CharSequence s) { s.codePoints().forEach(cp -> tap(KeyMap.fromChar(cp))); }

    void releaseAll() {
        RfbClient c = rfb;
        if (c != null) for (int i = 0; i < held.size(); i++) c.key(held.valueAt(i), false);
        held.clear();
        removeCallbacks(hold);
        stopFling();
        gestures.event(GestureEngine.CANCEL, android.os.SystemClock.uptimeMillis(), 0, xs, ys);
        if (buttons != 0) send(0, px, py);
    }

    void toggleSoftKeyboard() {
        InputMethodManager im = getContext().getSystemService(InputMethodManager.class);
        softKeyboard = !softKeyboard;
        requestFocus();
        im.restartInput(this);
        if (softKeyboard) im.showSoftInput(this, InputMethodManager.SHOW_FORCED);
        else im.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    // Without the on-screen keyboard this is not a text field, so hardware keys arrive raw
    // instead of being composed by Android's Korean keyboard.
    @Override public boolean onCheckIsTextEditor() { return softKeyboard; }

    @Override public InputConnection onCreateInputConnection(EditorInfo o) {
        if (!softKeyboard) return null;
        o.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        o.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_NONE;
        return new BaseInputConnection(this, true) {
            private String composing = "";
            private void replace(String now) {
                ComposeDiff d = new ComposeDiff(composing, now);
                for (int i = 0; i < d.backspaces; i++) tap(KeyMap.BACKSPACE);
                type(d.insert);
            }
            @Override public boolean setComposingText(CharSequence t, int p) { replace(t.toString()); composing = t.toString(); return true; }
            @Override public boolean commitText(CharSequence t, int p) { replace(t.toString()); composing = ""; return true; }
            @Override public boolean finishComposingText() { composing = ""; return true; }
            @Override public boolean deleteSurroundingText(int before, int after) {
                for (int i = 0; i < before; i++) tap(KeyMap.BACKSPACE);
                for (int i = 0; i < after; i++) tap(0xffff);
                return true;
            }
            @Override public boolean performEditorAction(int a) { tap(KeyMap.RETURN); return true; }
            @Override public boolean sendKeyEvent(KeyEvent e) { return handleKey(e); }
        };
    }
}
