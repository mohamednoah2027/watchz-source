/*
 * watchz - PlayerActivity.java
 *
 * Plays a video file chosen from the phone and shares it with guests: same voice channel
 * and a play/pause/seek state that is sent to the guests.
 */
package com.wotchz.app;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Two ways to watch:
 *  - host: the phone that owns the file. Normal controls, and every move is
 *    published through PlaySync so the receivers follow.
 *  - guest: a receiver. No controls at all; it polls the host's /api/state and
 *    mirrors play, pause, seek and which file is playing.
 * Both sides carry the talk-back button.
 */
public class PlayerActivity extends Activity {

    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_MODE = "mode";      // "host" | "guest"
    public static final String EXTRA_BASE = "base";      // guest: .../api/v?t=TOKEN
    public static final String EXTRA_STATE = "state";    // guest: .../api/state?t=TOKEN
    public static final String EXTRA_INDEX = "index";    // host: item number
    public static final String EXTRA_HOST = "host";      // guest: sender ip for voice
    public static final String EXTRA_VPORT = "vport";    // talk-back port
    public static final String EXTRA_TOKEN = "token";

    private static final int REQ_MIC = 88;

    private ExoPlayer player;
    private PlayerView view;
    private TextView error;
    private TextView notice;
    private TextView mic;
    private TextView micLabel;

    private boolean guest = false;
    private int hostIndex = 0;
    private String title = "";
    private boolean voiceStarted = false;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable hostTick = new Runnable() {
        @Override public void run() {
            publish();
            ui.postDelayed(this, 500);
        }
    };
    private final Runnable micTick = new Runnable() {
        @Override public void run() {
            paintMic();
            ui.postDelayed(this, 400);
        }
    };

    private volatile boolean guestRun = false;
    private Thread guestThread;
    private int curIndex = -1;
    private String lastUrl = "";
    private long lastSeekAt = 0;
    private int pollFails = 0;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        String mode = getIntent().getStringExtra(EXTRA_MODE);
        guest = "guest".equals(mode);
        String url = getIntent().getStringExtra(EXTRA_URL);
        title = getIntent().getStringExtra(EXTRA_TITLE);
        if (title == null) title = "";
        hostIndex = getIntent().getIntExtra(EXTRA_INDEX, 0);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);

        view = new PlayerView(this);
        view.setUseController(!guest);
        view.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        view.setControllerShowTimeoutMs(3500);
        root.addView(view, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        error = new TextView(this);
        error.setTextColor(0xFFFF7A90);
        error.setTextSize(14f);
        error.setPadding(48, 48, 48, 48);
        error.setVisibility(View.GONE);
        root.addView(error, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        notice = new TextView(this);
        notice.setTextColor(0xFFE6ECFF);
        notice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        notice.setTypeface(Typeface.DEFAULT_BOLD);
        notice.setGravity(Gravity.CENTER);
        notice.setPadding(48, 0, 48, 0);
        notice.setBackgroundColor(0xCC050816);
        notice.setVisibility(View.GONE);
        root.addView(notice, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        micLabel = new TextView(this);
        micLabel.setTextColor(0xFF9FE8FF);
        micLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        micLabel.setTypeface(Typeface.DEFAULT_BOLD);
        micLabel.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        mlp.bottomMargin = dp(128);
        root.addView(micLabel, mlp);

        mic = new TextView(this);
        mic.setText("\uD83C\uDFA4");
        mic.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        mic.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(dp(66), dp(66),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        mp.bottomMargin = dp(56);
        root.addView(mic, mp);

        TextView closeBtn = new TextView(this);
        closeBtn.setText(ar() ? "\u2715  رجوع" : "\u2715  Back");
        closeBtn.setTextColor(0xFFFFFFFF);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(0xAA2B3560);
        cbg.setCornerRadius(dp(22));
        closeBtn.setBackground(cbg);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        cp.topMargin = dp(28);
        cp.setMarginStart(dp(14));
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        root.addView(closeBtn, cp);

        setContentView(root);

        mic.setOnTouchListener(new View.OnTouchListener() {
            long downAt = 0;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    downAt = System.currentTimeMillis();
                    if (!VoiceChat.isRunning()) {
                        flash(voiceOffText());
                        return true;
                    }
                    VoiceChat.setTalking(true);
                    paintMic();
                    return true;
                }
                if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    long held = System.currentTimeMillis() - downAt;
                    VoiceChat.setTalking(false);
                    if (held < 350 && e.getAction() == MotionEvent.ACTION_UP && VoiceChat.isRunning()) {
                        boolean on = VoiceChat.toggleOpenMic();
                        flash(on ? openMicText() : pttText());
                    }
                    paintMic();
                    return true;
                }
                return false;
            }
        });
        paintMic();
        ui.postDelayed(micTick, 400);

        try {
            player = new ExoPlayer.Builder(this).build();
            view.setPlayer(player);
            player.addListener(new Player.Listener() {
                @Override public void onPlayerError(PlaybackException e) {
                    error.setVisibility(View.VISIBLE);
                    error.setText(errText() + "\n" + e.getErrorCodeName() + "\n" + shortUrl());
                }
                @Override public void onIsPlayingChanged(boolean playing) {
                    if (!guest) publish();
                }
            });
            if (guest) {
                view.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { flash(hintText()); }
                });
                player.setHandleAudioBecomingNoisy(true);
                startGuest();
            } else {
                player.setMediaItem(mediaFor(url));
                player.setHandleAudioBecomingNoisy(true);
                player.prepare();
                player.setPlayWhenReady(true);
                PlaySync.publish(hostIndex, 0, true, 0, title);
                ui.postDelayed(hostTick, 500);
            }
        } catch (Throwable t) {
            error.setVisibility(View.VISIBLE);
            error.setText(errText() + "\n" + t.getClass().getSimpleName());
        }

        askMicThenStart();
    }

    // ------------------------------------------------------------ voice

    private void askMicThenStart() {
        try {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                return;
            }
        } catch (Throwable ignored) { }
        startVoice();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MIC) startVoice();
    }

    private void startVoice() {
        if (voiceStarted) return;
        try {
            if (guest) {
                String h = getIntent().getStringExtra(EXTRA_HOST);
                int vp = getIntent().getIntExtra(EXTRA_VPORT, 0);
                String tok = getIntent().getStringExtra(EXTRA_TOKEN);
                voiceStarted = VoiceChat.startGuest(h, vp, tok);
            } else {
                voiceStarted = VoiceChat.startHost();
            }
        } catch (Throwable t) {
            voiceStarted = false;
        }
        paintMic();
    }

    private void paintMic() {
        if (mic == null) return;
        boolean running = VoiceChat.isRunning();
        boolean live = running && VoiceChat.talkingNow();
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        if (live) {
            bg.setColor(0xEE22D3EE);
            bg.setStroke(dp(2), 0xFF0B1A2A);
        } else if (running) {
            bg.setColor(0xCC0E1633);
            bg.setStroke(dp(2), 0x8822D3EE);
        } else {
            bg.setColor(0x99101528);
            bg.setStroke(dp(2), 0x44FFFFFF);
        }
        mic.setBackground(bg);
        mic.setAlpha(running ? 1f : 0.55f);
        if (micLabel != null) {
            String s = "";
            if (!running) s = "";
            else if (live) s = talkingText();
            else if (VoiceChat.isOpenMic()) s = openMicText();
            micLabel.setText(s);
        }
    }

    // ------------------------------------------------------------ host side

    private MediaItem mediaFor(String url) {
        MediaItem item = MediaItem.fromUri(url == null ? "" : url);
        if (!title.isEmpty()) {
            item = item.buildUpon().setMediaMetadata(
                    new androidx.media3.common.MediaMetadata.Builder().setTitle(title).build()).build();
        }
        return item;
    }

    private void publish() {
        if (player == null || guest) return;
        long d = 0;
        try { d = player.getDuration(); } catch (Throwable ignored) { }
        PlaySync.publish(hostIndex, player.getCurrentPosition(), player.getPlayWhenReady(), d, title);
    }

    // ------------------------------------------------------------ guest side

    private void startGuest() {
        final String base = getIntent().getStringExtra(EXTRA_BASE);
        final String stateUrl = getIntent().getStringExtra(EXTRA_STATE);
        showNotice(waitText());
        guestRun = true;
        guestThread = new Thread(new Runnable() {
            @Override public void run() {
                while (guestRun) {
                    String body = null;
                    try {
                        body = httpGet(stateUrl, 2500);
                    } catch (Throwable ignored) { }
                    if (body != null) {
                        pollFails = 0;
                        applyState(body, base);
                    } else {
                        pollFails++;
                        if (pollFails == 8) ui.post(new Runnable() {
                            @Override public void run() { showNotice(lostText()); }
                        });
                    }
                    try { Thread.sleep(700); } catch (InterruptedException e) { return; }
                }
            }
        }, "wotchz-follow");
        guestThread.setDaemon(true);
        guestThread.start();
    }

    private void applyState(String body, final String base) {
        final JSONObject j;
        try { j = new JSONObject(body); } catch (Exception e) { return; }
        final int i = j.optInt("i", -1);
        final long p = j.optLong("p", 0);
        final boolean play = j.optBoolean("play", false);
        ui.post(new Runnable() {
            @Override public void run() {
                if (player == null) return;
                if (i < 0) {
                    if (player.isPlaying()) player.pause();
                    showNotice(waitText());
                    return;
                }
                hideNotice();
                if (i != curIndex) {
                    curIndex = i;
                    lastUrl = base + "&i=" + i;
                    player.setMediaItem(MediaItem.fromUri(lastUrl));
                    player.prepare();
                    player.seekTo(p);
                    player.setPlayWhenReady(play);
                    lastSeekAt = System.currentTimeMillis();
                    return;
                }
                long now = System.currentTimeMillis();
                long cur = player.getCurrentPosition();
                if (Math.abs(cur - p) > 2000 && now - lastSeekAt > 2500) {
                    lastSeekAt = now;
                    player.seekTo(p);
                }
                if (play && !player.getPlayWhenReady()) player.play();
                if (!play && player.getPlayWhenReady()) player.pause();
            }
        });
    }

    private void showNotice(final String text) {
        ui.post(new Runnable() {
            @Override public void run() {
                if (notice == null) return;
                notice.setText(text);
                notice.setVisibility(View.VISIBLE);
            }
        });
    }

    private void hideNotice() {
        if (notice != null && notice.getVisibility() != View.GONE) notice.setVisibility(View.GONE);
    }

    private void flash(final String text) {
        showNotice(text);
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                if (player != null && curIndex >= 0) hideNotice();
            }
        }, 2200);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------ text

    private static boolean ar() { return "ar".equals(MainActivity.lang()); }

    private String errText() {
        return ar() ? "تعذر تشغيل الفيديو" : "Couldn't play this video";
    }

    private String waitText() {
        return ar() ? "في انتظار المضيف يبدأ العرض…" : "Waiting for the host to start…";
    }

    private String lostText() {
        return ar() ? "الاتصال بالمضيف انقطع، بجرّب تاني…" : "Lost the host, retrying…";
    }

    private String shortUrl() {
        String u = lastUrl == null ? "" : lastUrl;
        if (u.startsWith("http://")) u = u.substring(7);
        return u.length() > 70 ? u.substring(0, 70) : u;
    }

    private String hintText() {
        return ar() ? "المضيف هو اللي بيتحكم في الفيديو" : "The host controls the video";
    }

    private String talkingText() {
        return ar() ? "بتتكلم…" : "Talking…";
    }

    private String openMicText() {
        return ar() ? "المايك مفتوح" : "Mic open";
    }

    private String pttText() {
        return ar() ? "اضغط مطول عشان تتكلم" : "Hold to talk";
    }

    private String voiceOffText() {
        return ar() ? "الفويس مش متاح في الجلسة دي" : "Voice isn't available here";
    }

    // ------------------------------------------------------------ lifecycle

    private static String httpGet(String url, int timeoutMs) throws Exception {
        if (url == null || url.isEmpty()) return null;
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setUseCaches(false);
        try {
            if (c.getResponseCode() != 200) return null;
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            in.close();
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (player != null) player.pause();
        if (!guest) publish();
    }

    @Override
    protected void onDestroy() {
        guestRun = false;
        ui.removeCallbacksAndMessages(null);
        try { VoiceChat.stop(); } catch (Throwable ignored) { }
        if (!guest) PlaySync.clear();
        if (player != null) {
            view.setPlayer(null);
            player.release();
            player = null;
        }
        super.onDestroy();
    }
}
