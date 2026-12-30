package dev.tabdesk.gesture;

/**
 * Turns raw finger positions into desktop input. Finger count picks what is being handled:
 * 1 = content, 2 = view, 3 = moving between windows, 4+ = the current window.
 * Pure Java and clock-free (times come with the events), so every rule is unit tested.
 */
public final class GestureEngine {
    public enum Mode { SCROLL, DRAG, TRACKPAD }
    public enum Action { SWITCHER, SHOW_DESKTOP, NEXT_WINDOW, PREV_WINDOW, COPY, PASTE, UNDO, SNAP_LEFT, SNAP_RIGHT, MAXIMIZE, MINIMIZE, LAUNCHER,
        // Not made by a gesture of their own, but any gesture or screen corner can be given one of these.
        SEARCH, CONTROL, SPACE_NEXT, SPACE_PREV, SHOT, SHOT_AREA, CLIPS, EMOJI, HIDE }
    public static final int DOWN = 0, MOVE = 1, UP = 2, CANCEL = 3;

    public interface Out {
        void point(float x, float y);
        void pointBy(float dx, float dy);
        /** Click at the current pointer position. */
        void click(boolean secondary);
        void dragStart();
        void dragEnd();
        /** Content follows the finger by this many pixels. */
        void scroll(float dx, float dy, int fingers);
        void fling(float vx, float vy, int fingers);
        void stopFling();
        void zoom(float factor, float cx, float cy, float dx, float dy);
        void zoomEnd();
        void action(Action a);
        /** A state change worth feeling: the held finger is now ready to drag. */
        void held();
    }

    private static final long HOLD = 380, DOUBLE = 320, TAP = 280;
    private enum State { IDLE, WAIT, HELD, SCROLL, DRAG, POINT, ZOOM, DONE }

    private final Out out;
    private final float slop, swipe;
    public Mode mode = Mode.SCROLL;
    /** False turns off three and four finger gestures. */
    public boolean multi = true;

    private State state = State.IDLE;
    private int fingers, most;
    private long startAt, fingersAt, tapAt = -10000, triTapAt = -10000;
    private float startX, startY, startSpread, x, y, spread, tapX, tapY;
    private final float[] hx = new float[12], hy = new float[12];
    private final long[] ht = new long[12];
    private int hn;

    /** @param slop distance that counts as movement; @param swipe distance that triggers a window swipe. */
    public GestureEngine(Out out, float slop, float swipe) { this.out = out; this.slop = slop; this.swipe = swipe; }

    /** When {@link #tick} wants to be called, or -1. */
    public long deadline() { return state == State.WAIT && fingers == 1 && most == 1 ? startAt + HOLD : -1; }

    public void tick(long t) {
        long d = deadline();
        if (d < 0 || t < d) return;
        state = State.HELD;
        out.held();
    }

    /** @param n fingers that remain down after this event, with their positions. */
    public void event(int type, long t, int n, float[] xs, float[] ys) {
        tick(t);
        switch (type) {
            case DOWN: down(t, n, xs, ys); break;
            case MOVE: if (n == fingers && n > 0) { measure(n, xs, ys); move(t); } break;
            case UP: up(t, n, xs, ys); break;
            default: finish();
        }
    }

    private void down(long t, int n, float[] xs, float[] ys) {
        if (n == 1) {
            out.stopFling();
            finish();
            most = 0;
            startAt = t;
        }
        // A finger added to something already decided does not restart it, except a scroll that only just
        // began: fingers never land at exactly the same moment.
        if (state == State.SCROLL && t - startAt > 180 || state == State.DRAG || state == State.ZOOM && n > 2 && t - startAt > 250 || state == State.DONE) {
            if (state == State.DRAG) out.dragEnd();
            state = State.DONE;
            fingers = n;
            return;
        }
        fingers = n;
        most = Math.max(most, n);
        state = State.WAIT;
        measure(n, xs, ys);
        startX = x; startY = y; startSpread = Math.max(spread, 1);
        fingersAt = t;
        hn = 0;
        if (n == 1) {
            boolean second = t - tapAt < DOUBLE && Math.hypot(x - tapX, y - tapY) < slop * 4;
            if (mode == Mode.TRACKPAD) {
                if (second) { state = State.DRAG; out.dragStart(); }
            } else if (!second) out.point(x, y); // a second tap lands exactly on the first, so it is a double click
        }
    }

    private void move(long t) {
        remember(t);
        float dx = x - startX, dy = y - startY, dist = (float) Math.hypot(dx, dy);
        switch (state) {
            case WAIT:
                if (fingers < most) return; // fingers never lift together; what is left of a tap is not a movement
                if (fingers >= 3) { window(dx, dy); return; }
                if (fingers == 2) {
                    float grown = Math.abs(spread - startSpread) * 2;
                    if (grown > slop * 2.2f && grown > dist * 1.2f) { state = State.ZOOM; rebase(); }
                    else if (dist > slop) { state = State.SCROLL; rebase(); }
                    return;
                }
                if (dist <= slop) return;
                if (mode == Mode.SCROLL) { state = State.SCROLL; rebase(); }
                else if (mode == Mode.TRACKPAD) { state = State.POINT; rebase(); }
                else { state = State.DRAG; out.dragStart(); out.point(x, y); }
                break;
            case HELD:
                if (dist <= slop) return;
                state = State.DRAG;
                out.dragStart();
                if (mode == Mode.TRACKPAD) rebase(); else out.point(x, y);
                break;
            case SCROLL:
                out.scroll(dx, dy, most);
                rebase();
                break;
            case POINT:
                out.pointBy(dx, dy);
                rebase();
                break;
            case DRAG:
                if (mode == Mode.TRACKPAD) { out.pointBy(dx, dy); rebase(); } else out.point(x, y);
                break;
            case ZOOM:
                out.zoom(spread / startSpread, x, y, dx, dy);
                rebase();
                break;
            default:
        }
    }

    /** Three and four finger gestures fire once, the moment they are clear. */
    private void window(float dx, float dy) {
        if (!multi) return;
        float r = spread / startSpread, ax = Math.abs(dx), ay = Math.abs(dy);
        Action a = null;
        if (r < 0.70f) a = fingers == 3 ? Action.COPY : Action.LAUNCHER;
        else if (r > 1.40f) a = fingers == 3 ? Action.PASTE : Action.SHOW_DESKTOP;
        else if (Math.max(ax, ay) > swipe && Math.max(ax, ay) > 1.3f * Math.min(ax, ay)) {
            if (ax > ay) a = fingers == 3 ? (dx < 0 ? Action.NEXT_WINDOW : Action.PREV_WINDOW) : (dx < 0 ? Action.SNAP_LEFT : Action.SNAP_RIGHT);
            else if (dy < 0) a = fingers == 3 ? Action.SWITCHER : Action.MAXIMIZE;
            else a = fingers == 3 ? Action.SHOW_DESKTOP : Action.MINIMIZE;
        }
        if (a != null) { state = State.DONE; out.action(a); }
    }

    private void up(long t, int n, float[] xs, float[] ys) {
        State was = state;
        if (n > 0) {
            // Lifting one finger of several ends the movement; the rest are ignored until all are up.
            if (was == State.SCROLL) flingIfFast(t);
            if (was == State.ZOOM) out.zoomEnd();
            if (was == State.DRAG) out.dragEnd();
            if (was != State.WAIT) state = State.DONE;
            fingers = n;
            return;
        }
        switch (was) {
            case SCROLL: flingIfFast(t); break;
            case ZOOM: out.zoomEnd(); break;
            case HELD: out.click(true); break;
            case DRAG:
                out.dragEnd();
                break;
            case WAIT:
                if (most == 1) { out.click(false); tapAt = t; tapX = startX; tapY = startY; }
                else if (most == 2 && t - fingersAt < TAP) { if (mode != Mode.TRACKPAD) out.point(startX, startY); out.click(true); }
                else if (most == 3 && multi && t - fingersAt < TAP) {
                    if (t - triTapAt < DOUBLE * 2) { triTapAt = -10000; out.action(Action.UNDO); } else triTapAt = t;
                }
                break;
            default:
        }
        state = State.IDLE;
        fingers = 0;
    }

    private void finish() {
        if (state == State.DRAG) out.dragEnd();
        if (state == State.ZOOM) out.zoomEnd();
        state = State.IDLE;
        fingers = 0;
    }

    private void measure(int n, float[] xs, float[] ys) {
        x = y = spread = 0;
        for (int i = 0; i < n; i++) { x += xs[i]; y += ys[i]; }
        x /= n; y /= n;
        for (int i = 0; i < n; i++) spread += (float) Math.hypot(xs[i] - x, ys[i] - y);
        spread /= n;
    }

    private void rebase() { startX = x; startY = y; startSpread = Math.max(spread, 1); }

    private void remember(long t) {
        int i = hn++ % ht.length;
        ht[i] = t; hx[i] = x; hy[i] = y;
    }

    private void flingIfFast(long t) {
        int first = -1, last = -1;
        for (int k = Math.max(0, hn - ht.length); k < hn; k++) {
            int i = k % ht.length;
            if (t - ht[i] > 90) continue;
            if (first < 0) first = i;
            last = i;
        }
        if (first < 0 || ht[last] - ht[first] < 8) return;
        float s = 1000f / (ht[last] - ht[first]), vx = (hx[last] - hx[first]) * s, vy = (hy[last] - hy[first]) * s;
        if (Math.hypot(vx, vy) > slop * 25) out.fling(vx, vy, most);
    }
}
