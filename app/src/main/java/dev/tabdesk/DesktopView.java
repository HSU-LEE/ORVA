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
public class DesktopView extends SurfaceView implements SurfaceHolder.Callback, GestureEngine.Out {
    interface Host { void onConnected(); void onPainted(); void onDisconnected(); void onDesktopClipboard(String text); void onGesture(GestureEngine.Action a); void onModsUsed(); void onZoomChanged(); void onCommand(Keys.Cmd c); void onExpand(String text, int typed); void onCorner(int i); }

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
    /** Armed from the toolbar or the key row, applied to the next key. */
    static final int S_CTRL = 1, S_ALT = 2, S_SHIFT = 4, S_META = 8;
    int stickyMods;
    final Keys keys = new Keys();
    final Snippets snippets = new Snippets();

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
    /** Connected, and something is to be seen: right after the start the desktop is black for a moment. */
    boolean showing() { return rfb != null && painted; }
    private volatile boolean painted;
    private void painted() { if (painted || rfb == null) return; painted = true; main.removeCallbacks(giveUp); if (host != null) host.onPainted(); }
    private final Runnable giveUp = this::painted; // a black wallpaper is a choice, too
    private static boolean black(Bitmap b) {
        for (int i = 1; i < 8; i++) for (int k = 1; k < 5; k++) if ((b.getPixel(b.getWidth() * i / 8, b.getHeight() * k / 5) & 0xffffff) != 0) return false;
        return true;
    }

    /** @param d screen pixels per desktop pixel; larger means bigger and faster, smaller means sharper. */
    void setDensity(float d) { density = d; askSize(); }
    /** Small screens get at least 540 desktop lines, whatever the setting says: dialogs need that much. */
    private float ratio() { return Math.max(1, Math.min(density, Math.min(getWidth(), getHeight()) / 540f)); }
    int desktopW() { return Math.max(640, Math.round(getWidth() / ratio())) & ~1; }
    int desktopH() { return Math.max(400, Math.round(getHeight() / ratio())) & ~1; }

    void connect(File socket) {
        if (rfb != null || connecting) return;
        connecting = true;
        new Thread(() -> {
            LocalSocket s = new LocalSocket();
            try {
                s.connect(new LocalSocketAddress(socket.getPath(), LocalSocketAddress.Namespace.FILESYSTEM));
                s.setReceiveBufferSize(1 << 20);
                Link link = new Link();
                RfbClient c = new RfbClient(s.getInputStream(), s.getOutputStream(), () -> {
                    try { s.shutdownInput(); s.shutdownOutput(); } catch (IOException ignored) { }
                    s.close();
                }, link);
                link.client = c;
                main.post(() -> {
                    boolean wanted = connecting;
                    connecting = false;
                    if (!wanted || rfb != null || host == null) { c.close(); return; }
                    rfb = c;
                    painted = false;
                    main.postDelayed(giveUp, 15_000);
                    if (Clip.ours && Clip.desktop != null) c.setClipboard(Clip.desktop); else c.assumeClipboard(Clip.desktop);
                    c.start();
                    askSize();
                    if (host != null) host.onConnected();
                });
            } catch (IOException e) {
                try { s.close(); } catch (IOException ignored) { }
                main.post(() -> { boolean wanted = connecting; connecting = false; if (wanted && host != null) host.onDisconnected(); });
            }
        }, "rfb-connect").start();
    }

    private boolean connecting;
    void disconnect() { connecting = false; main.removeCallbacks(giveUp); RfbClient c = rfb; rfb = null; if (c != null) c.close(); }
    /** Puts text on the desktop's clipboard. */
    void sendClipboard(String t) {
        RfbClient c = rfb;
        if (c == null || t.isEmpty()) return;
        Clip.desktop = t;
        Clip.ours = true;
        Clip.picture = null;
        c.setClipboard(t);
    }
    private void askSize() { RfbClient c = rfb; if (c != null && getWidth() > 0) c.resize(desktopW(), desktopH()); }

    /** One per connection, called on its reader thread; a late goodbye from an old one changes nothing. */
    private final class Link implements RfbClient.Listener {
        RfbClient client;
        private boolean current() { return client == rfb; }
        @Override public void onSize(int w, int h) { fw = w; fh = h; }
        @Override public void onFrame() { if (current()) { fresh = true; draw(); } }
        @Override public void onClipboard(String t) { main.post(() -> { 
            if (!current()) return;
            Clip.desktop = t;
            Clip.ours = false;
            if (t == null) return;
            Clip.picture = null;
            if (host != null) host.onDesktopClipboard(t);
        }); }
        @Override public void onClosed(Throwable cause) { main.post(() -> { if (!current()) return; rfb = null; if (host != null) host.onDisconnected(); }); }
    }

    /** The activity is gone for good. */
    void destroy() { main.removeCallbacksAndMessages(null); disconnect(); host = null; renderer.getLooper().quitSafely(); }

    /** Evening colours: less blue the higher this is, 0 to 1. */
    void setWarm(float w) {
        if (w == warm) return;
        warm = w;
        android.graphics.ColorMatrix m = new android.graphics.ColorMatrix();
        m.setScale(1, 1 - 0.16f * w, 1 - 0.48f * w, 1);
        android.graphics.ColorMatrixColorFilter f = w == 0 ? null : new android.graphics.ColorMatrixColorFilter(m);
        renderer.post(() -> { synchronized (this) { paint.setColorFilter(f); } });
        draw();
    }
    private float warm;
    /** A rectangle of this view in desktop pixels. */
    Rect toDesktop(android.graphics.RectF v) { return new Rect(Math.max(0, dx(v.left)), Math.max(0, dy(v.top)), Math.min(fw, dx(v.right)), Math.min(fh, dy(v.bottom))); }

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
        if (!painted && !black(bmp)) main.post(this::painted);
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

    /**
     * What the on-screen keyboard really does, from the window insets. A floating one covers nothing but is shown.
     * Moves the picture so that the last clicked spot stays visible above it.
     */
    void setKeyboard(boolean shown, int covered) {
        if (keyboardShown && !shown && softKeyboard) keyboardOff();
        keyboardShown = shown;
        int px = shown ? covered : 0;
        if (px == keyboardInset) return;
        keyboardInset = px;
        if (px == 0) {
            if (!zoomed()) panY = 0;
            askSize(); // the screen may have turned meanwhile
        } else {
            float y = dst.top + (py + 0.5f) * dst.height() / Math.max(1, fh), limit = (getHeight() - px) * 0.8f;
            if (y > limit) panY -= y - limit;
        }
        draw();
    }
    private boolean keyboardShown;
    private void keyboardOff() {
        softKeyboard = false;
        getContext().getSystemService(InputMethodManager.class).restartInput(this);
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
        if (keyboardInset == 0) askSize();
        draw();
    }
    @Override public void surfaceDestroyed(SurfaceHolder h) { synchronized (this) { surface = false; } }

    // ---- pointer ----

    private int buttons, px, py;           // desktop state
    private float scroll, scrollX;

    private int dx(float x) { return dst.width() == 0 ? 0 : Math.round((x - dst.left) * fw / dst.width()); }
    private int dy(float y) { return dst.height() == 0 ? 0 : Math.round((y - dst.top) * fh / dst.height()); }

    private void send(int b, int x, int y) {
        if (b != 0 && b != buttons) snippets.forget();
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
                wheel(e.getAxisValue(MotionEvent.AXIS_VSCROLL), e.getAxisValue(MotionEvent.AXIS_HSCROLL));
                return true;
            case MotionEvent.ACTION_HOVER_MOVE: case MotionEvent.ACTION_HOVER_ENTER:
                send(e.isFromSource(InputDevice.SOURCE_MOUSE) ? mouseButtons(e) : 0, dx(e.getX()), dy(e.getY()));
                corner();
                return true;
            case MotionEvent.ACTION_BUTTON_PRESS: case MotionEvent.ACTION_BUTTON_RELEASE:
                if (e.isFromSource(InputDevice.SOURCE_MOUSE)) send(mouseButtons(e), dx(e.getX()), dy(e.getY()));
                return true;
        }
        return true;
    }

    /** Pushing the pointer into a corner: once, until it has left again. Only a mouse, touchpad or hovering pen gets here. */
    private void corner() {
        if (buttons != 0) return;
        int h = px <= 1 ? 0 : px >= fw - 2 ? 1 : -1, v = py <= 1 ? 0 : py >= fh - 2 ? 1 : -1;
        if (h >= 0 && v >= 0) { if (!inCorner && host != null) host.onCorner(v * 2 + h); inCorner = true; }
        else if (Math.min(px, fw - px) > 40 || Math.min(py, fh - py) > 40) inCorner = false;
    }
    private boolean inCorner;

    private void wheel(float v, float hz) {
        scroll += v;
        scrollX += hz;
        while (Math.abs(scroll) >= 1) { click(scroll > 0 ? UP : DOWN); scroll -= Math.signum(scroll); }
        while (Math.abs(scrollX) >= 1) { click(scrollX > 0 ? 64 : 32); scrollX -= Math.signum(scrollX); }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        requestFocus();
        int tool = e.getToolType(0);
        boolean pad = e.isFromSource(InputDevice.SOURCE_MOUSE) && tool == MotionEvent.TOOL_TYPE_FINGER;
        if (pad && e.getButtonState() == 0 && buttons == 0) { padSwipe(e); return true; }
        if (tool == MotionEvent.TOOL_TYPE_MOUSE || pad) {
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

    /** Two fingers on a touchpad: Android reports them as one finger dragging at the pointer. */
    private float padX, padY;
    private void padSwipe(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE) scroll(e.getX() - padX, e.getY() - padY, 1);
        padX = e.getX();
        padY = e.getY();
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

    /** Keys typed while a short form is being replaced; they follow once the text is in place. */
    private java.util.ArrayDeque<int[]> waiting;
    void pause() { if (waiting == null) waiting = new java.util.ArrayDeque<>(); }
    void resume() {
        java.util.ArrayDeque<int[]> w = waiting;
        waiting = null;
        RfbClient c = rfb;
        if (w != null && c != null) for (int[] k : w) c.key(k[0], k[1] == 1);
    }
    /** Past the waiting ones. */
    void tapNow(int keysym) { RfbClient c = rfb; if (c != null) { c.key(keysym, true); c.key(keysym, false); } }
    private void key(RfbClient c, int keysym, boolean down) { if (waiting != null) waiting.add(new int[]{keysym, down ? 1 : 0}); else c.key(keysym, down); }

    boolean hangulKey = true;
    private int accent;
    private final SparseIntArray held = new SparseIntArray(); // key code -> keysym sent on press

    /** Keys that go to a page over the desktop: nothing is sent, but what was held must be seen to be let go. */
    void watch(KeyEvent e) {
        if (e.getRepeatCount() == 0) keys.track(e.getKeyCode(), e.getAction() == KeyEvent.ACTION_DOWN);
        if (e.getAction() != KeyEvent.ACTION_UP) return;
        int k = held.get(e.getKeyCode(), 0);
        held.delete(e.getKeyCode());
        if (e.getKeyCode() == repeating) stopRepeat();
        RfbClient c = rfb;
        if (k != 0 && c != null) key(c, k, false);
    }
    /** The key of the last command, while it is still down. */
    private int opener;
    /** True for the rest of that key press: held a little long, it must not type into the page it has just opened. */
    boolean leftover(KeyEvent e) {
        if (opener == 0 || e.getKeyCode() != opener) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) { opener = 0; return false; } // pressed anew
        if (e.getAction() == KeyEvent.ACTION_UP) opener = 0;
        return true;
    }
    private int passed; // the key last sent on with Ctrl in place of the command key

    /** Called for every key before Android's own handling. */
    boolean handleKey(KeyEvent e) {
        int raw = e.getKeyCode();
        if (e.isSystem() && raw != KeyEvent.KEYCODE_BACK && raw != KeyEvent.KEYCODE_MENU) return false;
        if (raw == KeyEvent.KEYCODE_BACK) return e.isFromSource(InputDevice.SOURCE_MOUSE); // stray right clicks
        if (raw >= KeyEvent.KEYCODE_BRIGHTNESS_DOWN && raw <= KeyEvent.KEYCODE_BRIGHTNESS_UP) return false;
        RfbClient c = rfb;
        if (c == null) return false;
        if (e.getAction() == KeyEvent.ACTION_MULTIPLE) { if (e.getCharacters() != null) type(e.getCharacters()); return true; }
        boolean again = e.getRepeatCount() > 0;
        if (!again) keys.track(raw, e.getAction() == KeyEvent.ACTION_DOWN);
        if (e.getAction() == KeyEvent.ACTION_UP) {
            int k = held.get(raw, 0);
            held.delete(raw);
            if (raw == repeating) stopRepeat();
            if (raw == passed) passed = 0;
            if (k != 0) key(c, k, false);
            return true;
        }
        if (again && raw != passed) return true; // repeated below, at the speed the person chose
        int code = keys.map(raw), ms = e.getMetaState();
        if (code == 0 || Keys.role(code) == Keys.META) return true; // the desktop never sees the command key
        boolean leftAlt = (ms & KeyEvent.META_ALT_LEFT_ON) != 0 || (ms & (KeyEvent.META_ALT_ON | KeyEvent.META_ALT_RIGHT_ON)) == KeyEvent.META_ALT_ON;
        int mods = keys.mods(e.isMetaPressed(), e.isCtrlPressed(), leftAlt, e.isShiftPressed());
        if (again && (mods & Keys.META) == 0) return true; // the command key was let go first
        boolean modifier = Keys.role(code) != 0;
        if (!modifier) {
            Keys.Cmd cmd = keys.find(mods, code);
            if (cmd != null) {
                snippets.forget();
                releaseKeys(c);
                if (!again) { opener = raw; if (host != null) host.onCommand(cmd); }
                return true;
            }
        }
        // Right Alt is the Hangul key on Korean keyboards and AltGr, the third level, on most others.
        if (code == KeyEvent.KEYCODE_ALT_RIGHT && !hangulKey) return true;
        int k = KeyMap.special(code);
        if (k == 0) {
            int keep = KeyEvent.META_SHIFT_MASK | KeyEvent.META_NUM_LOCK_ON | (keys.capsKept() ? KeyEvent.META_CAPS_LOCK_ON : 0);
            if (!hangulKey && (ms & KeyEvent.META_ALT_RIGHT_ON) != 0) keep |= KeyEvent.META_ALT_ON | KeyEvent.META_ALT_RIGHT_ON;
            int u = e.getUnicodeChar(ms & keep);
            if (u == 0) return code != KeyEvent.KEYCODE_UNKNOWN && !KeyEvent.isGamepadButton(code) && e.isPrintingKey();
            if ((u & android.view.KeyCharacterMap.COMBINING_ACCENT) != 0) { // ´ waits for the letter it belongs to
                if (!again) accent = u & android.view.KeyCharacterMap.COMBINING_ACCENT_MASK;
                return true;
            }
            if (accent != 0) {
                int both = KeyEvent.getDeadChar(accent, u);
                if (both == 0) tap(KeyMap.fromChar(accent)); else u = both;
                accent = 0;
            }
            k = KeyMap.fromChar(u);
        }
        if ((mods & Keys.META) != 0 && !modifier) {
            passed = raw;
            // No command of ours: the program gets it with Ctrl, where the same letters mean the same things.
            key(c, KeyMap.CTRL, true);
            key(c, k, true);
            key(c, k, false);
            key(c, KeyMap.CTRL, false);
            return true;
        }
        if (!modifier && !again && remember(k, mods)) return true;
        if (stickyMods != 0 && !modifier) { tap(k); return true; }
        held.put(raw, k);
        key(c, k, true);
        if (!modifier && code != KeyEvent.KEYCODE_LANGUAGE_SWITCH && k != KeyMap.HANGUL) { stopRepeat(); repeating = raw; main.postDelayed(repeat, repeatDelay); }
        return true;
    }
    /** The last key pressed repeats while it is held. The desktop's server leaves that to us. */
    int repeatDelay = 400, repeatEvery = 33;
    private int repeating;
    private final Runnable repeat = new Runnable() {
        @Override public void run() {
            RfbClient c = rfb;
            int k = held.get(repeating, 0);
            if (c == null || k == 0) return;
            if (k == KeyMap.BACKSPACE) snippets.backspace(); else snippets.forget();
            key(c, k, true);
            main.postDelayed(this, repeatEvery);
        }
    };
    private void stopRepeat() { repeating = 0; main.removeCallbacks(repeat); }
    /** Follows what is being typed, for the short forms. True if this space completes one. */
    private boolean remember(int k, int mods) {
        if (k == KeyMap.BACKSPACE && (mods & (Keys.CTRL | Keys.ALT)) == 0) { snippets.backspace(); return false; }
        int cp = k >= 0x01000000 ? k & 0xffffff : k;
        if (k >= 0xff00 && k <= 0xffff || (mods & (Keys.CTRL | Keys.ALT)) != 0) { snippets.forget(); return false; }
        if (waiting != null) { snippets.forget(); return false; }
        String text = snippets.typed(cp);
        if (text == null || host == null) return false;
        host.onExpand(text, snippets.take());
        return true;
    }

    /** Lets go of everything the desktop thinks is held, so that a command starts from a clean state. */
    private void releaseKeys(RfbClient c) {
        stopRepeat();
        for (int i = 0; i < held.size(); i++) key(c, held.valueAt(i), false);
        held.clear();
    }

    /** One press and release, with any modifiers armed from the toolbar. */
    void tap(int keysym) {
        RfbClient c = rfb;
        if (c == null) return;
        int m = stickyMods;
        stickyMods = 0;
        if (m != 0 && host != null) host.onModsUsed();
        if ((m & S_META) != 0) {
            int mods = Keys.META | ((m & S_CTRL) != 0 ? Keys.CTRL : 0) | ((m & S_ALT) != 0 ? Keys.ALT : 0) | ((m & S_SHIFT) != 0 ? Keys.SHIFT : 0);
            Keys.Cmd cmd = keys.find(mods, Keys.codeOf(keysym));
            if (cmd != null && host != null) { host.onCommand(cmd); return; }
            m |= S_CTRL;
        }
        int[] with = {KeyMap.CTRL, KeyMap.ALT, KeyMap.SHIFT};
        for (int i = 0; i < 3; i++) if ((m & 1 << i) != 0) key(c, with[i], true);
        key(c, keysym, true);
        key(c, keysym, false);
        for (int i = 2; i >= 0; i--) if ((m & 1 << i) != 0) key(c, with[i], false);
    }

    private void type(CharSequence s) { s.codePoints().forEach(cp -> tap(KeyMap.fromChar(cp))); }

    void releaseAll() {
        resume();
        RfbClient c = rfb;
        if (c != null) releaseKeys(c);
        held.clear();
        passed = 0;
        keys.release();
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
        if (softKeyboard) {
            im.showSoftInput(this, InputMethodManager.SHOW_FORCED);
            // With a keyboard attached Android may decide not to show one. Then this must not count as open.
            postDelayed(() -> { if (softKeyboard && !keyboardShown) keyboardOff(); }, 1500);
        } else im.hideSoftInputFromWindow(getWindowToken(), 0);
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
