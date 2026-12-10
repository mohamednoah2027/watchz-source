/*
 * watchz - ScreenViewActivity.java
 *
 * The receiver screen (the guest). Connects to the host, decodes the H.264 and draws it.
 * It is watch-only: the guest cannot touch the host's phone. It also runs the voice channel.
 */
package com.wotchz.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.DataInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;

/** Receiver: shows the sender's screen. No control over the sender, only voice chat. */
public class ScreenViewActivity extends Activity {
    public static final String EX_HOST = "host", EX_PORT = "port", EX_VPORT = "vport", EX_TOKEN = "token";
    private static final int REQ_MIC = 77;

    public static volatile String lastInfo = "-";
    public static volatile boolean alive = false;

    /** Saved so the receiver can rejoin without a new QR scan. */
    static void saveSession(android.content.Context c, String host, int port, int vport, String token) {
        c.getSharedPreferences("wz_session", 0).edit().putString("host", host).putInt("port", port)
                .putInt("vport", vport).putString("token", token).putLong("at", System.currentTimeMillis()).apply();
    }
    static void clearSession(android.content.Context c) { c.getSharedPreferences("wz_session", 0).edit().clear().apply(); }
    /** Intent to rejoin the last stream, or null if none saved (or older than 8 hours). */
    static android.content.Intent savedIntent(android.content.Context c) {
        android.content.SharedPreferences sp = c.getSharedPreferences("wz_session", 0);
        String host = sp.getString("host", null), tok = sp.getString("token", null);
        if (host == null || tok == null || System.currentTimeMillis() - sp.getLong("at", 0) > 8L * 3600 * 1000) return null;
        android.content.Intent i = new android.content.Intent(c, ScreenViewActivity.class);
        i.putExtra(EX_HOST, host).putExtra(EX_PORT, sp.getInt("port", 0)).putExtra(EX_VPORT, sp.getInt("vport", 0)).putExtra(EX_TOKEN, tok);
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        return i;
    }
    private boolean pip = false;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private SurfaceView sv;
    private TextView status, tMic, tPtt, tDnd;
    private LinearLayout bar;
    private volatile Surface surface;
    private volatile boolean closing = false;
    private Thread netThread, audioThread;
    private volatile Socket sock;
    private final ArrayBlockingQueue<byte[]> audioQ = new ArrayBlockingQueue<>(8);
    private AudioTrack track;

    private volatile MediaCodec dec;
    private Thread decOut;
    private volatile boolean needKey = true;
    private byte[] cfgBytes;
    private volatile int vw = 0, vh = 0;
    private boolean voiceStarted = false;
    private long frames = 0;
    private volatile boolean gotFrame = false;
    private volatile String sState = "connecting";
    private volatile long pkCfg, pkKey, pkDelta, pkAud, inCount, outCount, bytesIn;
    private volatile String lastErr = "-", outFmt = "-";
    private TextView dbg;
    private volatile OutputStream sockOut;

    /** Ask the sender for a fresh key frame (after a decoder restart). */
    private volatile long lastAskKey = 0;
    private void askKey() {
        final OutputStream o = sockOut;
        if (o == null) return;
        long nowK = System.currentTimeMillis();
        if (nowK - lastAskKey < 300) return;        // a burst of drops must not become a burst of key frames
        lastAskKey = nowK;
        new Thread(new Runnable() { @Override public void run() {
            try { synchronized (o) { o.write('K'); o.flush(); } } catch (Throwable ignored) { }
        } }, "wotchz-keyreq").start();
    }

    private boolean ar() { return "ar".equals(MainActivity.lang()); }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        alive = true;
        try {
            saveSession(this, getIntent().getStringExtra(EX_HOST), getIntent().getIntExtra(EX_PORT, 0),
                    getIntent().getIntExtra(EX_VPORT, 0), getIntent().getStringExtra(EX_TOKEN));
            Intent ks = new Intent(this, ViewerKeepAlive.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(ks); else startService(ks);
        } catch (Throwable ignored) { }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        sv = new SurfaceView(this);
        root.addView(sv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol || b - t != ob - ot) root.post(new Runnable() { @Override public void run() { fit(); } });
            }
        });
        sv.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override public void surfaceCreated(SurfaceHolder h) {
                surface = h.getSurface();
                synchronized (ScreenViewActivity.this) {
                    if (cfgBytes != null) startDecoder(cfgBytes);
                }
            }
            @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }
            @Override public void surfaceDestroyed(SurfaceHolder h) {
                surface = null;
                synchronized (ScreenViewActivity.this) { stopDecoder(); }
            }
        });
        sv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showBar(); }
        });

        status = new TextView(this);
        status.setTextColor(0xFFE6ECFF);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(24), dp(12), dp(24), dp(12));
        status.setBackgroundColor(0x99050816);
        root.addView(status, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        dbg = new TextView(this);
        dbg.setTextColor(0xFF9FFFB0);
        dbg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        dbg.setTypeface(Typeface.MONOSPACE);
        dbg.setBackgroundColor(0x99000000);
        dbg.setPadding(dp(6), dp(30), dp(6), dp(4));
        root.addView(dbg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        ui.post(dbgTick);

        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        tDnd = chip("\uD83D\uDD15");
        tMic = chip("\uD83C\uDFA4");
        tPtt = chip(ar() ? "اضغط وتكلم" : "Hold to talk");
        TextView tX = chip("\u2715");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(52));
        lp.setMargins(dp(5), 0, dp(5), 0);
        bar.addView(tDnd, lp);
        bar.addView(tMic, lp);
        bar.addView(tPtt, lp);
        bar.addView(tX, lp);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bp.bottomMargin = dp(22);
        root.addView(bar, bp);
        setContentView(root);
        immersive();

        tX.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askLeave(); }
        });
        tDnd.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String s = DndHelper.toggle(ScreenViewActivity.this);
                flash("noaccess".equals(s) ? (ar() ? "اسمح لـ watchz في إعدادات عدم الإزعاج ثم ارجع" : "Allow watchz in the Do Not Disturb settings, then come back")
                        : "on".equals(s) ? (ar() ? "عدم الإزعاج شغال" : "Do Not Disturb on") : (ar() ? "عدم الإزعاج مقفول" : "Do Not Disturb off"));
                paint();
            }
        });
        tMic.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!VoiceChat.isRunning()) { flash(ar() ? "الفويس مش متاح في الجلسة دي" : "Voice isn't available here"); return; }
                boolean on = VoiceChat.toggleOpenMic();
                flash(on ? (ar() ? "المايك مفتوح" : "Mic is open") : (ar() ? "المايك مكتوم" : "Mic muted"));
                paint();
            }
        });
        tPtt.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    if (!VoiceChat.isRunning()) { flash(ar() ? "الفويس مش متاح في الجلسة دي" : "Voice isn't available here"); return true; }
                    VoiceChat.setTalking(true); paint(); return true;
                }
                if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    VoiceChat.setTalking(false); paint(); return true;
                }
                return false;
            }
        });
        paint();
        setStatus(ar() ? "بنوصل بالمرسل…" : "Connecting…");
        showBar();

        startAudioThread();
        startNet();
        askMic();
    }

    private final Runnable dbgTick = new Runnable() {
        @Override public void run() {
            if (closing) return;
            boolean show = !pip && (!gotFrame || (bar != null && bar.getVisibility() == View.VISIBLE));
            dbg.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) {
                dbg.setText("net: " + lastInfo + "\nst=" + sState + " surf=" + (surface != null) + " dec=" + (dec != null)
                        + " " + vw + "x" + vh
                        + "\ncfg=" + pkCfg + " key=" + pkKey + " delta=" + pkDelta + " aud=" + pkAud + " kB=" + (bytesIn / 1024)
                        + "\nin=" + inCount + " out=" + outCount + " needKey=" + needKey
                        + "\nout fmt: " + outFmt + "\nerr: " + lastErr);
            }
            watchdog();
            voiceWatch();
            ui.postDelayed(this, 500);
        }
    };

    private long wdIn = -1, wdOut = -1, wdAt = 0;
    /** Decoder fed but showing nothing for 3 s: rebuild it and wait for the next key frame. */
    private void watchdog() {
        long now = System.currentTimeMillis();
        if (outCount != wdOut || inCount - wdIn < 20) {
            wdIn = inCount; wdOut = outCount; wdAt = now; return;
        }
        if (now - wdAt > 3000) {
            wdAt = now; wdIn = inCount;
            synchronized (this) {
                byte[] c = cfgBytes;
                stopDecoder();
                if (surface != null && c != null) startDecoder(c);
            }
            lastErr = "decoder restarted (stalled)";
        }
    }

    private TextView chip(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setTextColor(0xFFFFFFFF);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(16), 0, dp(16), 0);
        return v;
    }

    private void paint() {
        boolean run = VoiceChat.isRunning();
        boolean open = VoiceChat.isOpenMic();
        boolean ptt = VoiceChat.talkingNow() && !open;
        tMic.setText(open ? "\uD83C\uDFA4" : "\uD83D\uDD07");
        bg(tMic, open ? 0xCC1FBF7A : 0xAA2B3560);
        bg(tPtt, ptt ? 0xCCFF4D7A : 0xAA2B3560);
        tPtt.setAlpha(run ? 1f : 0.5f);
        tMic.setAlpha(run ? 1f : 0.5f);
        bg(tDnd, DndHelper.isOn(this) ? 0xCC6C4DFF : 0xAA2B3560);
    }

    private void bg(View v, int c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c);
        g.setCornerRadius(dp(26));
        v.setBackground(g);
    }

    private final Runnable hideBar = new Runnable() {
        @Override public void run() { bar.setVisibility(View.GONE); }
    };
    private void showBar() {
        bar.setVisibility(View.VISIBLE);
        paint();
        ui.removeCallbacks(hideBar);
        ui.postDelayed(hideBar, 6000);
    }

    private void flash(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void setStatus(final String s) {
        ui.post(new Runnable() {
            @Override public void run() {
                if (s == null || s.isEmpty()) status.setVisibility(View.GONE);
                else { status.setText(s); status.setVisibility(View.VISIBLE); }
            }
        });
    }

    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) immersive();
    }

    // ------------------------------------------------------------ voice

    private void askMic() {
        try {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                return;
            }
        } catch (Throwable ignored) { }
        startVoice();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (code == REQ_MIC) startVoice();
    }

    private volatile boolean voiceBusy = false;
    private long voiceRetryAt = 0;

    /** Voice link dropped (Wi-Fi blip, sender restarted voice): reconnect quietly every 6 s. */
    private void voiceWatch() {
        if (!voiceStarted || closing || voiceBusy) return;
        if (VoiceChat.isRunning() && !"lost".equals(VoiceChat.state())) return;
        long now = System.currentTimeMillis();
        if (now - voiceRetryAt < 6000) return;
        voiceRetryAt = now;
        voiceStarted = false;
        startVoice();
    }

    private void startVoice() {
        if (voiceStarted || voiceBusy) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        voiceBusy = true;
        final String h = getIntent().getStringExtra(EX_HOST);
        final int vp = getIntent().getIntExtra(EX_VPORT, 0);
        final String tok = getIntent().getStringExtra(EX_TOKEN);
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    VoiceChat.setOpenMic(false);
                    voiceStarted = VoiceChat.startGuest(h, vp, tok);
                } catch (Throwable t) { voiceStarted = false; }
                voiceBusy = false;
                ui.post(new Runnable() { @Override public void run() {
                    paint();
                    try {
                        Intent ks = new Intent(ScreenViewActivity.this, ViewerKeepAlive.class);
                        if (Build.VERSION.SDK_INT >= 26) startForegroundService(ks); else startService(ks);
                    } catch (Throwable ignored) { }
                } });
            }
        }, "wotchz-vstart").start();
    }

    // ------------------------------------------------------------ network

    private void startNet() {
        final String host = getIntent().getStringExtra(EX_HOST);
        final int port = getIntent().getIntExtra(EX_PORT, 0);
        final String tok = getIntent().getStringExtra(EX_TOKEN);
        netThread = new Thread(new Runnable() {
            @Override public void run() {
                int fails = 0;
                while (!closing) {
                    try {
                        Socket s = new Socket();
                        sock = s;
                        s.setTcpNoDelay(true);
                        s.setReceiveBufferSize(512 * 1024);
                        s.connect(new InetSocketAddress(host, port), 4000);
                        OutputStream o = s.getOutputStream();
                        o.write(("WZSCR1 " + tok + "\n").getBytes(StandardCharsets.UTF_8));
                        o.flush();
                        InputStream raw = s.getInputStream();
                        DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(raw, 64 * 1024));
                        StringBuilder sb = new StringBuilder();
                        int ch;
                        while ((ch = in.read()) >= 0 && ch != '\n' && sb.length() < 20) sb.append((char) ch);
                        if (!sb.toString().trim().equals("OK")) throw new java.io.IOException("bad hello");
                        fails = 0;
                        sockOut = o;
                        lastInfo = "connected " + host + ":" + port;
                        readLoop(in);
                    } catch (Throwable t) {
                        fails++;
                        lastInfo = "net " + t.getClass().getSimpleName() + " x" + fails;
                    }
                    sockOut = null;
                    try { if (sock != null) sock.close(); } catch (Throwable ignored) { }
                    if (closing) break;
                    if (fails >= 15) {
                        ui.post(new Runnable() { @Override public void run() {
                            flash(ar() ? "الجلسة انتهت، امسح الكود تاني" : "Session ended. Scan the code again.");
                            leave();
                        } });
                        break;
                    }
                    if (!"stopped".equals(sState)) {
                        setStatus(ar() ? "الاتصال انقطع، بنحاول تاني…" : "Connection lost, retrying…");
                    }
                    try { Thread.sleep(1200); } catch (InterruptedException e) { return; }
                }
            }
        }, "wotchz-scr-net");
        netThread.setDaemon(true);
        netThread.start();
    }

    private void readLoop(DataInputStream in) throws Exception {
        byte[] buf = new byte[256 * 1024];
        while (!closing) {
            int type = in.readUnsignedByte();
            in.readLong();
            int len = in.readInt();
            bytesIn += len + 13;
            if (len < 0 || len > 8 * 1024 * 1024) throw new java.io.IOException("bad len " + len);
            if (buf.length < len) buf = new byte[len];
            in.readFully(buf, 0, len);
            switch (type) {
                case ScreenServer.T_PING:
                    break;
                case ScreenServer.T_STATUS: {
                    String s = new String(buf, 0, len, StandardCharsets.UTF_8);
                    sState = s;
                    lastInfo = "status " + s;
                    if ("live".equals(s)) { if (!gotFrame) setStatus(ar() ? "بنستنى أول صورة…" : "Waiting for the first picture…"); else setStatus(""); }
                    else if ("hidden".equals(s)) { setStatus(ar() ? "المرسل خرج من التطبيق اللي بيشاركه. الصورة هتفضل واقفة لحد ما يرجعله." : "The sender left the app being shared. The picture stays frozen until they return."); }
                    else if ("idle".equals(s)) { gotFrame = false; setStatus(ar() ? "المرسل لسه ما بدأش مشاركة الشاشة. استنى…" : "The sender hasn't started sharing yet. Waiting…"); }
                    else if ("stopped".equals(s)) { gotFrame = false; clearSession(ScreenViewActivity.this); setStatus(ar() ? "المرسل وقّف المشاركة" : "The sender stopped sharing"); }
                    break;
                }
                case ScreenServer.T_CONFIG: {
                    pkCfg++;
                    byte[] c = new byte[len];
                    System.arraycopy(buf, 0, c, 0, len);
                    synchronized (this) {
                        byte[] old = cfgBytes;
                        boolean sameSize = old != null && old.length >= 8 && c.length >= 8
                                && ByteBuffer.wrap(old).getLong() == ByteBuffer.wrap(c).getLong();
                        cfgBytes = c;
                        if (c.length >= 8) {
                            final int cw = ByteBuffer.wrap(c).getInt();
                            final int ch = ByteBuffer.wrap(c).getInt(4);
                            if (cw > 0 && ch > 0) {
                                final boolean land = cw > ch;
                                ui.post(new Runnable() { @Override public void run() {
                                    try {
                                        int target = land
                                                ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                                : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT;
                                        if (getRequestedOrientation() != target) {
                                            setRequestedOrientation(target);
                                        }
                                    } catch (Throwable ignored) { }
                                    fit();
                                } });
                            }
                        }
                        if (dec != null && sameSize) {
                            if (c.length > 8) queueConfig(dec, c);
                        } else {
                            stopDecoder();
                            if (surface != null) startDecoder(c);
                        }
                    }
                    break;
                }
                case ScreenServer.T_KEY:
                case ScreenServer.T_DELTA: {
                    boolean key = type == ScreenServer.T_KEY;
                    if (key) pkKey++; else pkDelta++;
                    if (needKey && !key) break;
                    feed(buf, len, key);
                    break;
                }
                case ScreenServer.T_AUDIO: {
                    pkAud++;
                    byte[] a = new byte[len];
                    System.arraycopy(buf, 0, a, 0, len);
                    if (!audioQ.offer(a)) { audioQ.poll(); audioQ.offer(a); }
                    break;
                }
                default: break;
            }
        }
    }

    // ------------------------------------------------------------ decoder

    private synchronized void startDecoder(byte[] cfg) {
        try {
            Surface s = surface;
            if (s == null || cfg == null || cfg.length < 8) return;
            ByteBuffer b = ByteBuffer.wrap(cfg);
            final int w = b.getInt(), h = b.getInt();
            MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
            if (Build.VERSION.SDK_INT >= 30) f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, Math.max(1 << 20, w * h));
            final MediaCodec d = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            d.configure(f, s, null, 0);
            d.start();
            dec = d;
            if (cfg.length > 8) queueConfig(d, cfg);
            needKey = true;
            askKey();
            inCount = 0; outCount = 0;
            vw = w; vh = h;
            decOut = new Thread(new Runnable() {
                @Override public void run() { outLoop(d); }
            }, "wotchz-dec-out");
            decOut.setDaemon(true);
            decOut.start();
            ui.post(new Runnable() { @Override public void run() { fit(); } });
            lastInfo = "decoder " + w + "x" + h;
        } catch (Throwable t) {
            lastErr = "decoder " + t.getClass().getSimpleName() + " " + t.getMessage();
            lastInfo = "decoder fail " + t.getClass().getSimpleName() + " " + t.getMessage();
            setStatus((ar() ? "تعذر تشغيل الديكودر " : "Decoder failed ") + t.getClass().getSimpleName());
            dec = null;
        }
    }

    private void queueConfig(MediaCodec d, byte[] cfg) {
        try {
            int i = d.dequeueInputBuffer(100000);
            if (i >= 0) {
                ByteBuffer ib = d.getInputBuffer(i);
                ib.clear();
                ib.put(cfg, 8, cfg.length - 8);
                d.queueInputBuffer(i, 0, cfg.length - 8, 0, MediaCodec.BUFFER_FLAG_CODEC_CONFIG);
            } else lastErr = "no input buffer for config";
        } catch (Throwable t) { lastErr = "config " + t.getClass().getSimpleName(); }
    }

    private synchronized void stopDecoder() {
        MediaCodec d = dec;
        dec = null;
        if (d == null) return;
        try { d.stop(); } catch (Throwable ignored) { }
        try { d.release(); } catch (Throwable ignored) { }
    }

    private void feed(byte[] buf, int len, boolean key) {
        MediaCodec d = dec;
        if (d == null) return;
        try {
            int i = d.dequeueInputBuffer(8000);
            if (i < 0) { needKey = true; askKey(); return; }
            ByteBuffer ib = d.getInputBuffer(i);
            ib.clear();
            if (ib.capacity() < len) { lastErr = "frame " + len + " > input buffer " + ib.capacity(); d.queueInputBuffer(i, 0, 0, 0, 0); needKey = true; return; }
            ib.put(buf, 0, len);
            d.queueInputBuffer(i, 0, len, System.nanoTime() / 1000, key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
            inCount++;
            if (key) needKey = false;
        } catch (Throwable t) {
            lastErr = "feed " + t.getClass().getSimpleName();
            lastInfo = "feed " + t.getClass().getSimpleName();
        }
    }

    private void outLoop(final MediaCodec d) {
        MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
        while (!closing && d == dec) {
            try {
                int i = d.dequeueOutputBuffer(bi, 20000);
                if (d != dec || closing) break;
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    try { outFmt = d.getOutputFormat().toString(); } catch (Throwable ignored) { }
                } else if (i >= 0) {
                    d.releaseOutputBuffer(i, true);
                    frames++;
                    outCount++;
                    if (!gotFrame) {
                        gotFrame = true;
                        setStatus("");
                    }
                }
            } catch (Throwable t) {
                if (d != dec || closing) break;
                lastErr = "out " + t.getClass().getSimpleName();
                ui.post(new Runnable() { @Override public void run() {
                    synchronized (ScreenViewActivity.this) {
                        if (closing || d != dec) return;
                        byte[] c = cfgBytes;
                        stopDecoder();
                        if (surface != null && c != null) startDecoder(c);
                    }
                } });
                break;
            }
        }
    }

    private void fit() {
        if (vw <= 0 || vh <= 0 || root == null || sv == null) return;
        int rw = root.getWidth(), rh = root.getHeight();
        if (rw <= 0 || rh <= 0) return;
        float s = Math.min(rw / (float) vw, rh / (float) vh);
        int tw = Math.max(1, Math.round(vw * s));
        int th = Math.max(1, Math.round(vh * s));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) sv.getLayoutParams();
        if (lp == null) {
            lp = new FrameLayout.LayoutParams(tw, th, Gravity.CENTER);
        } else {
            if (lp.width == tw && lp.height == th && lp.gravity == Gravity.CENTER) return;
            lp.width = tw;
            lp.height = th;
            lp.gravity = Gravity.CENTER;
        }
        sv.setLayoutParams(lp);
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        root.post(new Runnable() { @Override public void run() { fit(); } });
    }

    // ------------------------------------------------------------ app audio

    private void startAudioThread() {
        audioThread = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    int min = AudioTrack.getMinBufferSize(44100, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
                    track = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                            .setAudioFormat(new AudioFormat.Builder()
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(44100)
                                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                            .setBufferSizeInBytes(Math.max(min * 2, 44100 * 4 / 10))
                            .setTransferMode(AudioTrack.MODE_STREAM)
                            .build();
                    track.play();
                    while (!closing) {
                        byte[] a = audioQ.poll(300, java.util.concurrent.TimeUnit.MILLISECONDS);
                        if (a == null) continue;
                        track.write(a, 0, a.length);
                    }
                } catch (Throwable t) {
                    lastInfo = "audio " + t.getClass().getSimpleName();
                } finally {
                    try { if (track != null) { track.stop(); track.release(); } } catch (Throwable ignored) { }
                }
            }
        }, "wotchz-scr-audio");
        audioThread.setDaemon(true);
        audioThread.start();
    }

    @Override
    protected void onDestroy() {
        closing = true;
        alive = false;
        try { stopService(new Intent(this, ViewerKeepAlive.class)); } catch (Throwable ignored) { }
        try { if (sock != null) sock.close(); } catch (Throwable ignored) { }
        synchronized (this) { stopDecoder(); }
        try { VoiceChat.stop(); } catch (Throwable ignored) { }
        DndHelper.restore(this);
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void leave() {
        clearSession(this);
        alive = false;
        finish();
    }

    private void askLeave() {
        String[] items = ar() ? new String[]{"أكمل المشاهدة", "صغّر (البث يفضل شغال)", "اخرج من البث"}
                : new String[]{"Keep watching", "Minimize (stream stays on)", "Leave the stream"};
        new android.app.AlertDialog.Builder(this)
                .setTitle(ar() ? "تخرج من البث؟" : "Leave the stream?")
                .setItems(items, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        if (which == 1) minimize();
                        else if (which == 2) leave();
                    }
                }).show();
    }

    private void minimize() {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                enterPictureInPictureMode(new android.app.PictureInPictureParams.Builder().build());
                return;
            } catch (Throwable ignored) { }
        }
        moveTaskToBack(true);
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (!closing && Build.VERSION.SDK_INT >= 26) {
            try { enterPictureInPictureMode(new android.app.PictureInPictureParams.Builder().build()); } catch (Throwable ignored) { }
        }
    }

    @Override public void onPictureInPictureModeChanged(boolean in, android.content.res.Configuration c) {
        super.onPictureInPictureModeChanged(in, c);
        pip = in;
        if (bar != null) bar.setVisibility(in ? View.GONE : View.VISIBLE);
        if (in) { if (dbg != null) dbg.setVisibility(View.GONE); }
        else showBar();
        root.post(new Runnable() { @Override public void run() { fit(); } });
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); }

    @Override public void onBackPressed() { askLeave(); }
}
