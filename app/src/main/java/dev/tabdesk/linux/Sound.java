package dev.tabdesk.linux;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/** Plays what the desktop's programs send to their speaker. Rests while there is silence, so Android may sleep. */
final class Sound extends Thread {
    private static final int RATE = 48000, FRAME = 4, CHUNK = RATE / 50 * FRAME; // 20 ms
    private final File socket;
    private volatile boolean stop;
    private volatile LocalSocket open;

    Sound(File socket) { super("sound"); this.socket = socket; setPriority(MAX_PRIORITY); }

    void end() {
        stop = true;
        LocalSocket s = open;
        if (s != null) try { s.shutdownInput(); s.close(); } catch (IOException ignored) { }
        interrupt();
    }

    @Override public void run() {
        // The sound server comes up after the desktop and may restart.
        while (!stop) {
            try (LocalSocket s = new LocalSocket()) {
                s.connect(new LocalSocketAddress(socket.getPath(), LocalSocketAddress.Namespace.FILESYSTEM));
                open = s;
                play(s.getInputStream());
            } catch (IOException | RuntimeException e) { Log.d("ORVA", "sound: " + e.getMessage()); }
            open = null;
            try { if (!stop) sleep(1500); } catch (InterruptedException e) { return; }
        }
    }

    private void play(InputStream in) throws IOException {
        int size = Math.max(CHUNK * 5, AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT));
        AudioTrack t = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(size).setTransferMode(AudioTrack.MODE_STREAM).build();
        try {
            byte[] b = new byte[CHUNK];
            int quiet = 100;
            boolean playing = false;
            while (!stop) {
                int n = 0;
                while (n < CHUNK) { int k = in.read(b, n, CHUNK - n); if (k < 0) return; n += k; }
                // The two clocks drift apart; what piles up is dropped instead of being heard ever later.
                if (in.available() > CHUNK * 15) { long skip = in.available() / FRAME * FRAME; while (skip > 0) { long k = in.skip(skip); if (k <= 0) break; skip -= k; } }
                quiet = silent(b) ? quiet + 1 : 0;
                if (quiet > 50) { if (playing) { t.pause(); t.flush(); playing = false; } continue; }
                if (!playing) { t.play(); playing = true; }
                t.write(b, 0, CHUNK);
            }
        } finally { t.release(); }
    }
    static boolean silent(byte[] b) { for (byte x : b) if (x != 0) return false; return true; }
}
