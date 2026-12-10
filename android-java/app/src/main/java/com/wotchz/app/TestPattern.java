/*
 * watchz - TestPattern.java
 *
 * Draws a moving test pattern. It is a diagnostic: it proves the pipeline works
 * without needing the screen capture.
 */
package com.wotchz.app;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

/**
 * Draws a test picture straight into the encoder, with no screen capture involved.
 * It cycles through the sizes that matter (1920x864, 576x1280, 1280x720) every 8 s, building a new encoder each
 * time like a real rotation. The picture is a full-frame grid with a thick border and four labelled corners.
 * If receivers show it edge to edge, encoder + network + decoder + sizing are fine and a small picture means capture.
 */
public class TestPattern {
    private static volatile boolean running = false;
    private static ScreenEncoder enc;
    private static Thread thread;
    public static volatile long drawn = 0;
    public static volatile String note = "off";
    private static final int[][] SIZES = {{1920, 864}, {576, 1280}, {1280, 720}};

    public static boolean isRunning() { return running; }

    public static synchronized void start() {
        stop();
        ScreenEncoder.resetCounters();
        drawn = 0;
        running = true;
        note = "running";
        ScreenServer.keyRequester = new Runnable() {
            @Override public void run() { ScreenEncoder e = enc; if (e != null) e.requestKey(); }
        };
        thread = new Thread(new Runnable() {
            @Override public void run() { loop(); }
        }, "wotchz-testpat");
        thread.setDaemon(true);
        thread.start();
    }

    private static void loop() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        long n = 0;
        int si = 0;
        while (running) {
            int w = SIZES[si % SIZES.length][0], h = SIZES[si % SIZES.length][1];
            si++;
            ScreenEncoder e;
            try {
                e = new ScreenEncoder(w, h);
                e.start();
                e.activate();
                ScreenEncoder old = enc;
                enc = e;
                if (old != null) old.stop();
                ScreenServer ss = ScreenServer.instance;
                if (ss != null) ss.setStatus("live");
            } catch (Throwable t) {
                note = "encoder failed " + t.getClass().getSimpleName() + " " + t.getMessage();
                running = false;
                return;
            }
            long end = System.currentTimeMillis() + 8000;
            while (running && System.currentTimeMillis() < end) {
                try {
                    Canvas c = e.surface.lockCanvas(null);
                    draw(c, p, w, h, n);
                    e.surface.unlockCanvasAndPost(c);
                    n++;
                    drawn = n;
                } catch (Throwable t) {
                    note = "draw " + t.getClass().getSimpleName() + " " + t.getMessage();
                    running = false;
                    return;
                }
                try { Thread.sleep(40); } catch (InterruptedException ex) { return; }
            }
        }
    }

    private static void draw(Canvas c, Paint p, int w, int h, long n) {
        c.drawColor(Color.rgb(20, 24, 60));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2);
        p.setColor(Color.argb(160, 255, 255, 255));
        int step = Math.max(40, Math.min(w, h) / 8);
        for (int x = 0; x <= w; x += step) c.drawLine(x, 0, x, h, p);
        for (int y = 0; y <= h; y += step) c.drawLine(0, y, w, y, p);
        int t = Math.max(8, Math.min(w, h) / 40);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.RED);   c.drawRect(0, 0, t, h, p);          // left edge
        p.setColor(Color.GREEN); c.drawRect(w - t, 0, w, h, p);      // right edge
        p.setColor(Color.YELLOW);c.drawRect(0, 0, w, t, p);          // top edge
        p.setColor(Color.CYAN);  c.drawRect(0, h - t, w, h, p);      // bottom edge
        float ts = Math.max(28, Math.min(w, h) / 12f);
        p.setTextSize(ts);
        p.setColor(Color.WHITE);
        c.drawText("TL", t * 2, t * 2 + ts, p);
        c.drawText("TR", w - t * 2 - ts * 1.4f, t * 2 + ts, p);
        c.drawText("BL", t * 2, h - t * 2 - 8, p);
        c.drawText("BR", w - t * 2 - ts * 1.4f, h - t * 2 - 8, p);
        c.drawText(w + "x" + h + "  #" + n, w / 8f, h / 2f, p);
        float x = (n * 12) % w;
        p.setColor(Color.MAGENTA);
        c.drawRect(x, h * 0.6f, x + t * 3, h * 0.6f + t * 3, p);
    }

    public static synchronized void stop() {
        running = false;
        try { if (thread != null) thread.join(500); } catch (Throwable ignored) { }
        thread = null;
        if (enc != null) { enc.stop(); enc = null; }
        ScreenServer.keyRequester = null;
        note = "off";
    }
}
