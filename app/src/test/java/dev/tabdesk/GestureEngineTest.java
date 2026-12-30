package dev.tabdesk;

import static org.junit.Assert.*;

import dev.tabdesk.gesture.GestureEngine;
import dev.tabdesk.gesture.GestureEngine.*;
import java.util.*;
import org.junit.*;

public class GestureEngineTest {
    private final List<String> log = new ArrayList<>();
    private float sx, sy, zoom = 1, px, py, vy;
    private long t = 1000;
    private final GestureEngine g = new GestureEngine(new Out() {
        public void point(float x, float y) { px = x; py = y; add("point"); }
        public void pointBy(float dx, float dy) { px += dx; py += dy; add("by"); }
        public void click(boolean s) { log.add(s ? "right" : "left"); }
        public void dragStart() { log.add("drag"); }
        public void dragEnd() { log.add("drop"); }
        public void scroll(float dx, float dy, int n) { sx += dx; sy += dy; add("scroll"); }
        public void fling(float vx, float v, int n) { vy = v; log.add("fling"); }
        public void stopFling() { }
        public void zoom(float f, float x, float y, float dx, float dy) { zoom *= f; add("zoom"); }
        public void zoomEnd() { log.add("zoomEnd"); }
        public void action(Action a) { log.add(a.name()); }
        public void held() { log.add("held"); }
    }, 10, 80);
    private void add(String s) { if (log.isEmpty() || !log.get(log.size() - 1).equals(s)) log.add(s); }

    /** Fingers land 12 ms apart on a circle, move (dx,dy) while the circle scales, then lift 8 ms apart. */
    private void hand(int n, float dx, float dy, float scale, long ms) {
        float[] xs = new float[n], ys = new float[n];
        for (int k = 1; k <= n; k++) {
            place(n, 0, 0, 1, xs, ys);
            g.event(GestureEngine.DOWN, t, k, xs, ys);
            t += 12;
        }
        for (int i = 1; i <= 16; i++) {
            float f = i / 16f;
            place(n, dx * f, dy * f, 1 + (scale - 1) * f, xs, ys);
            t += Math.max(1, ms / 16);
            g.event(GestureEngine.MOVE, t, n, xs, ys);
        }
        for (int k = n - 1; k >= 0; k--) { t += 8; g.event(GestureEngine.UP, t, k, xs, ys); }
    }
    private static void place(int n, float dx, float dy, float s, float[] xs, float[] ys) {
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            float r = n == 1 ? 0 : 150 * s;
            xs[i] = 600 + dx + (float) Math.cos(a) * r;
            ys[i] = 500 + dy + (float) Math.sin(a) * r;
        }
    }
    private void expect(String... e) { assertEquals(Arrays.asList(e), log); log.clear(); t += 2000; }

    @Test public void oneFingerTap() { hand(1, 0, 0, 1, 60); expect("point", "left"); }
    @Test public void shakyTapIsStillATap() { hand(1, 6, -5, 1, 90); expect("point", "left"); }
    @Test public void doubleTapStaysOnTheSameSpot() {
        hand(1, 0, 0, 1, 40); float x = px; t += 90;
        g.event(GestureEngine.DOWN, t, 1, new float[]{622}, new float[]{510}); t += 40;
        g.event(GestureEngine.UP, t, 0, new float[1], new float[1]);
        assertEquals(x, px, 0); expect("point", "left", "left");
    }
    @Test public void oneFingerScrollsWithMomentum() { hand(1, 0, -300, 1, 160); assertTrue(sy < -280 && sy >= -300); assertTrue(vy < -500); expect("point", "scroll", "fling"); }
    @Test public void slowScrollHasNoMomentum() { hand(1, 0, -60, 1, 340); expect("point", "scroll"); }
    @Test public void holdAndLiftIsRightClick() { hand(1, 0, 0, 1, 700); expect("point", "held", "right"); }
    @Test public void holdThenMoveDrags() {
        float[] x = {100}, y = {100};
        g.event(GestureEngine.DOWN, t, 1, x, y); assertEquals(t + 380, g.deadline());
        t += 400; g.tick(t); x[0] = 200; t += 16; g.event(GestureEngine.MOVE, t, 1, x, y); t += 16; g.event(GestureEngine.UP, t, 0, x, y);
        assertEquals(200, px, 0); expect("point", "held", "drag", "point", "drop");
    }
    @Test public void dragModeDragsAtOnce() { g.mode = Mode.DRAG; hand(1, 200, 0, 1, 160); expect("point", "drag", "point", "drop"); }
    @Test public void trackpadMovesPointerRelatively() {
        g.mode = Mode.TRACKPAD; px = 5; hand(1, 100, 0, 1, 160); assertTrue(px > 90 && px < 110); expect("by");
        hand(1, 0, 0, 1, 40); expect("left");
    }
    @Test public void twoFingerTapIsRightClick() { hand(2, 0, 0, 1, 60); expect("point", "right"); }
    @Test public void twoFingerScroll() { hand(2, 0, 250, 1, 300); assertTrue(sy > 220); assertEquals(1, zoom, 0); expect("point", "scroll", "fling"); }
    @Test public void pinchZooms() {
        hand(2, 0, 0, 2f, 300); assertTrue("" + zoom, zoom > 1.6 && zoom < 2.1); assertEquals(0, sy, 0); expect("point", "zoom", "zoomEnd");
        zoom = 1; hand(2, 0, 0, 0.5f, 300); assertTrue("" + zoom, zoom < 0.65); expect("point", "zoom", "zoomEnd");
    }
    @Test public void threeFingers() {
        hand(3, 0, -200, 1, 200); expect("point", "SWITCHER");
        hand(3, 0, 200, 1, 200); expect("point", "SHOW_DESKTOP");
        hand(3, -200, 0, 1, 200); expect("point", "NEXT_WINDOW");
        hand(3, 200, 0, 1, 200); expect("point", "PREV_WINDOW");
        hand(3, 0, 0, 0.5f, 200); expect("point", "COPY");
        hand(3, 0, 0, 1.6f, 200); expect("point", "PASTE");
    }
    @Test public void fourFingers() {
        hand(4, -200, 0, 1, 200); expect("point", "SNAP_LEFT");
        hand(4, 200, 0, 1, 200); expect("point", "SNAP_RIGHT");
        hand(4, 0, -200, 1, 200); expect("point", "MAXIMIZE");
        hand(4, 0, 200, 1, 200); expect("point", "MINIMIZE");
        hand(4, 0, 0, 0.5f, 200); expect("point", "LAUNCHER");
        hand(4, 0, 0, 1.6f, 200); expect("point", "SHOW_DESKTOP");
        hand(5, 0, 0, 0.5f, 200); expect("point", "LAUNCHER");
    }
    @Test public void swipeWithNaturalSpreadIsNotAPinch() { hand(3, -260, 40, 0.86f, 180); expect("point", "NEXT_WINDOW"); hand(4, 20, -260, 1.15f, 180); expect("point", "MAXIMIZE"); }
    @Test public void oneActionPerTouch() { hand(3, 0, -900, 0.4f, 400); assertEquals(1, log.stream().filter(s -> s.equals(s.toUpperCase())).count()); }
    @Test public void threeFingerDoubleTapUndoes() { hand(3, 0, 0, 1, 40); assertEquals(List.of("point"), log); t += 120; hand(3, 0, 0, 1, 40); expect("point", "UNDO"); hand(3, 0, 0, 1, 40); expect("point"); }
    /** Real fingers drift while they lift one after the other. */
    private void sloppyTap(int n) {
        float[] xs = new float[n], ys = new float[n];
        place(n, 0, 0, 1, xs, ys);
        for (int k = 1; k <= n; k++) { g.event(GestureEngine.DOWN, t, k, xs, ys); t += 10; }
        t += 40;
        for (int k = n - 1; k >= 1; k--) { g.event(GestureEngine.UP, t, k, xs, ys); t += 8; xs[0] += 2; g.event(GestureEngine.MOVE, t, k, xs, ys); t += 8; }
        g.event(GestureEngine.UP, t, 0, xs, ys);
    }
    @Test public void tapSurvivesUnevenLifting() {
        sloppyTap(2); expect("point", "right");
        sloppyTap(3); t += 110; sloppyTap(3); expect("point", "UNDO");
    }
    @Test public void multiCanBeTurnedOff() { g.multi = false; hand(3, 0, -200, 1, 200); hand(4, 0, 0, 0.5f, 200); expect("point"); }
    @Test public void cancelReleasesTheButton() {
        g.mode = Mode.DRAG; float[] x = {0}, y = {0}; g.event(GestureEngine.DOWN, t, 1, x, y); x[0] = 50; g.event(GestureEngine.MOVE, t + 9, 1, x, y); g.event(GestureEngine.CANCEL, t + 20, 0, x, y);
        expect("point", "drag", "point", "drop");
    }
    /** Whatever the fingers do, a pressed button must always be released. */
    @Test public void randomInputNeverLeavesAButtonDown() {
        Random r = new Random(7);
        for (int round = 0; round < 3000; round++) {
            g.mode = Mode.values()[r.nextInt(3)];
            int n = 0; float[] x = new float[6], y = new float[6];
            for (int i = 0; i < 40; i++) {
                t += r.nextInt(120);
                int k = r.nextInt(10);
                if (n == 0 || k == 0 && n < 6) { x[n] = r.nextInt(2000); y[n] = r.nextInt(1000); n++; g.event(GestureEngine.DOWN, t, n, x, y); }
                else if (k == 1) { n--; g.event(GestureEngine.UP, t, n, x, y); }
                else { for (int j = 0; j < n; j++) { x[j] += r.nextInt(121) - 60; y[j] += r.nextInt(121) - 60; } g.event(GestureEngine.MOVE, t, n, x, y); }
            }
            while (n > 0) { n--; g.event(GestureEngine.UP, ++t, n, x, y); }
            assertEquals(Collections.frequency(log, "drag"), Collections.frequency(log, "drop"));
            log.clear();
        }
    }
}
