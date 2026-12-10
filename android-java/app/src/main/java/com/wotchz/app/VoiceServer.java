/*
 * watchz - VoiceServer.java
 *
 * Talk-back voice on the host side: receives the guests' voice frames and mixes them
 * so everybody hears everybody.
 */
package com.wotchz.app;

import android.util.Log;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Talk-back channel that runs on the sending phone.
 *
 * Every receiver opens one TCP connection, sends its mic frames up, and gets the
 * mix of everybody else back down. The host's own mic goes into the same mix.
 * Frames are raw 16 kHz mono PCM, 50 ms each, so there is no codec to go wrong.
 */
public class VoiceServer {

    private static final String TAG = "wotchz-voice";
    public static final int FRAME_BYTES = 1600;      // 50 ms at 16 kHz mono 16-bit
    private static final int SAMPLES = FRAME_BYTES / 2;

    public interface Sink { void onMixed(short[] pcm, int samples); }

    public static volatile VoiceServer instance;

    private ServerSocket socket;
    private volatile boolean running = false;
    private volatile String token = "";
    private final List<Client> clients = new CopyOnWriteArrayList<>();
    private volatile Sink hostSink;
    private volatile byte[] hostFrame;
    private Thread acceptThread;
    private Thread mixThread;

    static class Client {
        Socket s;
        DataInputStream in;
        DataOutputStream out;
        volatile byte[] latest;
        volatile boolean dead;
        final ArrayBlockingQueue<byte[]> outbox = new ArrayBlockingQueue<>(4);
        Thread writer;
    }

    public static VoiceServer get() { return instance; }

    public synchronized int start(String tok) throws IOException {
        stop();
        token = tok == null ? "" : tok;
        socket = new ServerSocket(0);
        socket.setReuseAddress(true);
        running = true;
        instance = this;
        acceptThread = new Thread(new Runnable() {
            @Override public void run() { acceptLoop(); }
        }, "wotchz-voice-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        mixThread = new Thread(new Runnable() {
            @Override public void run() { mixLoop(); }
        }, "wotchz-voice-mix");
        mixThread.setDaemon(true);
        mixThread.start();
        Log.i(TAG, "voice server on " + socket.getLocalPort());
        return socket.getLocalPort();
    }

    public int port() { return socket == null ? 0 : socket.getLocalPort(); }

    public synchronized void stop() {
        running = false;
        try { if (socket != null) socket.close(); } catch (Exception ignored) { }
        socket = null;
        for (Client c : clients) close(c);
        clients.clear();
        hostSink = null;
        hostFrame = null;
        if (instance == this) instance = null;
    }

    public int listeners() { return clients.size(); }

    public void setHostSink(Sink s) { hostSink = s; }

    public void feedHost(byte[] frame) { if (frame != null) hostFrame = frame; }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket s = socket.accept();
                Thread t = new Thread(new Runnable() {
                    @Override public void run() { handshake(s); }
                }, "wotchz-voice-hello");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                if (running) Log.w(TAG, "accept " + e.getMessage());
                break;
            }
        }
    }

    private void handshake(Socket s) {
        try {
            s.setTcpNoDelay(true);
            s.setSoTimeout(5000);   // a silent connection must not hold a thread forever
            InputStream raw = s.getInputStream();
            StringBuilder sb = new StringBuilder();
            int b, guard = 0;
            while ((b = raw.read()) >= 0 && b != '\n' && guard++ < 200) sb.append((char) b);
            String hello = sb.toString().trim();
            if (!hello.startsWith("WOTCHZ-VOICE ") || !hello.substring(13).trim().equals(token)) {
                Log.w(TAG, "bad hello");
                try { s.close(); } catch (Exception ignored) { }
                return;
            }
            s.setSoTimeout(0);
            final Client c = new Client();
            c.s = s;
            c.in = new DataInputStream(raw);
            c.out = new DataOutputStream(s.getOutputStream());
            clients.add(c);
            Log.i(TAG, "voice listener joined, total " + clients.size());
            c.writer = new Thread(new Runnable() {
                @Override public void run() { writeLoop(c); }
            }, "wotchz-voice-out");
            c.writer.setDaemon(true);
            c.writer.start();
            readLoop(c);
        } catch (Throwable t) {
            try { s.close(); } catch (Exception ignored) { }
        }
    }

    private void readLoop(Client c) {
        byte[] buf = new byte[FRAME_BYTES];
        try {
            while (running && !c.dead) {
                int type = c.in.readUnsignedByte();
                int len = c.in.readUnsignedShort();
                if (len <= 0 || len > 8192) break;
                if (len > buf.length) buf = new byte[len];
                c.in.readFully(buf, 0, len);
                if (type == 1) {
                    byte[] copy = new byte[len];
                    System.arraycopy(buf, 0, copy, 0, len);
                    c.latest = copy;
                }
            }
        } catch (Throwable ignored) {
        }
        close(c);
        clients.remove(c);
        Log.i(TAG, "voice listener left, total " + clients.size());
    }

    private void writeLoop(Client c) {
        try {
            while (running && !c.dead) {
                byte[] f = c.outbox.take();
                if (f == null) break;
                c.out.writeByte(1);
                c.out.writeShort(f.length);
                c.out.write(f);
                c.out.flush();
            }
        } catch (Throwable ignored) {
        }
        close(c);
    }

    private void mixLoop() {
        while (running) {
            long t0 = System.currentTimeMillis();
            short[] mix = new short[SAMPLES];
            short[] host = decode(hostFrame);
            hostFrame = null;
            if (host != null) add(mix, host);

            List<Client> live = new ArrayList<>(clients);
            Map<Client, short[]> per = new HashMap<>();
            for (Client c : live) {
                short[] f = decode(c.latest);
                c.latest = null;
                if (f != null) {
                    add(mix, f);
                    per.put(c, f);
                }
            }

            boolean any = host != null || !per.isEmpty();
            if (any) {
                // the host hears everybody else, never himself
                Sink s = hostSink;
                if (s != null) {
                    short[] forHost = mix.clone();
                    if (host != null) sub(forHost, host);
                    s.onMixed(forHost, SAMPLES);
                }
                for (Client c : live) {
                    short[] own = per.get(c);
                    if (own == null) {
                        c.outbox.offer(encode(mix));
                    } else {
                        short[] copy = mix.clone();
                        sub(copy, own);
                        c.outbox.offer(encode(copy));
                    }
                }
            }

            long dt = System.currentTimeMillis() - t0;
            try { Thread.sleep(Math.max(5, 50 - dt)); } catch (InterruptedException e) { return; }
        }
    }

    private static void close(Client c) {
        c.dead = true;
        try { if (c.s != null) c.s.close(); } catch (Exception ignored) { }
    }

    private static short[] decode(byte[] b) {
        if (b == null || b.length < 2) return null;
        int n = b.length / 2;
        short[] s = new short[n];
        for (int i = 0; i < n; i++) s[i] = (short) ((b[2 * i] & 0xFF) | (b[2 * i + 1] << 8));
        return s;
    }

    private static byte[] encode(short[] s) {
        byte[] b = new byte[s.length * 2];
        for (int i = 0; i < s.length; i++) {
            b[2 * i] = (byte) (s[i] & 0xFF);
            b[2 * i + 1] = (byte) ((s[i] >> 8) & 0xFF);
        }
        return b;
    }

    private static void add(short[] mix, short[] f) {
        int n = Math.min(mix.length, f.length);
        for (int i = 0; i < n; i++) {
            int v = mix[i] + f[i];
            if (v > 32767) v = 32767;
            else if (v < -32768) v = -32768;
            mix[i] = (short) v;
        }
    }

    private static void sub(short[] mix, short[] f) {
        int n = Math.min(mix.length, f.length);
        for (int i = 0; i < n; i++) {
            int v = mix[i] - f[i];
            if (v > 32767) v = 32767;
            else if (v < -32768) v = -32768;
            mix[i] = (short) v;
        }
    }
}
