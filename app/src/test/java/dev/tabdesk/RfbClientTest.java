package dev.tabdesk;
import static org.junit.Assert.*;
import dev.tabdesk.rfb.RfbClient;
import java.io.*;
import java.net.*;
import java.nio.channels.SocketChannel;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import org.junit.*;
/** Runs against a real TigerVNC server over a unix socket, as in the app. */
public class RfbClientTest {
    private Process x; private Path sock; private RfbClient c;
    private volatile int w, h, frames; private volatile String clip; private volatile boolean closed;
    private static String sh(String s) throws Exception {
        Process p = new ProcessBuilder("bash", "-c", s).redirectErrorStream(true).start();
        String o = new String(p.getInputStream().readAllBytes()); p.waitFor(); return o.trim();
    }
    // Channels.newInputStream/newOutputStream share one lock, so a blocked read would stop writes.
    private static InputStream in(SocketChannel ch) {
        return new InputStream() {
            public int read() throws IOException { byte[] b = new byte[1]; return read(b, 0, 1) < 0 ? -1 : b[0] & 255; }
            public int read(byte[] b, int o, int l) throws IOException { return ch.read(java.nio.ByteBuffer.wrap(b, o, l)); }
        };
    }
    private static OutputStream out(SocketChannel ch) {
        return new OutputStream() {
            public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }
            public void write(byte[] b, int o, int l) throws IOException { java.nio.ByteBuffer x = java.nio.ByteBuffer.wrap(b, o, l); while (x.hasRemaining()) ch.write(x); }
        };
    }
    private static void until(String what, BooleanSupplier b) throws Exception {
        for (int i = 0; i < 100; i++) { if (b.getAsBoolean()) return; Thread.sleep(50); }
        fail("timeout: " + what);
    }
    @Before public void up() throws Exception {
        Assume.assumeTrue(new File("/usr/bin/Xvnc").exists());
        sock = Files.createTempDirectory("rfb").resolve("s");
        x = new ProcessBuilder("Xvnc", ":77", "-geometry", "800x600", "-depth", "24", "-rfbport", "-1", "-rfbunixpath", sock.toString(),
                "-SecurityTypes", "None", "-AcceptSetDesktopSize", "-ac", "-SendPrimary=0", "-SetPrimary=0").redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
        until("server", () -> Files.exists(sock)); Thread.sleep(300);
        SocketChannel ch = SocketChannel.open((SocketAddress) Class.forName("java.net.UnixDomainSocketAddress").getMethod("of", Path.class).invoke(null, sock));
        c = new RfbClient(in(ch), out(ch), ch, new RfbClient.Listener() {
            public void onSize(int a, int b) { w = a; h = b; }
            public void onFrame() { frames++; }
            public void onClipboard(String t) { clip = t; }
            public void onClosed(Throwable t) { closed = true; }
        });
        c.start(); until("first frame", () -> frames > 0);
    }
    @After public void down() { if (c != null) c.close(); if (x != null) x.destroy(); }
    private int pixel(int px, int py) {
        int[] r = new int[1];
        c.withFrame((b, fw, fh) -> { int i = (py * fw + px) * 4; r[0] = (b[i] & 255) << 16 | (b[i + 1] & 255) << 8 | b[i + 2] & 255; });
        return r[0];
    }
    @Test public void colorsAndResize() throws Exception {
        assertEquals(800, w); assertEquals(600, h);
        sh("DISPLAY=:77 xsetroot -solid '#ff8010'");
        until("color", () -> pixel(400, 300) == 0xff8010);
        c.resize(1866, 1168);
        until("resize", () -> w == 1866 && h == 1168);
        sh("DISPLAY=:77 xsetroot -solid '#1080ff'");
        until("color after resize", () -> pixel(1865, 1167) == 0x1080ff);
    }
    @Test public void pointer() throws Exception {
        c.pointer(0, 123, 45);
        until("pointer", () -> { try { return sh("DISPLAY=:77 xdotool getmouselocation").startsWith("x:123 y:45"); } catch (Exception e) { return false; } });
    }
    @Test public void koreanClipboardBothWays() throws Exception {
        sh("printf '한글 복사' | DISPLAY=:77 xclip -selection clipboard >/dev/null 2>&1 &");
        until("from desktop", () -> "한글 복사".equals(clip));
        c.setClipboard("붙여넣기\n둘째 줄");
        until("to desktop", () -> { try { return "붙여넣기\n둘째 줄".equals(sh("DISPLAY=:77 timeout 1 xclip -o -selection clipboard").replace("\r", "")); } catch (Exception e) { return false; } });
    }
    private RfbClient second(RfbClient.Listener l) throws Exception {
        SocketChannel ch = SocketChannel.open((SocketAddress) Class.forName("java.net.UnixDomainSocketAddress").getMethod("of", Path.class).invoke(null, sock));
        return new RfbClient(in(ch), out(ch), ch, l);
    }
    /** The app shares Android's clipboard the moment it connects, before the server has introduced itself. */
    @Test public void koreanClipboardRightAfterConnecting() throws Exception {
        RfbClient d = second(new RfbClient.Listener() { public void onSize(int a, int b) { } public void onFrame() { } public void onClipboard(String t) { } public void onClosed(Throwable t) { } });
        d.start(); d.setClipboard("안녕 clip");
        until("text", () -> { try { return "안녕 clip".equals(sh("DISPLAY=:77 timeout 1 xclip -o -selection clipboard")); } catch (Exception e) { return false; } });
        d.close();
    }
    /** Selecting is not copying. */
    @Test public void selectionAloneIsNotShared() throws Exception {
        sh("printf 'only selected' | DISPLAY=:77 xclip -selection primary >/dev/null 2>&1 &");
        Thread.sleep(900); assertNull(clip);
    }
    @Test public void closeEndsReader() throws Exception { c.close(); until("closed", () -> closed); }
}
