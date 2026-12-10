/*
 * watchz - VoiceChat.java
 *
 * Talk-back voice on the guest side: records the microphone, sends small frames to the
 * host, and plays what the host mixes back.
 */
package com.wotchz.app;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.util.Log;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;

/**
 * Microphone + speaker for the talk-back channel.
 *
 * On the sending phone it feeds the local mixer; on a receiver it opens one
 * socket to the sender and both sends and receives 50 ms PCM frames.
 * Talk is push-to-talk by default (hold the button), with an open-mic option.
 */
public class VoiceChat {

    private static final String TAG = "wotchz-voice";
    private static final int RATE = 16000;
    private static final int FRAME_BYTES = 1600;

    private static AudioRecord rec;
    private static AudioTrack track;
    private static AcousticEchoCanceler aec;
    private static Socket sock;
    private static DataOutputStream out;
    private static DataInputStream in;
    private static Thread micThread, rxThread;
    private static volatile boolean running = false;
    private static boolean hostMode = false;
    private static volatile boolean talking = false;
    private static volatile boolean openMic = false;
    private static volatile String state = "off";

    public static String state() { return state; }
    public static boolean isRunning() { return running; }
    public static boolean isOpenMic() { return openMic; }
    public static boolean talkingNow() { return talking || openMic; }
    public static void setTalking(boolean on) { talking = on; }
    public static void setOpenMic(boolean on) { openMic = on; }
    public static boolean toggleOpenMic() { openMic = !openMic; return openMic; }

    // ------------------------------------------------------------ host

    public static synchronized boolean startHost() {
        stop();
        VoiceServer vs = VoiceServer.get();
        if (vs == null) { state = "no server"; return false; }
        hostMode = true;
        if (!startAudio()) { state = "no audio"; return false; }
        running = true;
        state = "host";
        vs.setHostSink(new VoiceServer.Sink() {
            @Override public void onMixed(short[] pcm, int samples) { writeOut(pcm, samples); }
        });
        startMic();
        return true;
    }

    // ------------------------------------------------------------ guest

    public static synchronized boolean startGuest(String host, int port, String token) {
        stop();
        if (host == null || host.isEmpty() || port <= 0) { state = "no port"; return false; }
        hostMode = false;
        try {
            sock = new Socket();
            sock.setTcpNoDelay(true);
            sock.connect(new InetSocketAddress(host, port), 4000);
            out = new DataOutputStream(sock.getOutputStream());
            in = new DataInputStream(sock.getInputStream());
            out.write(("WOTCHZ-VOICE " + (token == null ? "" : token) + "\n").getBytes("UTF-8"));
            out.flush();
        } catch (Throwable t) {
            Log.w(TAG, "voice connect " + t);
            state = "no connect";
            closeSocket();
            return false;
        }
        if (!startAudio()) { state = "no audio"; closeSocket(); return false; }
        running = true;
        state = "guest";
        startRx();
        startMic();
        return true;
    }

    // ------------------------------------------------------------ audio

    private static boolean startAudio() {
        try {
            int minRec = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int recBuf = Math.max(minRec > 0 ? minRec : FRAME_BYTES * 2, FRAME_BYTES * 4);
            try {
                rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, recBuf);
            } catch (Throwable t) {
                rec = null;
            }
            if (rec == null || rec.getState() != AudioRecord.STATE_INITIALIZED) {
                try { if (rec != null) rec.release(); } catch (Throwable ignored) { }
                rec = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, recBuf);
            }
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                try { rec.release(); } catch (Throwable ignored) { }
                rec = null;
                return false;
            }
            try {
                if (AcousticEchoCanceler.isAvailable()) {
                    aec = AcousticEchoCanceler.create(rec.getAudioSessionId());
                    if (aec != null) aec.setEnabled(true);
                }
            } catch (Throwable ignored) { }
            rec.startRecording();

            int minTr = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            int trBuf = Math.max(minTr > 0 ? minTr : FRAME_BYTES * 2, FRAME_BYTES * 4);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build())
                    .setBufferSizeInBytes(trBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            if (track.getState() != AudioTrack.STATE_INITIALIZED) {
                try { track.release(); } catch (Throwable ignored) { }
                track = null;
                return false;
            }
            track.play();
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "audio init " + t);
            return false;
        }
    }

    private static void startMic() {
        micThread = new Thread(new Runnable() {
            @Override public void run() {
                byte[] buf = new byte[FRAME_BYTES];
                while (running && rec != null) {
                    int n;
                    try {
                        n = rec.read(buf, 0, buf.length);
                    } catch (Throwable t) {
                        break;
                    }
                    if (n <= 0) {
                        try { Thread.sleep(10); } catch (InterruptedException e) { return; }
                        continue;
                    }
                    if (n < buf.length) continue;
                    byte[] frame = new byte[buf.length];
                    System.arraycopy(buf, 0, frame, 0, buf.length);
                    if (!talkingNow()) continue;      // push-to-talk gate for both sides
                    if (hostMode) {
                        VoiceServer vs = VoiceServer.get();
                        if (vs != null) vs.feedHost(frame);
                    } else {
                        sendFrame(frame);
                    }
                }
            }
        }, "wotchz-mic");
        micThread.setDaemon(true);
        micThread.start();
    }

    private static void startRx() {
        rxThread = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    while (running) {
                        int type = in.readUnsignedByte();
                        int len = in.readUnsignedShort();
                        if (len <= 0 || len > 8192) break;
                        byte[] b = new byte[len];
                        in.readFully(b, 0, len);
                        if (type == 1) writeOut(decode(b), len / 2);
                    }
                } catch (Throwable ignored) {
                }
                if (running) state = "lost";
            }
        }, "wotchz-rx");
        rxThread.setDaemon(true);
        rxThread.start();
    }

    private static void writeOut(short[] pcm, int samples) {
        AudioTrack t = track;
        if (t == null) return;
        try { t.write(pcm, 0, Math.min(samples, pcm.length)); } catch (Throwable ignored) { }
    }

    private static void sendFrame(byte[] frame) {
        DataOutputStream o = out;
        if (o == null) return;
        try {
            synchronized (VoiceChat.class) {
                o.writeByte(1);
                o.writeShort(frame.length);
                o.write(frame);
                o.flush();
            }
        } catch (Throwable ignored) { }
    }

    private static short[] decode(byte[] b) {
        int n = b.length / 2;
        short[] s = new short[n];
        for (int i = 0; i < n; i++) s[i] = (short) ((b[2 * i] & 0xFF) | (b[2 * i + 1] << 8));
        return s;
    }

    private static void closeSocket() {
        try { if (sock != null) sock.close(); } catch (Exception ignored) { }
        sock = null;
        out = null;
        in = null;
    }

    public static synchronized void stop() {
        running = false;
        talking = false;
        try {
            VoiceServer vs = VoiceServer.get();
            if (vs != null) vs.setHostSink(null);
        } catch (Throwable ignored) { }
        try { if (rec != null) rec.stop(); } catch (Throwable ignored) { }
        try { if (rec != null) rec.release(); } catch (Throwable ignored) { }
        rec = null;
        try { if (aec != null) aec.release(); } catch (Throwable ignored) { }
        aec = null;
        try { if (track != null) track.stop(); } catch (Throwable ignored) { }
        try { if (track != null) track.release(); } catch (Throwable ignored) { }
        track = null;
        closeSocket();
        micThread = null;
        rxThread = null;
        hostMode = false;
        state = "off";
    }
}
