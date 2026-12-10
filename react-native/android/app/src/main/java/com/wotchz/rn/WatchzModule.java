/*
 * watchz (React Native version) - WatchzModule.java
 *
 * The bridge between the JavaScript screens and the real Android engine.
 * Every method here does the same job the WebView bridge does in the Java app:
 * start the screen server + voice server, ask for the screen capture permission,
 * start the foreground service, and open the watch-only viewer.
 *
 * The engine itself (ScreenShareService, ScreenServer, VoiceServer, ...) is the
 * real code from the Java app, copied unchanged into com.wotchz.app.
 */
package com.wotchz.rn;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import com.facebook.react.bridge.ActivityEventListener;
import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactContextBaseJavaModule;
import com.facebook.react.bridge.ReactMethod;
import com.facebook.react.bridge.WritableMap;
import com.journeyapps.barcodescanner.ScanIntentResult;

import com.wotchz.app.LocalServer;
import com.wotchz.app.ScreenServer;
import com.wotchz.app.ScreenShareService;
import com.wotchz.app.ScreenViewActivity;
import com.wotchz.app.VoiceChat;
import com.wotchz.app.VoiceServer;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class WatchzModule extends ReactContextBaseJavaModule implements ActivityEventListener {

    private static final String NAME = "Watchz";
    private static final int REQ_PROJ = 1005;   // same number the Java app uses
    private static final int REQ_SCAN = 1006;

    private Promise projPromise;   // kept while the "start sharing?" dialog is open
    private Promise scanPromise;   // kept while the QR scanner is open

    private ScreenServer screenServer;
    private VoiceServer voiceServer;
    private LocalServer localServer;
    private String token = "";
    private String ipCsv = "";
    private int screenPort = 0;
    private int voicePort = 0;
    private int httpPort = 0;

    WatchzModule(ReactApplicationContext ctx) {
        super(ctx);
        ctx.addActivityEventListener(this);
    }

    @Override
    public String getName() {
        return NAME;
    }

    // ------------------------------------------------------------------ host

    /**
     * Starts the two TCP servers the host needs (screen + voice) and returns the
     * join code that goes into the QR. This is what MainActivity.serve() does in
     * the Java app, for "screen" mode.
     */
    @ReactMethod
    public void startServers(Promise promise) {
        try {
            stopServers();
            token = newToken();
            screenServer = new ScreenServer();
            screenPort = screenServer.start(token);
            voiceServer = new VoiceServer();
            voicePort = voiceServer.start(token);
            // The small HTTP server. Guests call /api/manifest on it to learn the
            // screen and voice ports, exactly like the Java app does.
            localServer = new LocalServer(getReactApplicationContext());
            httpPort = localServer.start(new ArrayList<LocalServer.Item>(), "screen", token);
            localServer.screenPort = screenPort;
            localServer.voicePort = voicePort;
            List<String> ips = IpUtil.localIpv4();
            ipCsv = android.text.TextUtils.join(",", ips);
            String payload = "WOTCHZ1|screen|" + token + "|" + httpPort + "|" + ipCsv + "||";
            WritableMap out = Arguments.createMap();
            out.putString("token", token);
            out.putInt("httpPort", httpPort);
            out.putInt("screenPort", screenPort);
            out.putInt("voicePort", voicePort);
            out.putString("ip", ips.isEmpty() ? "" : ips.get(0));
            out.putString("ips", ipCsv);
            out.putString("payload", payload);
            promise.resolve(out);
        } catch (Throwable t) {
            promise.reject("servers", t.getMessage(), t);
        }
    }

    /**
     * Shows the Android "start recording or casting?" dialog. When the user says yes,
     * the foreground service starts capturing and pushing frames to ScreenServer.
     */
    @ReactMethod
    public void requestScreenShare(Promise promise) {
        Activity act = getCurrentActivity();
        if (act == null) { promise.reject("noactivity", "no activity"); return; }
        if (screenServer == null) { promise.reject("noservers", "call startServers first"); return; }
        projPromise = promise;
        MediaProjectionManager mpm = (MediaProjectionManager)
                act.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        act.startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJ);
    }

    /** Stops the capture service and both servers. */
    @ReactMethod
    public void stopShare() {
        Context ctx = getReactApplicationContext();
        try {
            Intent stop = new Intent(ctx, ScreenShareService.class).setAction(ScreenShareService.ACTION_STOP);
            ctx.startService(stop);
        } catch (Throwable ignored) { }
        stopServers();
    }

    /** Live numbers for the host screen. The JavaScript screen polls this once a second. */
    @ReactMethod
    public void getStatus(Promise promise) {
        WritableMap m = Arguments.createMap();
        m.putBoolean("live", ScreenShareService.live);
        m.putString("info", ScreenShareService.info);
        m.putString("audio", ScreenShareService.audioInfo);
        m.putDouble("frames", ScreenServer.framesSent);
        m.putInt("viewers", screenServer == null ? 0 : screenServer.clientCount());
        m.putInt("listeners", voiceServer == null ? 0 : voiceServer.listeners());
        m.putInt("screenPort", screenPort);
        m.putInt("voicePort", voicePort);
        m.putString("token", token);
        m.putString("ips", ipCsv);
        m.putBoolean("voiceOpen", VoiceChat.isRunning());
        promise.resolve(m);
    }

    /** Makes the QR picture from the join code (the same QrUtil the Java app uses). */
    @ReactMethod
    public void qrDataUrl(String text, Promise promise) {
        try {
            promise.resolve(com.wotchz.app.QrUtil.encodeDataUrl(text, 760));
        } catch (Throwable t) {
            promise.reject("qr", t.getMessage(), t);
        }
    }

    // ---------------------------------------------------------------- viewer

    /** Opens the watch-only viewer screen (the same activity the Java app uses). */
    @ReactMethod
    public void watch(String host, int port, int voicePort, String token) {
        Activity act = getCurrentActivity();
        if (act == null) return;
        Intent i = new Intent(act, ScreenViewActivity.class);
        i.putExtra(ScreenViewActivity.EX_HOST, host);
        i.putExtra(ScreenViewActivity.EX_PORT, port);
        i.putExtra(ScreenViewActivity.EX_VPORT, voicePort);
        i.putExtra(ScreenViewActivity.EX_TOKEN, token);
        act.startActivity(i);
    }

    /** Opens the QR scanner (same zxing library the Java app uses) and returns the code. */
    @ReactMethod
    public void scanQr(Promise promise) {
        Activity act = getCurrentActivity();
        if (act == null) { promise.reject("noactivity", "no activity"); return; }
        scanPromise = promise;
        Intent i = new Intent(act, com.journeyapps.barcodescanner.CaptureActivity.class);
        i.setAction(com.google.zxing.client.android.Intents.Scan.ACTION);
        i.putExtra(com.google.zxing.client.android.Intents.Scan.MODE,
                com.google.zxing.client.android.Intents.Scan.QR_CODE_MODE);
        act.startActivityForResult(i, REQ_SCAN);
    }

    /**
     * The guest side. Takes the code from the QR ("WOTCHZ1|screen|token|port|ip,ip|..."),
     * asks the host for /api/manifest to learn the screen and voice ports, then opens
     * the watch-only viewer. This is the same order the Java app follows.
     */
    @ReactMethod
    public void watchFromCode(String code, Promise promise) {
        try {
            String[] f = code.trim().split("\\|");
            if (f.length < 5 || !"WOTCHZ1".equals(f[0])) {
                promise.reject("badcode", "not a watchz code");
                return;
            }
            String token = f[2];
            int port = Integer.parseInt(f[3]);
            String host = f[4].split(",")[0].trim();
            String manifest = httpGet("http://" + host + ":" + port + "/api/manifest?t=" + token, 4000);
            JSONObject j = new JSONObject(manifest);
            int screen = j.optInt("screen", 0);
            int voice = j.optInt("voice", 0);
            if (screen <= 0) { promise.reject("noscreen", "host is not sharing the screen"); return; }
            Activity act = getCurrentActivity();
            if (act == null) { promise.reject("noactivity", "no activity"); return; }
            Intent i = new Intent(act, ScreenViewActivity.class);
            i.putExtra(ScreenViewActivity.EX_HOST, host);
            i.putExtra(ScreenViewActivity.EX_PORT, screen);
            i.putExtra(ScreenViewActivity.EX_VPORT, voice);
            i.putExtra(ScreenViewActivity.EX_TOKEN, token);
            act.startActivity(i);
            promise.resolve(host + ":" + screen);
        } catch (Throwable t) {
            promise.reject("watch", t.getMessage(), t);
        }
    }

    /** Small blocking GET, the same one PlayerActivity uses in the Java app. */
    private static String httpGet(String url, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        try {
            InputStream in = c.getInputStream();
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    // -------------------------------------------------------------- internals

    private void stopServers() {
        if (localServer != null) { localServer.stop(); localServer = null; }
        if (screenServer != null) { screenServer.stop(); screenServer = null; }
        if (voiceServer != null) { voiceServer.stop(); voiceServer = null; }
    }

    /** Six characters from the same alphabet the Java app uses. */
    private static String newToken() {
        String abc = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        Random r = new Random();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) sb.append(abc.charAt(r.nextInt(abc.length())));
        return sb.toString();
    }

    @Override
    public void onActivityResult(Activity activity, int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_PROJ) {
            final Promise p = projPromise;
            projPromise = null;
            if (p == null) return;
            if (resultCode != Activity.RESULT_OK || data == null) {
                p.reject("cancel", "user cancelled");
                return;
            }
            try {
                Intent si = new Intent(activity, ScreenShareService.class)
                        .setAction(ScreenShareService.ACTION_START);
                si.putExtra("rc", resultCode);
                si.putExtra("data", data);
                ContextCompat.startForegroundService(activity, si);
                // The service takes about a second to come up, exactly like the Java app.
                new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                    @Override public void run() {
                        if (ScreenShareService.live) p.resolve(true);
                        else p.reject("notlive", ScreenShareService.error);
                    }
                }, 1400);
            } catch (Throwable t) {
                p.reject("start", t.getMessage(), t);
            }
            return;
        }
        if (requestCode == REQ_SCAN) {
            Promise p = scanPromise;
            scanPromise = null;
            if (p == null) return;
            ScanIntentResult r = ScanIntentResult.parseActivityResult(resultCode, data);
            if (r.getContents() == null) p.reject("cancel", "cancelled");
            else p.resolve(r.getContents());
        }
    }

    @Override
    public void onNewIntent(Intent intent) { }
}
