/*
 * watchz - ScreenShareService.java
 *
 * Foreground service that does the actual sharing. Takes the MediaProjection permission,
 * captures the screen into an H.264 encoder, sends the frames through ScreenServer, and
 * captures the app audio (Android 10+) plus the microphone for talk-back.
 */
package com.wotchz.app;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.media.Image;
import android.media.ImageReader;
import android.content.ContentValues;
import android.net.Uri;
import android.provider.MediaStore;
import java.io.OutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.Surface;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

/** Foreground service: screen capture (MediaProjection) -> H.264 -> ScreenServer, plus app audio. */
public class ScreenShareService extends Service {
    private static final String TAG = "wotchz-share";
    public static final String ACTION_START = "com.wotchz.app.SHARE_START";
    public static final String ACTION_STOP = "com.wotchz.app.SHARE_STOP";
    public static final String ACTION_MIC = "com.wotchz.app.SHARE_MIC";
    private static final String CHANNEL = "wotchz_share";
    private static final int NOTIF_ID = 4417;

    public static volatile boolean live = false;
    public static volatile String info = "off";
    public static volatile String capInfo = "none yet";
    public static volatile String audioInfo = "off";
    public static volatile String error = "";

    private MediaProjection projection;
    private VirtualDisplay vd;
    private HandlerThread ht;
    private Handler handler;
    private DisplayManager dm;
    private DisplayManager.DisplayListener dl;
    private ScreenEncoder enc;
    public static volatile Runnable dumpHook;
    private volatile boolean startingShare = false;
    private final Runnable rotateRun = new Runnable() { @Override public void run() { onRotate(); } };
    private final Runnable settleDump = new Runnable() { @Override public void run() { dumpFrame(); } };
    private final Runnable rotateLate = new Runnable() { @Override public void run() { onRotate(); } };
    private void scheduleRotate(boolean late) {
        Handler h = handler;
        if (h == null) return;
        h.removeCallbacks(rotateRun);
        h.postDelayed(rotateRun, 350);
        if (late) { h.removeCallbacks(rotateLate); h.postDelayed(rotateLate, 1500); }
    }
    private int curW, curH, dpi;
    /** Size of the captured region reported by Android 14+ (0 = unknown, use the display size). */
    private volatile int capW = 0, capH = 0;
    private AudioRecord audioRec;
    private volatile boolean audioRun;
    private boolean voiceOn = false;
    private boolean stopping = false;
    private long startedAt;

    @Nullable @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(a)) { shutdown("stop"); return START_NOT_STICKY; }
        if (ACTION_MIC.equals(a)) {
            if (voiceOn) VoiceChat.toggleOpenMic();
            notifyNow();
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(a) && !live && !startingShare) {
            startingShare = true;
            beginShare(intent);
        }
        return START_NOT_STICKY;
    }

    private boolean hasMic() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void beginShare(Intent intent) {
        error = "";
        stopping = false;
        startedAt = System.currentTimeMillis();
        try {
            ensureChannel();
            boolean mic = hasMic();
            Notification n = buildNotification();
            if (Build.VERSION.SDK_INT >= 29) {
                int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
                if (mic && Build.VERSION.SDK_INT >= 30) type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
                startForeground(NOTIF_ID, n, type);
            } else {
                startForeground(NOTIF_ID, n);
            }
            int rc = intent.getIntExtra("rc", 0);
            Intent data = intent.getParcelableExtra("data");
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection = mpm.getMediaProjection(rc, data);
            if (projection == null) throw new IllegalStateException("projection null");
            ht = new HandlerThread("wotchz-share");
            ht.start();
            handler = new Handler(ht.getLooper());
            projection.registerCallback(new MediaProjection.Callback() {
                /** Android 14+: the shared app went out of view (single-app capture). The picture freezes until it returns. */
                @Override public void onCapturedContentVisibilityChanged(boolean isVisible) {
                    ScreenServer ss0 = ScreenServer.instance;
                    if (!live) return;
                    info = isVisible ? "live " + curW + "x" + curH : "shared app not visible (capture paused by Android)";
                    if (ss0 != null) ss0.setStatus(isVisible ? "live" : "hidden");
                    if (isVisible) requestKey();
                }
                /** Android 14+: the size of the captured region (single app or screen) changed, e.g. a video went fullscreen. */
                @Override public void onCapturedContentResize(int width, int height) {
                    if (width <= 0 || height <= 0) return;
                    capW = width; capH = height;
                    capInfo = "region " + width + "x" + height + " -> stream " + curW + "x" + curH;
                    info = "captured region " + width + "x" + height;
                    onRotate();
                }
                @Override public void onStop() {
                    info = "projection stopped by system/user";
                    shutdown("projection-stop");
                }
            }, handler);

            dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
            int[] sz = computeSize();
            curW = sz[0]; curH = sz[1]; dpi = sz[2];
            ScreenEncoder.resetCounters();
            enc = startEncoder(curW, curH);
            enc.activate();
            vd = projection.createVirtualDisplay("watchz", curW, curH, dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, enc.surface, null, handler);
            if (vd == null) throw new IllegalStateException("virtual display null");
            ScreenServer.keyRequester = new Runnable() {
                @Override public void run() { requestKey(); }
            };
            dl = new DisplayManager.DisplayListener() {
                @Override public void onDisplayAdded(int id) { }
                @Override public void onDisplayRemoved(int id) { }
                @Override public void onDisplayChanged(int id) { if (id == Display.DEFAULT_DISPLAY) scheduleRotate(true); }
            };
            dm.registerDisplayListener(dl, handler);
            live = true;
            startingShare = false;
            scheduleRotate(false);
            dumpHook = new Runnable() { @Override public void run() {
                capInfo = "dump scheduled in 8 s: switch to the shared app now";
                if (handler != null) handler.postDelayed(new Runnable() { @Override public void run() { dumpFrame(); } }, 8000);
            } };
            handler.postDelayed(new Runnable() { @Override public void run() { dumpFrame(); } }, 15000);
            handler.postDelayed(new Runnable() { @Override public void run() { dumpFrame(); } }, 3000);
            info = "live " + curW + "x" + curH;
            ScreenServer ss = ScreenServer.instance;
            if (ss != null) ss.setStatus("live");
            startAudioCapture();
            startVoice(mic);
            notifyNow();
        } catch (Throwable t) {
            Log.w(TAG, "begin: " + t);
            error = t.getClass().getSimpleName() + ": " + t.getMessage();
            info = "failed";
            startingShare = false;
            shutdown("error");
        }
    }

    // ------------------------------------------------------------ size + encoder

    private int[] computeSize() {
        Display d = dm.getDisplay(Display.DEFAULT_DISPLAY);
        DisplayMetrics m = new DisplayMetrics();
        d.getRealMetrics(m);
        int w = m.widthPixels, h = m.heightPixels;
        boolean region = capW > 0 && capH > 0;
        if (region) {
            // only trust the region size when its orientation agrees with the display; a stale, rotated region size
            // (seen right after rotation or a fullscreen video) would otherwise build a wrongly rotated stream
            boolean dispLand = w > h, regLand = capW > capH;
            if (dispLand == regLand) { w = capW; h = capH; }
        }
        float scale = Math.min(1f, (region ? 1920f : 1280f) / Math.max(w, h));
        int ow = Math.max(160, Math.round(w * scale / 16f) * 16);
        int oh = Math.max(160, Math.round(h * scale / 16f) * 16);
        int dp = region ? Math.max(120, Math.round(m.densityDpi * Math.max(0.75f, scale))) : m.densityDpi;
        return new int[]{ow, oh, dp};
    }

    private ScreenEncoder startEncoder(int w, int h) throws Exception {
        ScreenEncoder e = new ScreenEncoder(w, h);
        e.start();
        return e;
    }

    private void stopEncoder(ScreenEncoder e) {
        if (e != null) e.stop();
    }

    private volatile long lastKeyAt = 0;
    private void requestKey() {
        ScreenEncoder e = enc;
        if (e == null) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastKeyAt < 350) return;          // several receivers asking at once make one key frame, not a burst
        lastKeyAt = now;
        e.requestKey();
    }

    /** Phone was rotated: new size, new encoder, new config for the receivers. */
    private synchronized void onRotate() {
        ScreenEncoder ne = null;
        int oldW = curW, oldH = curH, oldDpi = dpi;
        try {
            if (stopping || !live || vd == null) return;
            int[] sz = computeSize();
            if (sz[0] == curW && sz[1] == curH && sz[2] == dpi) return;
            ScreenEncoder old = enc;
            ne = startEncoder(sz[0], sz[1]);       // not announced to receivers yet
            vd.resize(sz[0], sz[1], sz[2]);
            vd.setSurface(ne.surface);
            ne.activate();                          // only now: the surface is really in use
            enc = ne;
            curW = sz[0]; curH = sz[1]; dpi = sz[2];
            capInfo = "region " + capW + "x" + capH + " -> stream " + curW + "x" + curH + " dpi " + sz[2];
            stopEncoder(old);
            ne.requestKey();
            handler.postDelayed(new Runnable() { @Override public void run() { requestKey(); } }, 400);
            handler.postDelayed(new Runnable() { @Override public void run() { requestKey(); } }, 1500);
            info = "live " + curW + "x" + curH + " (rotated)";
            handler.removeCallbacks(settleDump);
            handler.postDelayed(settleDump, 3000);   // one frame dump 3 s after the last size change
        } catch (Throwable t) {
            Log.w(TAG, "rotate: " + t);
            if (ne != null && ne != enc) {
                stopEncoder(ne);
                try { vd.resize(oldW, oldH, oldDpi); vd.setSurface(enc.surface); } catch (Throwable ignored) { }
                ScreenEncoder.current = enc;
                try { ScreenServer ss = ScreenServer.instance; if (ss != null) ss.setConfig(enc.w, enc.h, new byte[0], 0); } catch (Throwable ignored) { }
            }
            info = "rotate failed " + t.getClass().getSimpleName();
        }
    }

    // ------------------------------------------------------------ debug: what is really in the virtual display

    /**
     * Debug: briefly points the virtual display at an ImageReader, grabs one frame, saves it as a PNG in
     * Pictures/watchz and measures the box of non-black pixels. The stream blinks for about a second.
     */
    private void dumpFrame() {
        if (!live || vd == null || handler == null) return;
        new Thread(new Runnable() { @Override public void run() { doDump(); } }, "wotchz-dump").start();
    }

    private void doDump() {
        ImageReader r = null;
        ScreenEncoder e0;
        int w, h;
        synchronized (this) {
            if (!live || vd == null) return;
            e0 = enc; w = curW; h = curH;
            if (e0 == null) return;
        }
        try {
            r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
            final CountDownLatch got = new CountDownLatch(1);
            r.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                @Override public void onImageAvailable(ImageReader x) { got.countDown(); }
            }, handler);
            synchronized (this) { if (enc == e0 && vd != null) vd.setSurface(r.getSurface()); else return; }
            got.await(2500, TimeUnit.MILLISECONDS);
            Thread.sleep(400);                       // let a fresh frame replace the first one
            Image im = r.acquireLatestImage();
            String res;
            if (im == null) {
                res = "dump: no frame in 2.5 s";
            } else {
                try { res = analyseAndSave(im, w, h); } finally { im.close(); }
            }
            capInfo = res;
        } catch (Throwable t) {
            capInfo = "dump failed " + t.getClass().getSimpleName() + " " + t.getMessage();
        } finally {
            synchronized (this) {
                try { if (vd != null && enc != null && enc == e0) vd.setSurface(e0.surface); } catch (Throwable ignored) { }
            }
            try { if (r != null) r.close(); } catch (Throwable ignored) { }
            requestKey();
        }
    }

    private String analyseAndSave(Image im, int w, int h) throws Exception {
        Image.Plane pl = im.getPlanes()[0];
        java.nio.ByteBuffer buf = pl.getBuffer();
        int rs = pl.getRowStride(), ps = pl.getPixelStride();
        int iw = im.getWidth(), ih = im.getHeight();
        int x0 = iw, y0 = ih, x1 = -1, y1 = -1;
        int[] px = new int[iw * ih];
        for (int y = 0; y < ih; y++) {
            for (int x = 0; x < iw; x++) {
                int o = y * rs + x * ps;
                int rr = buf.get(o) & 255, gg = buf.get(o + 1) & 255, bb = buf.get(o + 2) & 255, aa = buf.get(o + 3) & 255;
                px[y * iw + x] = (aa << 24) | (rr << 16) | (gg << 8) | bb;
                if (rr + gg + bb > 24) {
                    if (x < x0) x0 = x; if (x > x1) x1 = x;
                    if (y < y0) y0 = y; if (y > y1) y1 = y;
                }
            }
        }
        Bitmap bm = Bitmap.createBitmap(px, iw, ih, Bitmap.Config.ARGB_8888);
        String name = "watchz-frame-" + System.currentTimeMillis() + ".png";
        String where;
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            cv.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/watchz");
            Uri u = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            OutputStream os = getContentResolver().openOutputStream(u);
            bm.compress(Bitmap.CompressFormat.PNG, 100, os);
            os.close();
            where = "Pictures/watchz/" + name;
        } else {
            java.io.File f = new java.io.File(getExternalFilesDir(null), name);
            java.io.FileOutputStream os = new java.io.FileOutputStream(f);
            bm.compress(Bitmap.CompressFormat.PNG, 100, os);
            os.close();
            where = f.getAbsolutePath();
        }
        bm.recycle();
        String box = x1 < 0 ? "ALL BLACK" : ("content box x" + x0 + "-" + x1 + " y" + y0 + "-" + y1);
        return "dump vd " + iw + "x" + ih + " (region " + capW + "x" + capH + ") " + box + " saved " + where;
    }

    // ------------------------------------------------------------ app audio

    private void startAudioCapture() {
        audioInfo = "off";
        if (Build.VERSION.SDK_INT < 29) { audioInfo = "needs Android 10+"; return; }
        if (!hasMic()) { audioInfo = "no RECORD_AUDIO"; return; }
        try {
            AudioPlaybackCaptureConfiguration cfg = new AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build();
            AudioFormat fmt = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(44100)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .build();
            int min = AudioRecord.getMinBufferSize(44100, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            audioRec = new AudioRecord.Builder()
                    .setAudioFormat(fmt)
                    .setAudioPlaybackCaptureConfig(cfg)
                    .setBufferSizeInBytes(Math.max(min, 44100 * 4 / 4))
                    .build();
            if (audioRec.getState() != AudioRecord.STATE_INITIALIZED) {
                audioInfo = "init failed";
                try { audioRec.release(); } catch (Throwable ignored) { }
                audioRec = null;
                return;
            }
            audioRec.startRecording();
            audioRun = true;
            audioInfo = "capturing";
            final AudioRecord rec = audioRec;
            Thread t = new Thread(new Runnable() {
                @Override public void run() {
                    byte[] buf = new byte[4096];
                    long n = 0;
                    while (audioRun) {
                        int r;
                        try { r = rec.read(buf, 0, buf.length); } catch (Throwable e) { break; }
                        if (r <= 0) { try { Thread.sleep(5); } catch (InterruptedException e) { return; } continue; }
                        ScreenServer ss = ScreenServer.instance;
                        if (ss != null) ss.sendAudio(System.nanoTime() / 1000, buf, r);
                        n += r;
                    }
                }
            }, "wotchz-acap");
            t.setDaemon(true);
            t.start();
        } catch (Throwable t) {
            audioInfo = "error " + t.getClass().getSimpleName();
            Log.w(TAG, "audio capture: " + t);
        }
    }

    // ------------------------------------------------------------ voice chat (host side)

    private void startVoice(boolean mic) {
        voiceOn = false;
        if (!mic) return;
        try {
            VoiceChat.setOpenMic(false);
            voiceOn = VoiceChat.startHost();
        } catch (Throwable t) { voiceOn = false; }
    }

    // ------------------------------------------------------------ notification

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "watchz screen share",
                    NotificationManager.IMPORTANCE_LOW);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
    }

    private PendingIntent svc(String action, int code) {
        Intent i = new Intent(this, ScreenShareService.class).setAction(action);
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getService(this, code, i, fl);
    }

    private Notification buildNotification() {
        boolean ar = "ar".equals(MainActivity.lang());
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(ar ? "watchz بيشارك الشاشة" : "watchz is sharing your screen")
                .setContentText(ar ? "دوس على الإيقاف لما تخلص" : "Tap Stop when you are done")
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        if (voiceOn) {
            boolean openMic = VoiceChat.isOpenMic();
            String lbl = openMic ? (ar ? "اكتم المايك" : "Mute mic") : (ar ? "افتح المايك" : "Unmute mic");
            b.addAction(0, lbl, svc(ACTION_MIC, 1));
        }
        b.addAction(0, ar ? "إيقاف" : "Stop", svc(ACTION_STOP, 2));
        return b.build();
    }

    private void notifyNow() {
        try {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIF_ID, buildNotification());
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------ stop

    private synchronized void shutdown(String why) {
        if (stopping) return;
        stopping = true;
        startingShare = false;
        Log.i(TAG, "shutdown " + why);
        live = false;
        audioRun = false;
        try { if (dm != null && dl != null) dm.unregisterDisplayListener(dl); } catch (Throwable ignored) { }
        ScreenServer.keyRequester = null;
        ScreenServer ss = ScreenServer.instance;
        if (ss != null) ss.setStatus("stopped");
        try { if (audioRec != null) { audioRec.stop(); audioRec.release(); } } catch (Throwable ignored) { }
        audioRec = null;
        try { VoiceChat.stop(); } catch (Throwable ignored) { }
        voiceOn = false;
        try { if (vd != null) vd.release(); } catch (Throwable ignored) { }
        vd = null;
        stopEncoder(enc);
        enc = null;
        ScreenEncoder.current = null;
        dumpHook = null;
        try { if (projection != null) projection.stop(); } catch (Throwable ignored) { }
        projection = null;
        try { if (ht != null) ht.quitSafely(); } catch (Throwable ignored) { }
        DndHelper.restore(this);
        if (!"error".equals(why)) info = "stopped (" + why + ")";
        try { stopForeground(true); } catch (Throwable ignored) { }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        shutdown("destroy");
        super.onDestroy();
    }
}
