/*
 * watchz RN - shared engine: LocalServer.java
 *
 * Tiny HTTP server on the phone: serves /api/manifest (which tells the guest the screen and voice ports) and /api/state (unchanged from the Java app).
 */
package com.wotchz.app;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Log;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tiny LAN HTTP server. Serves the playlist manifest and the video bytes with
 * Range support so the receiving phone can start playing instantly.
 */
public class LocalServer {

    private static final String TAG = "wotchz-server";

    public static class Item {
        public String uri = "";
        public String path = "";
        public String name = "";
        public String type = "video/mp4";
        public long size = 0;
        public long id = -1;
        /** Set when this item is an online link the sender proxies. */
        public String remote = "";
    }

    private final Context app;
    private ServerSocket serverSocket;
    private Thread acceptThread;
    private volatile boolean running = false;
    private volatile String token = "";
    private volatile String mode = "single";
    private volatile List<Item> items = new ArrayList<>();
    /** Talk-back port advertised in the manifest; 0 when voice is off. */
    public volatile int voicePort = 0;
    /** Screen-share port; 0 unless the sender is in screen mode. */
    public volatile int screenPort = 0;
    /** Hook so the on-screen diagnostics panel can show what was served. */
    public interface Logger { void log(String line); }
    public static volatile Logger logger;
    private final AtomicInteger activeStreams = new AtomicInteger(0);
    private final Map<String, Long> recentJoins = new ConcurrentHashMap<>();

    public LocalServer(Context ctx) {
        this.app = ctx.getApplicationContext();
    }

    public synchronized int start(List<Item> list, String streamMode, String tok) throws IOException {
        stop();
        this.items = new ArrayList<>(list);
        this.mode = streamMode;
        this.token = tok;
        this.serverSocket = new ServerSocket(0);
        this.serverSocket.setReuseAddress(true);
        this.running = true;
        final ServerSocket ss = this.serverSocket;
        acceptThread = new Thread(new Runnable() {
            @Override public void run() {
                while (running) {
                    try {
                        final Socket s = ss.accept();
                        Thread t = new Thread(new Runnable() {
                            @Override public void run() { handle(s); }
                        });
                        t.setDaemon(true);
                        t.start();
                    } catch (IOException e) {
                        if (running) Log.w(TAG, "accept: " + e.getMessage());
                        break;
                    }
                }
            }
        }, "wotchz-accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        return serverSocket.getLocalPort();
    }

    public synchronized void stop() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (Exception ignored) { }
        serverSocket = null;
        acceptThread = null;
        recentJoins.clear();
    }

    public boolean isRunning() { return running; }

    public int port() { return serverSocket == null ? 0 : serverSocket.getLocalPort(); }

    /** How many receivers look connected right now. */
    public int receivers() {
        long now = System.currentTimeMillis();
        int recent = 0;
        for (Map.Entry<String, Long> e : recentJoins.entrySet()) {
            if (now - e.getValue() < 25000) recent++;
            else recentJoins.remove(e.getKey());
        }
        return Math.max(recent, activeStreams.get());
    }

    private void handle(Socket socket) {
        OutputStream out = null;
        try {
            socket.setSoTimeout(20000);
            out = new BufferedOutputStream(socket.getOutputStream(), 64 * 1024);
            String head = readHead(socket.getInputStream());
            if (head == null) { socket.close(); return; }
            String[] lines = head.split("\r\n");
            if (lines.length == 0) { socket.close(); return; }
            String[] reqLine = lines[0].split(" ");
            if (reqLine.length < 2) { socket.close(); return; }
            String method = reqLine[0].toUpperCase(Locale.US);
            String path = reqLine[1];
            String range = null;
            String ua = "";
            for (int i = 1; i < lines.length; i++) {
                String l = lines[i];
                int c = l.indexOf(':');
                if (c <= 0) continue;
                String k = l.substring(0, c).trim().toLowerCase(Locale.US);
                String v = l.substring(c + 1).trim();
                if (k.equals("range")) range = v;
                if (k.equals("user-agent")) ua = v;
            }
            String query = "";
            int q = path.indexOf('?');
            if (q >= 0) { query = path.substring(q + 1); path = path.substring(0, q); }
            Map<String, String> params = parseQuery(query);

            if (!token.equals(params.get("t")) && !path.equals("/api/ping")) {
                sendText(out, 403, "{\"error\":\"bad token\"}", method);
                return;
            }

            if (path.equals("/api/ping")) {
                sendText(out, 200, "{\"app\":\"wotchz\",\"ok\":true}", method);
            } else if (path.equals("/api/manifest")) {
                String client = socket.getInetAddress() == null ? "?" : socket.getInetAddress().getHostAddress();
                recentJoins.put(client, System.currentTimeMillis());
                sendText(out, 200, manifestJson(), method);
            } else if (path.equals("/api/state")) {
                sendText(out, 200, PlaySync.json(), method);
            } else if (path.equals("/api/stats")) {
                sendText(out, 200, "{\"receivers\":" + receivers() + "}", method);
            } else if (path.equals("/api/v")) {
                String idx = params.get("i");
                int i = idx == null ? 0 : Integer.parseInt(idx.trim());
                if (i < 0 || i >= items.size()) { sendText(out, 404, "{\"error\":\"no item\"}", method); return; }
                if (socket.getInetAddress() != null) {
                    recentJoins.put(socket.getInetAddress().getHostAddress(), System.currentTimeMillis());
                }
                activeStreams.incrementAndGet();
                try {
                    Log.i(TAG, "serve i=" + i + " range=" + range + " method=" + method
                            + " item=" + items.get(i).name + " size=" + items.get(i).size
                            + " type=" + items.get(i).type + " remote=" + items.get(i).remote);
                    Logger lg = logger;
                    if (lg != null) {
                        try {
                            lg.log("serve i=" + i + " " + (range == null ? "no-range" : range)
                                    + " " + items.get(i).name + " " + items.get(i).size + "B");
                        } catch (Throwable ignored) { }
                    }
                    sendVideo(out, items.get(i), range, method);
                } finally {
                    activeStreams.decrementAndGet();
                }
            } else if (path.equals("/")) {
                sendText(out, 200, "wotchz", method);
            } else {
                sendText(out, 404, "{\"error\":\"not found\"}", method);
            }
        } catch (Throwable t) {
            Log.w(TAG, "conn: " + t.getClass().getSimpleName() + " " + t.getMessage());
        } finally {
            try { if (out != null) out.flush(); } catch (Exception ignored) { }
            try { socket.close(); } catch (Exception ignored) { }
        }
    }

    private String manifestJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"app\":\"wotchz\",\"v\":1,\"voice\":").append(voicePort)
          .append(",\"mode\":\"").append(mode).append("\"")
          .append(screenPort > 0 ? ",\"kind\":\"screen\",\"screen\":" + screenPort : "")
          .append(",\"items\":[");
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"i\":").append(i)
              .append(",\"name\":\"").append(esc(it.name)).append("\"")
              .append(",\"size\":").append(it.size)
              .append(",\"type\":\"").append(esc(it.type)).append("\"}");
        }
        sb.append("]}");
        return sb.toString();
    }

    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '\n' || c == '\r') b.append(' ');
            else if (c < 0x20) b.append(' ');
            else b.append(c);
        }
        return b.toString();
    }

    private void sendText(OutputStream out, int code, String body, String method) throws IOException {
        byte[] bytes = body.getBytes("UTF-8");
        String head = "HTTP/1.1 " + code + " " + (code == 200 ? "OK" : code == 403 ? "Forbidden" : code == 404 ? "Not Found" : "Error") + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Access-Control-Allow-Origin: *\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes("UTF-8"));
        if (!"HEAD".equals(method)) out.write(bytes);
        out.flush();
    }

    private void sendVideo(OutputStream out, Item it, String range, String method) throws IOException {
        if (it.remote != null && !it.remote.isEmpty()) { sendRemote(out, it, range, method); return; }
        boolean byPath = it.path != null && !it.path.isEmpty();
        Uri uri = byPath ? null : Uri.parse(it.uri);
        long total = it.size;
        if (total <= 0) {
            if (byPath) {
                java.io.File f = new java.io.File(it.path);
                total = f.length();
            } else {
                total = querySize(uri);
            }
            it.size = total;
        }
        long start = 0, end = total > 0 ? total - 1 : -1;
        boolean partial = false;
        if (range != null && range.startsWith("bytes=") && total > 0) {
            String spec = range.substring(6).split(",")[0].trim();
            int dash = spec.indexOf('-');
            try {
                if (dash >= 0) {
                    String a = spec.substring(0, dash).trim();
                    String b = spec.substring(dash + 1).trim();
                    if (a.isEmpty() && !b.isEmpty()) {
                        long n = Long.parseLong(b);
                        start = Math.max(0, total - n);
                    } else {
                        if (!a.isEmpty()) start = Long.parseLong(a);
                        if (!b.isEmpty()) end = Long.parseLong(b);
                    }
                    if (end >= total) end = total - 1;
                    partial = true;
                }
            } catch (NumberFormatException ignored) { start = 0; end = total - 1; partial = false; }
        }
        if (total > 0 && start > end) {
            String h416 = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */" + total
                    + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
            out.write(h416.getBytes("UTF-8"));
            out.flush();
            return;
        }
        long len = total > 0 ? (end - start + 1) : -1;
        StringBuilder head = new StringBuilder();
        head.append("HTTP/1.1 ").append(partial ? "206 Partial Content" : "200 OK").append("\r\n");
        head.append("Content-Type: ").append(it.type == null || it.type.isEmpty() ? "video/mp4" : it.type).append("\r\n");
        if (len >= 0) head.append("Content-Length: ").append(len).append("\r\n");
        if (partial) head.append("Content-Range: bytes ").append(start).append('-').append(end).append('/').append(total).append("\r\n");
        head.append("Accept-Ranges: bytes\r\n");
        head.append("Access-Control-Allow-Origin: *\r\n");
        head.append("Connection: close\r\n\r\n");
        out.write(head.toString().getBytes("UTF-8"));
        if ("HEAD".equals(method)) { out.flush(); return; }

        InputStream in = null;
        long skip = start;
        if (byPath) {
            try { in = new FileInputStream(it.path); } catch (Exception e) { Log.w(TAG, "open path: " + e.getMessage()); }
        }
        try {
            if (in != null) throw new IllegalStateException("path");
            AssetFileDescriptor afd = app.getContentResolver().openAssetFileDescriptor(uri, "r");
            if (afd != null) {
                long base = afd.getStartOffset();
                FileInputStream fis = new FileInputStream(afd.getFileDescriptor());
                long target = base + start;
                try {
                    fis.getChannel().position(target);
                    skip = 0;                     // already positioned: do not skip twice
                } catch (Exception e) {
                    skip = target;
                }
                in = fis;
                if (afd.getDeclaredLength() > 0 && total <= 0) len = afd.getDeclaredLength() - start;
            } else {
                in = app.getContentResolver().openInputStream(uri);
            }
        } catch (IllegalStateException pathAlreadyOpen) {
            // file opened by path above
        } catch (Exception e) {
            Log.w(TAG, "open: " + e.getMessage());
        }
        if (in == null) return;

        try {
            if (skip > 0) {
                long left = skip;
                while (left > 0) {
                    long s = in.skip(left);
                    if (s <= 0) break;
                    left -= s;
                }
            }
            byte[] buf = new byte[128 * 1024];
            long remaining = len;
            while (remaining != 0) {
                int want = (int) Math.min(buf.length, remaining < 0 ? buf.length : remaining);
                int r = in.read(buf, 0, want);
                if (r < 0) break;
                out.write(buf, 0, r);
                if (remaining > 0) remaining -= r;
            }
            out.flush();
        } catch (IOException ignored) {
            // receiver stopped / seeked elsewhere
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
    }

    /** Pull an online link through the sender so the receivers need no internet. */
    private void sendRemote(OutputStream out, Item it, String range, String method) throws IOException {
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(it.remote).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) watchz");
            if (range != null) c.setRequestProperty("Range", range);
            int code = c.getResponseCode();
            if (code != 200 && code != 206) {
                sendText(out, 404, "{\"error\":\"source " + code + "\"}", method);
                return;
            }
            String ct = c.getContentType();
            long len = -1;
            try { len = c.getContentLengthLong(); } catch (Throwable ignored) { }
            StringBuilder head = new StringBuilder();
            head.append("HTTP/1.1 ").append(code == 206 ? "206 Partial Content" : "200 OK").append("\r\n");
            head.append("Content-Type: ").append(ct == null || ct.isEmpty() ? "video/mp4" : ct).append("\r\n");
            if (len >= 0) head.append("Content-Length: ").append(len).append("\r\n");
            String cr = c.getHeaderField("Content-Range");
            if (cr != null) head.append("Content-Range: ").append(cr).append("\r\n");
            head.append("Accept-Ranges: bytes\r\n");
            head.append("Access-Control-Allow-Origin: *\r\n");
            head.append("Connection: close\r\n\r\n");
            out.write(head.toString().getBytes("UTF-8"));
            if ("HEAD".equals(method)) { out.flush(); return; }
            InputStream in = c.getInputStream();
            byte[] buf = new byte[128 * 1024];
            int r;
            try {
                while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                out.flush();
            } catch (IOException ignored) {
            } finally {
                try { in.close(); } catch (Exception ignored) { }
            }
        } catch (Throwable t) {
            Log.w(TAG, "remote: " + t.getClass().getSimpleName() + " " + t.getMessage());
            try { sendText(out, 404, "{\"error\":\"source\"}", method); } catch (Exception ignored) { }
        } finally {
            if (c != null) { try { c.disconnect(); } catch (Exception ignored) { } }
        }
    }

    private long querySize(Uri uri) {
        Cursor c = null;
        try {
            c = app.getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null);
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getLong(0);
        } catch (Exception ignored) {
        } finally { if (c != null) c.close(); }
        try {
            AssetFileDescriptor afd = app.getContentResolver().openAssetFileDescriptor(uri, "r");
            if (afd != null) {
                long l = afd.getLength();
                afd.close();
                if (l > 0) return l;
            }
        } catch (Exception ignored) { }
        return 0;
    }

    private static String readHead(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int prev3 = -1, prev2 = -1, prev1 = -1;
        while (buf.size() < 16384) {
            int b = in.read();
            if (b < 0) break;
            buf.write(b);
            if (prev3 == '\r' && prev2 == '\n' && prev1 == '\r' && b == '\n') break;
            prev3 = prev2; prev2 = prev1; prev1 = b;
        }
        if (buf.size() == 0) return null;
        return buf.toString("ISO-8859-1");
    }

    private static Map<String, String> parseQuery(String q) {
        Map<String, String> m = new LinkedHashMap<>();
        if (q == null || q.isEmpty()) return m;
        for (String part : q.split("&")) {
            int eq = part.indexOf('=');
            if (eq < 0) m.put(part, "");
            else m.put(part.substring(0, eq), part.substring(eq + 1));
        }
        return m;
    }

    /** Every local IPv4 the receivers might reach us on, most likely first. */
    public static List<String> localIpv4() {
        List<String> out = new ArrayList<>();
        List<String> others = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String n = ni.getName().toLowerCase(Locale.US);
                for (InetAddress ia : Collections.list(ni.getInetAddresses())) {
                    if (!(ia instanceof Inet4Address) || ia.isLoopbackAddress()) continue;
                    String ip = ia.getHostAddress();
                    if (ip == null || ip.startsWith("169.254.")) continue;
                    if (n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan")
                            || n.startsWith("p2p") || n.startsWith("eth")) out.add(ip);
                    else others.add(ip);
                }
            }
        } catch (Exception ignored) { }
        out.addAll(others);
        // hotspot gateways first: 192.168.43.x is the classic Android AP range
        Collections.sort(out, (a, b) -> Integer.compare(score(b), score(a)));
        return out;
    }

    private static int score(String ip) {
        if (ip.startsWith("192.168.43.")) return 100;
        if (ip.startsWith("192.168.49.")) return 90;
        if (ip.startsWith("192.168.232.")) return 80;
        if (ip.startsWith("192.168.")) return 60;
        if (ip.startsWith("10.")) return 40;
        if (ip.startsWith("172.")) return 30;
        return 0;
    }
}
