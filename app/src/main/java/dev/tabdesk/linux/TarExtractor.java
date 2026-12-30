package dev.tabdesk.linux;

import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Minimal GNU/ustar reader: files, folders, symlinks and hard links (copied). Device nodes are skipped. */
public final class TarExtractor {
    public interface Fs {
        void symlink(String target, File link) throws IOException;
        void chmod(File f, int mode) throws IOException;
    }
    public interface Progress { void onEntry(int count); }

    private final InputStream in;
    private final File root;
    private final Fs fs;
    private final byte[] buf = new byte[1 << 16];

    public TarExtractor(InputStream in, File root, Fs fs) { this.in = in; this.root = root; this.fs = fs; }

    public int extract(Progress progress) throws IOException {
        byte[] h = new byte[512];
        String longName = null, longLink = null;
        int n = 0;
        while (true) {
            readFully(h, 512);
            if (h[0] == 0) return n;
            long size = octal(h, 124, 12);
            char type = (char) h[156];
            if (type == 'L') { longName = text(size); continue; }
            if (type == 'K') { longLink = text(size); continue; }
            String name = longName != null ? longName : str(h, 0, 100);
            if (longName == null && str(h, 257, 5).equals("ustar") && h[263] == '0' && h[345] != 0) name = str(h, 345, 155) + "/" + name;
            String link = longLink != null ? longLink : str(h, 157, 100);
            longName = longLink = null;
            int mode = (int) octal(h, 100, 8) & 07777;
            File f = resolve(name);
            switch (type) {
                case '5':
                    if (!f.isDirectory() && !f.mkdirs()) throw new IOException("mkdir " + f);
                    fs.chmod(f, mode | 0700);
                    break;
                case '2':
                    prepare(f);
                    fs.symlink(link, f);
                    break;
                case '1':
                    prepare(f);
                    copy(resolve(link), f);
                    fs.chmod(f, mode | 0600);
                    break;
                case '0': case '\0':
                    prepare(f);
                    try (OutputStream o = new FileOutputStream(f)) { body(size, o); }
                    fs.chmod(f, mode | 0600);
                    size = 0;
                    break;
                default:
                    break;
            }
            if (size > 0) body(size, null);
            if (++n % 200 == 0 && progress != null) progress.onEntry(n);
        }
    }

    private File resolve(String name) throws IOException {
        for (String p : name.split("/")) if (p.equals("..")) throw new IOException("unsafe path " + name);
        return new File(root, name);
    }

    private static void prepare(File f) throws IOException {
        File d = f.getParentFile();
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("mkdir " + d);
        f.delete();
    }

    private void copy(File from, File to) throws IOException {
        try (InputStream i = new java.io.FileInputStream(from); OutputStream o = new FileOutputStream(to)) {
            int r;
            while ((r = i.read(buf)) > 0) o.write(buf, 0, r);
        }
    }

    private void body(long size, OutputStream o) throws IOException {
        long left = size;
        while (left > 0) {
            int r = in.read(buf, 0, (int) Math.min(buf.length, left));
            if (r < 0) throw new EOFException();
            if (o != null) o.write(buf, 0, r);
            left -= r;
        }
        int pad = (int) ((512 - size % 512) % 512);
        if (pad > 0) readFully(buf, pad);
    }

    private String text(long size) throws IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        body(size, o);
        byte[] b = o.toByteArray();
        return str(b, 0, b.length);
    }

    private void readFully(byte[] b, int len) throws IOException {
        int off = 0;
        while (off < len) {
            int r = in.read(b, off, len - off);
            if (r < 0) throw new EOFException();
            off += r;
        }
    }

    private static String str(byte[] b, int off, int len) {
        int e = off;
        while (e < off + len && b[e] != 0) e++;
        return new String(b, off, e - off, StandardCharsets.UTF_8);
    }

    private static long octal(byte[] b, int off, int len) {
        long v = 0;
        for (int i = off; i < off + len; i++) if (b[i] >= '0' && b[i] <= '7') v = v * 8 + b[i] - '0';
        return v;
    }
}
