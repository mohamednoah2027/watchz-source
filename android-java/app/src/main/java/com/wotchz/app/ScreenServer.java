/*
 * watchz - ScreenServer.java
 *
 * TCP server on the phone that pushes the encoded screen to every receiver.
 * Packet layout: [type 1 byte][pts 8 bytes][length 4 bytes][payload].
 */
package com.wotchz.app;

import android.util.Log;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Pushes the encoded screen to every receiver over one TCP socket each.
 * Packet: [type 1B][pts us 8B][len 4B][payload].
 * types: 0 ping, 1 config (w 4B, h 4B, SPS/PPS), 2 key frame, 3 delta frame,
 *        4 audio (PCM16 44.1k stereo), 6 status text ("live" / "idle" / "stopped").
 */
public class ScreenServer {
    private static final String TAG = "wotchz-screen";
    public static final int T_PING = 0, T_CONFIG = 1, T_KEY = 2, T_DELTA = 3, T_AUDIO = 4, T_STATUS = 6;

    public static volatile ScreenServer instance;
    /** Called when a receiver joins, so the encoder can make a key frame right away. */
    public static volatile Runnable keyRequester;

    private ServerSocket ss;
    private volatile boolean running;
    private volatile String token = "";
    private final List<Client> clients = new CopyOnWriteArrayList<>();
    private volatile byte[] lastConfig;
    private volatile String status = "idle";
    public static volatile long framesSent, bytesSent, droppedFrames;
    public static volatile String lastEvent = "-";

    static class Client {
        Socket s;
        String addr = "?";
        final LinkedBlockingQueue<byte[]> q = new LinkedBlockingQueue<>();
        volatile boolean waitKey = true;
    }

    public synchronized int start(String tok) throws IOException {
        stop();
        token = tok;
        ss = new ServerSocket(0);
        ss.setReuseAddress(true);
        running = true;
        instance = this;
        final ServerSocket sock = ss;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                while (running) {
                    try {
                        final Socket c = sock.accept();
                        Thread h = new Thread(new Runnable() {
                            @Override public void run() { serve(c); }
                        }, "wotchz-scr-client");
                        h.setDaemon(true);
                        h.start();
                    } catch (IOException e) { break; }
                }
            }
        }, "wotchz-scr-accept");
        t.setDaemon(true);
        t.start();
        return ss.getLocalPort();
    }

    public synchronized void stop() {
        running = false;
        try { if (ss != null) ss.close(); } catch (Exception ignored) { }
        ss = null;
        for (Client c : clients) { try { c.s.close(); } catch (Exception ignored) { } }
        clients.clear();
        lastConfig = null;
        status = "idle";
        if (instance == this) instance = null;
    }

    public int port() { return ss == null ? 0 : ss.getLocalPort(); }
    public int clientCount() { return clients.size(); }

    private static byte[] packet(int type, long pts, byte[] d, int off, int len) {
        ByteBuffer b = ByteBuffer.allocate(13 + len);
        b.put((byte) type).putLong(pts).putInt(len);
        if (len > 0) b.put(d, off, len);
        return b.array();
    }

    public void setConfig(int w, int h, byte[] csd, int len) {
        ByteBuffer b = ByteBuffer.allocate(8 + len);
        b.putInt(w).putInt(h).put(csd, 0, len);
        byte[] p = packet(T_CONFIG, 0, b.array(), 0, 8 + len);
        lastConfig = p;
        for (Client c : clients) { c.waitKey = true; c.q.offer(p); }
    }

    public void setStatus(String s) {
        status = s;
        byte[] d = s.getBytes(StandardCharsets.UTF_8);
        byte[] p = packet(T_STATUS, 0, d, 0, d.length);
        for (Client c : clients) c.q.offer(p);
        if ("idle".equals(s) || "stopped".equals(s)) lastConfig = null;
    }

    /** Longest allowed send queue per receiver (video + audio packets, roughly half a second). */
    private static final int QMAX = 40;

    public void sendVideo(boolean key, long pts, byte[] d, int off, int len) {
        byte[] p = packet(key ? T_KEY : T_DELTA, pts, d, off, len);
        framesSent++;
        for (Client c : clients) {
            if (key) c.waitKey = false;
            else if (c.waitKey) continue;
            if (c.q.size() > QMAX) {           // receiver or link too slow (about 0.5 s behind): drop and restart at the next key frame
                c.q.clear();
                byte[] cfg = lastConfig;
                if (cfg != null) c.q.offer(cfg);
                c.waitKey = true;
                droppedFrames++;
                if (key) { c.waitKey = false; } else {
                    Runnable kr = keyRequester;
                    if (kr != null) { try { kr.run(); } catch (Throwable ignored) { } }
                    continue;
                }
            }
            c.q.offer(p);
            bytesSent += len;
        }
    }

    public void sendAudio(long pts, byte[] d, int len) {
        byte[] p = null;
        for (Client c : clients) {
            if (c.q.size() > QMAX) continue;
            if (p == null) p = packet(T_AUDIO, pts, d, 0, len);
            c.q.offer(p);
        }
    }

    private void serve(Socket s) {
        Client c = new Client();
        c.s = s;
        try {
            c.addr = s.getInetAddress() == null ? "?" : s.getInetAddress().getHostAddress();
            s.setTcpNoDelay(true);
            s.setSoTimeout(6000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            StringBuilder sb = new StringBuilder();
            int ch;
            while ((ch = in.read()) >= 0 && ch != '\n' && sb.length() < 80) sb.append((char) ch);
            String line = sb.toString().trim();
            if (!line.equals("WZSCR1 " + token)) {
                lastEvent = "bad hello from " + c.addr;
                s.close();
                return;
            }
            OutputStream out = s.getOutputStream();
            out.write("OK\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            s.setSoTimeout(0);
            byte[] st = status.getBytes(StandardCharsets.UTF_8);
            c.q.offer(packet(T_STATUS, 0, st, 0, st.length));
            byte[] cfg = lastConfig;
            if (cfg != null) c.q.offer(cfg);
            clients.add(c);
            lastEvent = "receiver joined " + c.addr + " (" + clients.size() + ")";
            Runnable kr = keyRequester;
            if (kr != null) { try { kr.run(); } catch (Throwable ignored) { } }
            final InputStream rin = in;
            Thread rd = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        int b;
                        while (running && (b = rin.read()) >= 0) {
                            if (b == 'K') {
                                c.waitKey = true;
                                Runnable k2 = keyRequester;
                                if (k2 != null) { try { k2.run(); } catch (Throwable ignored) { } }
                            }
                        }
                    } catch (Throwable ignored) { }
                }
            }, "wotchz-scr-rd");
            rd.setDaemon(true);
            rd.start();
            while (running) {
                byte[] p = c.q.poll(2500, TimeUnit.MILLISECONDS);
                if (p == null) p = packet(T_PING, 0, null, 0, 0);
                out.write(p);
                if (c.q.isEmpty()) out.flush();
            }
        } catch (Throwable t) {
            Log.w(TAG, "client " + c.addr + ": " + t);
        } finally {
            clients.remove(c);
            lastEvent = "receiver left " + c.addr + " (" + clients.size() + ")";
            try { s.close(); } catch (Exception ignored) { }
        }
    }
}
