/*
 * watchz - ScreenEncoder.java
 *
 * Wraps MediaCodec (H.264). Gets raw frames, encodes them, and hands the encoded bytes to
 * ScreenServer. Also makes key frames when a new receiver joins or on demand.
 */
package com.wotchz.app;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Bundle;
import android.util.Log;
import android.view.Surface;

import java.nio.ByteBuffer;

/** H.264 surface encoder that feeds ScreenServer. Counters are static so diagnostics can show them. */
public class ScreenEncoder {
    private static final String TAG = "wotchz-enc";
    public static volatile long outFrames, outKeys, outBytes, cfgBuffers;
    public static volatile long lastOutMs = 0;
    public static volatile String note = "-";

    /** Only the newest encoder may feed receivers; an old one (after rotation) must not mix sizes into the stream. */
    public static volatile ScreenEncoder current;
    public MediaCodec codec;
    public Surface surface;
    public final int w, h;
    private Thread thread;
    private volatile boolean run = true;

    public static void resetCounters() {
        outFrames = 0; outKeys = 0; outBytes = 0; cfgBuffers = 0; lastOutMs = 0; note = "-";
    }

    public ScreenEncoder(int w, int h) { this.w = w; this.h = h; }

    public void start() throws Exception {
        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        int br = Math.max(1500000, Math.min(4000000, (int) (w * (long) h * 5 / 2)));   // smaller key-frame bursts
        f.setInteger(MediaFormat.KEY_BIT_RATE, br);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, 30);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        f.setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 250000L);
        try { f.setInteger("latency", 1); } catch (Throwable ignored) { }       // best-effort low-latency hints; unknown keys are ignored
        try { f.setInteger("low-latency", 1); } catch (Throwable ignored) { }
        // every key frame carries SPS/PPS, so a decoder can start from any key frame
        f.setInteger("prepend-sps-pps-to-idr-frames", 1);
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        try {
            MediaCodecInfo.EncoderCapabilities ec = codec.getCodecInfo()
                    .getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).getEncoderCapabilities();
            if (ec.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)) {
                f.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR);
                note = "enc " + codec.getName() + " CBR " + w + "x" + h + " " + br;
            } else if (ec.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)) {
                f.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);
                note = "enc " + codec.getName() + " VBR " + w + "x" + h + " " + br;
            } else {
                note = "enc " + codec.getName() + " default-mode " + w + "x" + h;
            }
        } catch (Throwable t) { note = "enc " + codec.getName() + " " + w + "x" + h; }
        codec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        surface = codec.createInputSurface();
        codec.start();
        thread = new Thread(new Runnable() {
            @Override public void run() { drain(); }
        }, "wotchz-enc");
        thread.setDaemon(true);
        thread.start();
    }

    /** Make this the encoder that feeds receivers and tell them its size. Call only once its surface is in use. */
    public void activate() {
        current = this;
        ScreenServer ss = ScreenServer.instance;
        if (ss != null) ss.setConfig(w, h, new byte[0], 0);
    }

    private void drain() {
        MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
        byte[] tmp = new byte[256 * 1024];
        while (run) {
            int idx;
            try {
                idx = codec.dequeueOutputBuffer(bi, 20000);
            } catch (Throwable t) { note = "dequeue " + t.getClass().getSimpleName(); break; }
            if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { Log.i(TAG, "format changed"); continue; }
            if (idx < 0) continue;
            try {
                ByteBuffer buf = codec.getOutputBuffer(idx);
                ScreenServer ss = ScreenServer.instance;
                if (buf != null && bi.size > 0 && current == this) {
                    if (tmp.length < bi.size) tmp = new byte[bi.size];
                    buf.position(bi.offset);
                    buf.limit(bi.offset + bi.size);
                    buf.get(tmp, 0, bi.size);
                    if ((bi.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        cfgBuffers++;
                        if (ss != null) ss.setConfig(w, h, tmp, bi.size);
                    } else {
                        boolean key = (bi.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                        outFrames++;
                        if (key) outKeys++;
                        outBytes += bi.size;
                        lastOutMs = System.currentTimeMillis();
                        if (ss != null) ss.sendVideo(key, bi.presentationTimeUs, tmp, 0, bi.size);
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "drain: " + t);
                note = "drain " + t.getClass().getSimpleName();
            } finally {
                try { codec.releaseOutputBuffer(idx, false); } catch (Throwable ignored) { }
            }
        }
    }

    public void requestKey() {
        try {
            Bundle b = new Bundle();
            b.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            codec.setParameters(b);
        } catch (Throwable ignored) { }
    }

    public void stop() {
        run = false;
        try { if (thread != null) thread.join(1000); } catch (Throwable ignored) { }
        try { codec.stop(); } catch (Throwable ignored) { }
        try { codec.release(); } catch (Throwable ignored) { }
        try { if (surface != null) surface.release(); } catch (Throwable ignored) { }
    }
}
