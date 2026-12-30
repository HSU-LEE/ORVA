package dev.tabdesk.rfb;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * RFB 3.8 client for a trusted local TigerVNC server. Uses raw pixels, which is the cheapest
 * choice over a unix socket. No Android dependencies, so it is tested against a real Xvnc.
 */
public class RfbClient {
    public interface Listener {
        void onSize(int w, int h);
        /** Pixels changed; read them with {@link #withFrame}. Called on the reader thread. */
        void onFrame();
        /** Text was copied in the desktop; null if it was something else. */
        void onClipboard(String text);
        void onClosed(Throwable cause);
    }
    public interface FrameUser { void use(byte[] rgba, int w, int h); }

    private static final int RAW = 0, COPY = 1, LAST_RECT = -224, DESKTOP_SIZE = -223, EXT_SIZE = -308, EXT_CLIP = 0xC0A1E5CE;
    private static final int CLIP_TEXT = 1, CLIP_CAPS = 1 << 24, CLIP_REQUEST = 1 << 25, CLIP_PEEK = 1 << 26, CLIP_NOTIFY = 1 << 27, CLIP_PROVIDE = 1 << 28;
    private static final byte[] STOP = new byte[0];

    private final DataInputStream in;
    private final OutputStream out;
    private final Closeable socket;
    private final Listener listener;
    private final LinkedBlockingQueue<byte[]> outbox = new LinkedBlockingQueue<>();
    private final Object frameLock = new Object();
    private byte[] fb = new byte[0];
    private int w, h;
    private volatile boolean closed;
    private volatile boolean serverResizes;
    private volatile boolean extClip;
    private volatile String localClip;
    private int wantW, wantH;

    public RfbClient(InputStream in, OutputStream out, Closeable socket, Listener listener) {
        this.in = new DataInputStream(new java.io.BufferedInputStream(in, 1 << 18));
        this.out = out;
        this.socket = socket;
        this.listener = listener;
    }

    public void start() {
        Thread r = new Thread(this::readLoop, "rfb-read");
        r.start();
    }

    public void close() {
        closed = true;
        outbox.add(STOP);
        try { socket.close(); } catch (IOException ignored) { }
    }

    public void withFrame(FrameUser u) { synchronized (frameLock) { u.use(fb, w, h); } }

    // ---- input ----

    public void pointer(int buttons, int x, int y) {
        ByteBuffer b = ByteBuffer.allocate(6);
        b.put((byte) 5).put((byte) buttons).putShort((short) clamp(x, w)).putShort((short) clamp(y, h));
        outbox.add(b.array());
    }

    public void key(int keysym, boolean down) {
        outbox.add(ByteBuffer.allocate(8).put((byte) 4).put((byte) (down ? 1 : 0)).putShort((short) 0).putInt(keysym).array());
    }

    /** Asks the server for a new screen size. Remembered until the server says it can resize. */
    public synchronized void resize(int nw, int nh) {
        wantW = nw; wantH = nh;
        if (serverResizes) sendResize();
    }

    private synchronized void sendResize() {
        if (wantW <= 0 || (wantW == w && wantH == h)) return;
        ByteBuffer b = ByteBuffer.allocate(24);
        b.put((byte) 251).put((byte) 0).putShort((short) wantW).putShort((short) wantH).put((byte) 1).put((byte) 0);
        b.putInt(0).putShort((short) 0).putShort((short) 0).putShort((short) wantW).putShort((short) wantH).putInt(0);
        outbox.add(b.array());
        wantW = 0;
    }

    /** Offers text to the desktop. Before the server has said that it takes UTF-8, the offer waits. */
    public synchronized void setClipboard(String text) {
        if (text == null || text.isEmpty()) return;
        localClip = text;
        if (extClip) outbox.add(clip(CLIP_NOTIFY | CLIP_TEXT, null)); else offerWaits = true;
    }
    /** Text both sides already have, so that connecting again does not replace what was copied in the desktop. */
    public synchronized void assumeClipboard(String text) { localClip = text; }
    private boolean offerWaits;

    // ---- protocol ----

    private void readLoop() {
        Throwable cause = null;
        try {
            handshake();
            Thread t = new Thread(this::writeLoop, "rfb-write");
            t.start();
            request(false);
            while (!closed) {
                int type = in.readUnsignedByte();
                if (type == 0) update();
                else if (type == 1) { in.readByte(); in.readUnsignedShort(); skip(in.readUnsignedShort() * 6L); }
                else if (type == 3) cutText();
                else if (type != 2) throw new IOException("unknown message " + type);
            }
        } catch (Throwable e) { cause = e; }
        boolean asked = closed;
        close();
        listener.onClosed(asked ? null : cause);
    }

    private void writeLoop() {
        try {
            while (true) {
                byte[] m = outbox.take();
                if (m == STOP) return;
                out.write(m);
                if (outbox.isEmpty()) out.flush();
            }
        } catch (IOException | InterruptedException e) { close(); }
    }

    private void handshake() throws IOException {
        byte[] v = new byte[12];
        in.readFully(v);
        out.write("RFB 003.008\n".getBytes(StandardCharsets.US_ASCII));
        int n = in.readUnsignedByte();
        if (n == 0) throw new IOException("refused: " + reason());
        boolean none = false;
        for (int i = 0; i < n; i++) none |= in.readUnsignedByte() == 1;
        if (!none) throw new IOException("server wants a password");
        out.write(1);
        if (in.readInt() != 0) throw new IOException("refused: " + reason());
        out.write(1);
        int sw = in.readUnsignedShort(), sh = in.readUnsignedShort();
        skip(16);
        skip(in.readInt());
        setSize(sw, sh);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream o = new DataOutputStream(bo);
        // 32bpp little endian with red first: identical to Android's ARGB_8888 memory order.
        o.write(new byte[]{0, 0, 0, 0, 32, 24, 0, 1, 0, (byte) 255, 0, (byte) 255, 0, (byte) 255, 0, 8, 16, 0, 0, 0});
        int[] enc = {COPY, RAW, LAST_RECT, DESKTOP_SIZE, EXT_SIZE, EXT_CLIP};
        o.writeByte(2); o.writeByte(0); o.writeShort(enc.length);
        for (int e : enc) o.writeInt(e);
        out.write(bo.toByteArray());
        out.flush();
    }

    private void request(boolean incremental) {
        outbox.add(ByteBuffer.allocate(10).put((byte) 3).put((byte) (incremental ? 1 : 0)).putInt(0).putShort((short) w).putShort((short) h).array());
    }

    private void setSize(int nw, int nh) {
        synchronized (frameLock) {
            if (nw == w && nh == h) return;
            w = nw; h = nh; fb = new byte[w * h * 4];
        }
        listener.onSize(nw, nh);
    }

    private void update() throws IOException {
        in.readByte();
        int n = in.readUnsignedShort();
        // Ask for the next frame before reading this one, so the server prepares it meanwhile.
        // Always incremental: a full request makes the server announce its size again, forever.
        // After a resize the server sends everything by itself.
        request(true);
        boolean drew = false;
        for (int i = 0; i < n; i++) {
            int x = in.readUnsignedShort(), y = in.readUnsignedShort(), rw = in.readUnsignedShort(), rh = in.readUnsignedShort();
            int enc = in.readInt();
            if (enc == LAST_RECT) break;
            if (enc == DESKTOP_SIZE) { setSize(rw, rh); continue; }
            if (enc == EXT_SIZE) {
                int screens = in.readUnsignedByte();
                skip(3 + 16L * screens);
                if (!(x == 1 && y != 0)) setSize(rw, rh);
                serverResizes = true;
                sendResize();
                continue;
            }
            if (x + rw > w || y + rh > h) throw new IOException("rectangle outside screen");
            synchronized (frameLock) {
                int stride = w * 4;
                if (enc == RAW) {
                    for (int r = 0; r < rh; r++) in.readFully(fb, (y + r) * stride + x * 4, rw * 4);
                } else if (enc == COPY) {
                    int sx = in.readUnsignedShort(), sy = in.readUnsignedShort();
                    if (sx + rw > w || sy + rh > h) throw new IOException("copy outside screen");
                    for (int k = 0; k < rh; k++) {
                        int r = sy < y ? rh - 1 - k : k;
                        System.arraycopy(fb, (sy + r) * stride + sx * 4, fb, (y + r) * stride + x * 4, rw * 4);
                    }
                } else throw new IOException("unknown encoding " + enc);
            }
            drew = true;
        }
        if (drew) listener.onFrame();
    }

    private void cutText() throws IOException {
        skip(3);
        int len = in.readInt();
        if (len >= 0) {
            byte[] b = body(len);
            offer(new String(b, StandardCharsets.ISO_8859_1));
            return;
        }
        ByteBuffer b = ByteBuffer.wrap(body(-len));
        int flags = b.getInt();
        if ((flags & CLIP_CAPS) != 0) {
            int actions = CLIP_CAPS | CLIP_REQUEST | CLIP_NOTIFY | CLIP_PROVIDE | CLIP_TEXT;
            outbox.add(clip(actions, ByteBuffer.allocate(4).putInt(1 << 20).array()));
            synchronized (this) {
                extClip = true;
                if (offerWaits) { offerWaits = false; outbox.add(clip(CLIP_NOTIFY | CLIP_TEXT, null)); }
            }
        } else if ((flags & CLIP_NOTIFY) != 0) {
            if ((flags & CLIP_TEXT) != 0) outbox.add(clip(CLIP_REQUEST | CLIP_TEXT, null));
            else { localClip = null; listener.onClipboard(null); } // a picture, or nothing
        } else if ((flags & CLIP_PEEK) != 0) {
            outbox.add(clip(CLIP_NOTIFY | (localClip == null ? 0 : CLIP_TEXT), null));
        } else if ((flags & CLIP_REQUEST) != 0) {
            if (localClip != null) outbox.add(provide(localClip));
        } else if ((flags & CLIP_PROVIDE) != 0 && (flags & CLIP_TEXT) != 0) {
            byte[] z = new byte[b.remaining()];
            b.get(z);
            offer(unpack(z));
        }
    }

    private void offer(String t) {
        t = t.replace("\r\n", "\n");
        if (t.isEmpty() || t.equals(localClip)) return;
        localClip = t;
        listener.onClipboard(t);
    }

    private static byte[] clip(int flags, byte[] payload) {
        int n = 4 + (payload == null ? 0 : payload.length);
        ByteBuffer b = ByteBuffer.allocate(8 + n).put((byte) 6).put(new byte[3]).putInt(-n).putInt(flags);
        if (payload != null) b.put(payload);
        return b.array();
    }

    private static byte[] provide(String text) {
        byte[] t = (text.replace("\n", "\r\n") + "\0").getBytes(StandardCharsets.UTF_8);
        byte[] raw = ByteBuffer.allocate(4 + t.length).putInt(t.length).put(t).array();
        Deflater d = new Deflater();
        d.setInput(raw);
        d.finish();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        while (!d.finished()) o.write(buf, 0, d.deflate(buf));
        d.end();
        return clip(CLIP_PROVIDE | CLIP_TEXT, o.toByteArray());
    }

    private static String unpack(byte[] z) throws IOException {
        Inflater i = new Inflater();
        i.setInput(z);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        try {
            int n;
            while ((n = i.inflate(buf)) > 0 && o.size() < 8 << 20) o.write(buf, 0, n);
        } catch (DataFormatException e) { throw new IOException(e); }
        finally { i.end(); }
        ByteBuffer b = ByteBuffer.wrap(o.toByteArray());
        if (b.remaining() < 4) return "";
        int len = Math.min(b.getInt(), b.remaining());
        while (len > 0 && b.get(3 + len) == 0) len--;
        return new String(b.array(), 4, Math.max(len, 0), StandardCharsets.UTF_8);
    }

    private byte[] body(int len) throws IOException {
        if (len < 0 || len > 64 << 20) throw new IOException("bad length");
        byte[] b = new byte[len];
        in.readFully(b);
        return b;
    }

    private String reason() throws IOException { return new String(body(in.readInt()), StandardCharsets.UTF_8); }

    private void skip(long n) throws IOException {
        while (n > 0) {
            long s = in.skip(n);
            if (s <= 0) { if (in.read() < 0) throw new EOFException(); s = 1; }
            n -= s;
        }
    }

    private static int clamp(int v, int max) { return Math.max(0, Math.min(v, max - 1)); }
}
