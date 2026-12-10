/*
 * watchz - MainActivity.java
 *
 * Main screen. Shows the app UI (a WebView that loads assets/ui) and is the bridge
 * between that UI and Android: permissions, starting/stopping the share service, QR codes,
 * hotspot, and the small status calls the UI asks for.
 */
package com.wotchz.app;

import android.Manifest;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

public class MainActivity extends AppCompatActivity {

    private static final String TAG = "wotchz";
    private static final int REQ_PICK = 1001;
    private static final int REQ_PERM = 1003;
    private static final int REQ_PERM_ALL = 1004;
    private static final int REQ_PROJ = 1005;
    private static final String PERM_MEDIA_PARTIAL = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED";

    private static String sLang = "ar";

    private WebView web;
    private LocalServer server;
    private VoiceServer voice;
    private ScreenServer screenServer;
    private HotspotManager hotspot;
    private WifiJoiner joiner;
    private final List<LocalServer.Item> picked = new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile Runnable pendingPermAction;
    private String screen = "home";
    private int pickMax = 1;
    private String pickMode = "single";
    private boolean pageReady = false;

    private boolean pickingQr = false;
    private String verName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Throwable t) { return "?"; }
    }
    private long verCode() {
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
        } catch (Throwable t) { return -1; }
    }
    public static String lang() { return sLang; }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SharedPreferences sp = getSharedPreferences("wotchz", MODE_PRIVATE);
        sLang = sp.getString("lang", "ar");

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF060B22);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setTextZoom(100);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        if (Build.VERSION.SDK_INT >= 26) s.setSafeBrowsingEnabled(false);
        web.setBackgroundColor(0xFF060B22);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setLongClickable(false);
        web.setHapticFeedbackEnabled(false);
        web.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { return true; }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                pageReady = true;
                js("wz.onPerms(" + q(permStateJson()) + ")");
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Bridge(), "Wotchz");
        root.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        server = new LocalServer(this);
        voice = new VoiceServer();
        LocalServer.logger = new LocalServer.Logger() {
            @Override public void log(String line) { ev("srv " + line); }
        };
        hotspot = new HotspotManager(this);
        joiner = new WifiJoiner(this);
        web.loadUrl("file:///android_asset/ui/index.html");
    }

    // ---------------------------------------------------------------- helpers

    private void js(final String code) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                try { web.evaluateJavascript(code, null); } catch (Throwable ignored) { }
            }
        });
    }

    private static String q(String s) {
        return JSONObject.quote(s == null ? "" : s);
    }

    private String deviceName() {
        String m = Build.MODEL == null ? "phone" : Build.MODEL;
        return m.length() > 22 ? m.substring(0, 22) : m;
    }

    private void keepAwake(final boolean on) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                try {
                    if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                } catch (Throwable t) { ev("keepAwake " + t.getClass().getSimpleName()); }
            }
        });
    }

    // ---- event log shown in the hidden diagnostics panel
    private final java.util.LinkedList<String> evlog = new java.util.LinkedList<>();
    private volatile String hotspotInfo = "not started";
    private volatile String recvInfo = "-";
    private volatile boolean lanOnly = false;

    private void ev(String s) {
        synchronized (evlog) {
            evlog.add(new java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(new java.util.Date()) + " " + s);
            while (evlog.size() > 80) evlog.removeFirst();
        }
        Log.i(TAG, s);
    }

    private void ensurePerms(String[] perms, Runnable then) {
        List<String> need = new ArrayList<>();
        for (String p : perms) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        }
        if (need.isEmpty()) { postToUi(then); return; }
        pendingPermAction = then;
        final String[] ask = need.toArray(new String[0]);
        runOnUiThread(new Runnable() {
            @Override public void run() {
                try {
                    ActivityCompat.requestPermissions(MainActivity.this, ask, REQ_PERM);
                } catch (Throwable t) {
                    Log.w(TAG, "requestPermissions: " + t);
                    js("wz.onPerms(" + q(permStateJson()) + ")");
                }
            }
        });
    }

    private void postToUi(Runnable r) {
        if (r == null) return;
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) r.run();
        else runOnUiThread(r);
    }

    private boolean granted(String p) {
        return ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED;
    }

    private String[] allPerms() {
        List<String> l = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            l.add(Manifest.permission.READ_MEDIA_VIDEO);
            if (Build.VERSION.SDK_INT >= 34) l.add(PERM_MEDIA_PARTIAL);
        } else {
            l.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        l.add(Manifest.permission.CAMERA);
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.NEARBY_WIFI_DEVICES);
        else l.add(Manifest.permission.ACCESS_FINE_LOCATION);
        return l.toArray(new String[0]);
    }

    private String mediaState() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (granted(Manifest.permission.READ_MEDIA_VIDEO)) return "granted";
            if (Build.VERSION.SDK_INT >= 34 && granted(PERM_MEDIA_PARTIAL)) return "partial";
            return "denied";
        }
        return granted(Manifest.permission.READ_EXTERNAL_STORAGE) ? "granted" : "denied";
    }

    private boolean filesGranted() {
        if (Build.VERSION.SDK_INT >= 30) {
            try { return Environment.isExternalStorageManager(); } catch (Throwable t) { return false; }
        }
        return granted(Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    private void openAllFilesSettings() {
        if (Build.VERSION.SDK_INT < 30) { openAppSettings(); return; }
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Throwable t2) {
                Log.w(TAG, "allfiles: " + t2);
                openAppSettings();
            }
        }
    }

    private String nearbyState() {
        String p = Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.NEARBY_WIFI_DEVICES
                : Manifest.permission.ACCESS_FINE_LOCATION;
        return granted(p) ? "granted" : "denied";
    }

    private String permStateJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("media", mediaState());
            o.put("camera", granted(Manifest.permission.CAMERA) ? "granted" : "denied");
            o.put("nearby", nearbyState());
            o.put("files", filesGranted() ? "granted" : "denied");
            o.put("sdk", Build.VERSION.SDK_INT);
            o.put("all", "granted".equals(mediaState())
                    && granted(Manifest.permission.CAMERA)
                    && "granted".equals(nearbyState()));
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }

    private void openAppSettings() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Log.w(TAG, "settings: " + t);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        ev("perm result code=" + requestCode + " " + permStateJson());
        if (requestCode == REQ_PERM) {
            Runnable r = pendingPermAction;
            pendingPermAction = null;
            if (r != null) r.run();
            js("wz.onPerms(" + q(permStateJson()) + ")");
        } else if (requestCode == REQ_PERM_ALL) {
            js("wz.onPerms(" + q(permStateJson()) + ")");
            if (!filesGranted()) openAllFilesSettings();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            if (pickingQr) { pickingQr = false; } else if (!isFinishing()) {
                Intent rj = ScreenViewActivity.alive ? new Intent(this, ScreenViewActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        : ScreenViewActivity.savedIntent(this);
                if (rj != null) startActivity(rj);
            }
        } catch (Throwable ignored) { }
        if (pageReady) js("wz.onPerms(" + q(permStateJson()) + ")");
    }

    @Override
    public void onBackPressed() {
        try {
            web.evaluateJavascript("(window.wz&&wz.closeTop)?String(wz.closeTop()):'false'", new android.webkit.ValueCallback<String>() {
                @Override public void onReceiveValue(String v) {
                    if (v != null && v.contains("true")) return;
                    navBack();
                }
            });
        } catch (Throwable t) { navBack(); }
    }

    private void navBack() {
        if ("home".equals(screen) || screen == null) { super.onBackPressed(); return; }
        if ("picker".equals(screen)) { js("window.wz && wz.showScreen('send')"); return; }
        if ("send".equals(screen)) { js("window.wz && wz.showScreen('share')"); return; }
        if ("recv".equals(screen) || "share".equals(screen) || "qr".equals(screen)) { js("window.wz && wz.goHome()"); return; }
        if ("list".equals(screen)) { js("window.wz && wz.showScreen('recv')"); return; }
        if ("files".equals(screen)) { js("window.wz && wz.browseUp()"); return; }
        js("window.wz && wz.goHome()");
    }

    @Override
    protected void onDestroy() {
        try { if (server != null) server.stop(); } catch (Throwable ignored) { }
        try { TestPattern.stop(); } catch (Throwable ignored) { }
        try { if (screenServer != null) screenServer.stop(); } catch (Throwable ignored) { }
        if (isFinishing()) { try { stopService(new Intent(this, ScreenShareService.class)); } catch (Throwable ignored) { } }
        try { if (voice != null) voice.stop(); } catch (Throwable ignored) { }
        try { VoiceChat.stop(); } catch (Throwable ignored) { }
        try { if (hotspot != null) hotspot.stop(); } catch (Throwable ignored) { }
        try { if (joiner != null) joiner.release(); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    // ---------------------------------------------------------------- bridge

    public class Bridge {

        @JavascriptInterface
        public String init() {
            try {
                JSONObject o = new JSONObject();
                o.put("lang", sLang);
                o.put("sdk", Build.VERSION.SDK_INT);
                o.put("model", deviceName());
                o.put("version", verName() + " (" + verCode() + ")");
                o.put("canJoin", Build.VERSION.SDK_INT >= 29);
                o.put("perms", new JSONObject(permStateJson()));
                o.put("firstRun", getSharedPreferences("wotchz", MODE_PRIVATE).getBoolean("firstRun", true));
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface
        public String permState() { return permStateJson(); }

        @JavascriptInterface
        public void requestAll() {
            getSharedPreferences("wotchz", MODE_PRIVATE).edit().putBoolean("firstRun", false).apply();
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        ActivityCompat.requestPermissions(MainActivity.this, allPerms(), REQ_PERM_ALL);
                    } catch (Throwable t) {
                        Log.w(TAG, "requestAll: " + t);
                        js("wz.onPerms(" + q(permStateJson()) + ")");
                    }
                }
            });
        }

        @JavascriptInterface
        public String diag() {
            StringBuilder sb = new StringBuilder();
            sb.append("watchz ").append(verName()).append(" (code ").append(verCode()).append(")\n");
            sb.append("sdk ").append(Build.VERSION.SDK_INT).append(" · ").append(Build.MANUFACTURER)
              .append(' ').append(Build.MODEL).append(" · ").append(Build.DISPLAY).append('\n');
            sb.append("perms ").append(permStateJson()).append('\n');
            sb.append("scan ").append(lastScan).append('\n');
            sb.append("hotspot ").append(hotspotInfo).append('\n');
            sb.append("recv ").append(recvInfo).append('\n');
            try {
                sb.append("server port ").append(server == null ? 0 : server.port())
                  .append(" ips ").append(android.text.TextUtils.join(",", LocalServer.localIpv4())).append('\n');
            } catch (Throwable t) { sb.append("server ?\n"); }
            sb.append("picked ").append(picked.size()).append(" · lanOnly ").append(lanOnly).append('\n');
            try {
                sb.append("voice port ").append(server == null ? 0 : server.voicePort)
                  .append(" listeners ").append(voice == null ? 0 : voice.listeners())
                  .append(" chat ").append(VoiceChat.state()).append('\n');
            } catch (Throwable ignored) { }
            sb.append("share live=").append(ScreenShareService.live).append(" info=").append(ScreenShareService.info)
              .append(" capture=").append(ScreenShareService.capInfo).append(" err=").append(ScreenShareService.error).append(" audio=").append(ScreenShareService.audioInfo).append('\n');
            try {
                sb.append("screen port ").append(screenServer == null ? 0 : screenServer.port())
                  .append(" viewers ").append(screenServer == null ? 0 : screenServer.clientCount())
                  .append(" frames ").append(ScreenServer.framesSent).append(" bytes ").append(ScreenServer.bytesSent)
                  .append(" dropped ").append(ScreenServer.droppedFrames).append(" · ").append(ScreenServer.lastEvent).append('\n');
            } catch (Throwable ignored) { }
            long age = ScreenEncoder.lastOutMs == 0 ? -1 : (System.currentTimeMillis() - ScreenEncoder.lastOutMs) / 1000;
            sb.append("encoder out frames ").append(ScreenEncoder.outFrames).append(" keys ").append(ScreenEncoder.outKeys)
              .append(" cfgbuf ").append(ScreenEncoder.cfgBuffers).append(" kB ").append(ScreenEncoder.outBytes / 1024)
              .append(" lastframe ").append(age).append("s ago · ").append(ScreenEncoder.note)
              .append(" · test ").append(TestPattern.note).append(" drawn ").append(TestPattern.drawn).append('\n');
            sb.append("viewer ").append(ScreenViewActivity.lastInfo).append(" · dnd ").append(DndHelper.state(MainActivity.this)).append('\n');
            sb.append("play i=").append(PlaySync.index).append(" p=").append(PlaySync.position)
              .append(" play=").append(PlaySync.playing).append(" s=").append(PlaySync.seq).append('\n');
            try {
                android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager)
                        getApplicationContext().getSystemService(WIFI_SERVICE);
                sb.append("wifi enabled ").append(wm != null && wm.isWifiEnabled()).append('\n');
            } catch (Throwable ignored) { }
            try {
                StringBuilder ifs = new StringBuilder();
                for (java.net.NetworkInterface ni : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
                    if (!ni.isUp() || ni.isLoopback()) continue;
                    for (java.net.InetAddress ia : java.util.Collections.list(ni.getInetAddresses())) {
                        if (ia instanceof java.net.Inet4Address) ifs.append(ni.getName()).append('=').append(ia.getHostAddress()).append(' ');
                    }
                }
                sb.append("ifaces ").append(ifs).append('\n');
            } catch (Throwable ignored) { }
            sb.append("--- events\n");
            synchronized (evlog) { for (String e : evlog) sb.append(e).append('\n'); }
            return sb.toString();
        }

        @JavascriptInterface
        public void openAllFiles() {
            runOnUiThread(new Runnable() { @Override public void run() { openAllFilesSettings(); } });
        }

        @JavascriptInterface
        public void openSettings() {
            runOnUiThread(new Runnable() { @Override public void run() { openAppSettings(); } });
        }

        @JavascriptInterface
        public void setLang(String l) {
            sLang = "en".equals(l) ? "en" : "ar";
            getSharedPreferences("wotchz", MODE_PRIVATE).edit().putString("lang", sLang).apply();
        }

        @JavascriptInterface
        public void setScreen(String s) { screen = s == null ? "home" : s; }

        @JavascriptInterface
        public void log(String m) { Log.i(TAG, "js: " + m); }

        @JavascriptInterface
        public void toast(String m) {
            final String msg = m;
            runOnUiThread(new Runnable() {
                @Override public void run() { Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show(); }
            });
        }

        @JavascriptInterface
        public String qr(String text) { return QrUtil.encodeDataUrl(text, 760); }

        @JavascriptInterface
        public void setMode(String m) {
            pickMode = "multi".equals(m) ? "multi" : "single";
            if ("single".equals(pickMode) && picked.size() > 1) {
                while (picked.size() > 1) picked.remove(picked.size() - 1);
                sendPicked();
            }
        }

        /** Videos already on the phone, read straight from the gallery. */
        @JavascriptInterface
        public void listVideos() {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    ensurePerms(mediaPerms(), new Runnable() {
                        @Override public void run() {
                            if ("denied".equals(mediaState()) && !filesGranted()) {
                                js("wz.onVideos('[]','perm')");
                                return;
                            }
                            new Thread(new Runnable() {
                                @Override public void run() {
                                    JSONArray arr = new JSONArray();
                                    String why = "empty";
                                    try {
                                        arr = queryVideos();
                                        why = arr.length() > 0 ? "ok"
                                                : ("partial".equals(mediaState()) ? "partial" : "empty");
                                    } catch (Throwable t) {
                                        why = "err:" + t.getClass().getSimpleName();
                                    }
                                    String diag = "sdk " + Build.VERSION.SDK_INT + " · media " + mediaState() + " · files " + (filesGranted() ? "yes" : "no")
                                            + " · " + lastScan;
                                    js("wz.onVideos(" + q(arr.toString()) + "," + q(why) + "," + q(diag) + ")");
                                }
                            }).start();
                        }
                    });
                }
            });
        }

        @JavascriptInterface
        public void addVideo(final String id) {
            try {
                final long vid = Long.parseLong(id.trim());
                Uri uri = ContentUris.withAppendedId(videoCollection(), vid);
                LocalServer.Item it = describe(uri);
                it.id = vid;
                if ("single".equals(pickMode)) picked.clear();
                else if (picked.size() >= 12) { js("wz.onTooMany()"); return; }
                picked.add(it);
                sendPicked();
            } catch (Throwable t) {
                Log.w(TAG, "addVideo: " + t);
                js("wz.onPickError(" + q(t.getClass().getSimpleName()) + ")");
            }
        }

        @JavascriptInterface
        public void removeVideo(final int index) {
            if (index >= 0 && index < picked.size()) {
                picked.remove(index);
                sendPicked();
            }
        }

        @JavascriptInterface
        public void clearVideos() {
            picked.clear();
            sendPicked();
        }

        /** An online video link. The sender pulls it and re-serves it locally. */
        @JavascriptInterface
        public void addVideoUrl(final String url) {
            try {
                String u = url == null ? "" : url.trim();
                if (!u.startsWith("http://") && !u.startsWith("https://")) {
                    js("wz.onPickError('badurl')");
                    return;
                }
                LocalServer.Item it = new LocalServer.Item();
                it.remote = u;
                it.uri = "";
                it.path = "";
                it.name = nameFromUrl(u);
                it.type = typeFor(it.name);
                it.size = 0;
                for (LocalServer.Item old : picked) {
                    if (old.remote != null && old.remote.equals(u)) { sendPicked(); return; }
                }
                if ("single".equals(pickMode)) picked.clear();
                else if (picked.size() >= 12) { js("wz.onTooMany()"); return; }
                picked.add(it);
                sendPicked();
                ev("added url " + u);
            } catch (Throwable t) {
                js("wz.onPickError(" + q(t.getClass().getSimpleName()) + ")");
            }
        }

        @JavascriptInterface
        public void addVideoPath(final String path) {
            try {
                if (path == null || path.trim().isEmpty()) { js("wz.onPickError('empty')"); return; }
                File f = new File(path);
                LocalServer.Item it = new LocalServer.Item();
                it.path = f.getAbsolutePath();
                it.uri = "";
                it.name = f.getName();
                it.type = typeFor(f.getName());
                it.size = f.length();
                for (LocalServer.Item old : picked) {
                    if (old.path != null && old.path.equals(it.path)) { sendPicked(); return; }
                }
                if ("single".equals(pickMode)) picked.clear();
                else if (picked.size() >= 12) { js("wz.onTooMany()"); return; }
                picked.add(it);
                sendPicked();
            } catch (Throwable t) {
                Log.w(TAG, "addVideoPath: " + t);
                js("wz.onPickError(" + q(t.getClass().getSimpleName()) + ")");
            }
        }

        @JavascriptInterface
        public String browse(final String path) {
            JSONObject o = new JSONObject();
            try {
                String p = (path == null || path.trim().isEmpty())
                        ? Environment.getExternalStorageDirectory().getAbsolutePath() : path;
                File dir = new File(p);
                if (!dir.isDirectory()) {
                    File up = dir.getParentFile();
                    if (up != null && up.isDirectory()) dir = up;
                }
                o.put("path", dir.getAbsolutePath());
                File parent = dir.getParentFile();
                o.put("parent", parent != null && parent.canRead() ? parent.getAbsolutePath() : "");
                JSONArray dirs = new JSONArray();
                JSONArray files = new JSONArray();
                File[] kids = null;
                try { kids = dir.listFiles(); } catch (Throwable t) { kids = null; }
                if (kids == null) {
                    o.put("error", "noread");
                } else {
                    List<File> dl = new ArrayList<>();
                    List<File> fl = new ArrayList<>();
                    for (File f : kids) {
                        if (f == null || f.isHidden()) continue;
                        if (f.isDirectory()) dl.add(f);
                        else if (isVideoName(f.getName()) && f.length() > 0) fl.add(f);
                    }
                    java.util.Collections.sort(dl, new java.util.Comparator<File>() {
                        @Override public int compare(File a, File b) {
                            return a.getName().compareToIgnoreCase(b.getName());
                        }
                    });
                    java.util.Collections.sort(fl, new java.util.Comparator<File>() {
                        @Override public int compare(File a, File b) {
                            return Long.compare(b.lastModified(), a.lastModified());
                        }
                    });
                    for (File f : dl) {
                        JSONObject d = new JSONObject();
                        d.put("name", f.getName());
                        d.put("path", f.getAbsolutePath());
                        dirs.put(d);
                    }
                    for (File f : fl) {
                        JSONObject e = new JSONObject();
                        e.put("name", f.getName());
                        e.put("path", f.getAbsolutePath());
                        e.put("mb", Math.round(f.length() / 1048576.0));
                        e.put("type", typeFor(f.getName()));
                        files.put(e);
                    }
                }
                o.put("dirs", dirs);
                o.put("files", files);
            } catch (Throwable t) {
                try { o.put("error", t.getClass().getSimpleName()); } catch (Throwable ignored) { }
            }
            return o.toString();
        }

        /** The system file picker, kept as a second route. */
        @JavascriptInterface
        public void pickVideos(final int max) {
            pickMax = Math.max(1, Math.min(12, max));
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("video/*");
                    if (pickMax > 1) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    if (i.resolveActivity(getPackageManager()) == null) {
                        Intent g = new Intent(Intent.ACTION_GET_CONTENT);
                        g.addCategory(Intent.CATEGORY_OPENABLE);
                        g.setType("video/*");
                        if (pickMax > 1) g.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        if (g.resolveActivity(getPackageManager()) != null) i = g;
                    }
                    try {
                        startActivityForResult(i, REQ_PICK);
                    } catch (Throwable t) {
                        Log.w(TAG, "picker: " + t);
                        toast("picker: " + t.getClass().getSimpleName());
                        js("wz.onPickError(" + q(t.getClass().getSimpleName()) + ")");
                    }
                }
            });
        }

        @JavascriptInterface
        public void setLan(boolean on) { lanOnly = on; ev("lanOnly=" + on); }

        @JavascriptInterface
        public void openLocationSettings() {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try { startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)); }
                    catch (Throwable t) { ev("location settings " + t.getClass().getSimpleName()); }
                }
            });
        }

        @JavascriptInterface
        public void openWifiPanel() {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        startActivity(new Intent(android.provider.Settings.Panel.ACTION_WIFI));
                    } catch (Throwable t) {
                        try { startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)); }
                        catch (Throwable t2) { ev("wifi panel " + t2.getClass().getSimpleName()); }
                    }
                }
            });
        }

        @JavascriptInterface
        public void senderStart(final String mode) {
            if (picked.isEmpty() && !"screen".equals(mode)) { js("wz.onSenderFailed('nofile')"); return; }
            keepAwake(true);
            if (lanOnly) {
                hotspotInfo = "skipped (same Wi-Fi mode)";
                postToUi(new Runnable() { @Override public void run() { serve(mode, token(), "", "", "lan"); } });
                return;
            }
            String[] perms = Build.VERSION.SDK_INT >= 33
                    ? new String[]{Manifest.permission.NEARBY_WIFI_DEVICES}
                    : new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
            ensurePerms(perms, new Runnable() {
                @Override public void run() { startHotspotThenServer(mode); }
            });
        }

        @JavascriptInterface
        public void senderStop() {
            keepAwake(false);
            PlaySync.clear();
            try { stopService(new Intent(MainActivity.this, ScreenShareService.class)); } catch (Throwable ignored) { }
            try { TestPattern.stop(); } catch (Throwable ignored) { }
            try { if (screenServer != null) screenServer.stop(); } catch (Throwable ignored) { }
            try { if (server != null) server.screenPort = 0; } catch (Throwable ignored) { }
            try { DndHelper.restore(MainActivity.this); } catch (Throwable ignored) { }
            try { if (voice != null) voice.stop(); } catch (Throwable ignored) { }
            try { if (server != null) server.voicePort = 0; } catch (Throwable ignored) { }
            try { server.stop(); } catch (Throwable ignored) { }
            try { hotspot.stop(); } catch (Throwable ignored) { }
        }

        @JavascriptInterface
        public String stats() {
            int n = server == null ? 0 : server.receivers();
            return "{\"receivers\":" + n + ",\"share\":\"" + (ScreenShareService.live ? "live" : "off")
                    + "\",\"viewers\":" + (screenServer == null ? 0 : screenServer.clientCount())
                    + ",\"dnd\":\"" + DndHelper.state(MainActivity.this) + "\"}";
        }

        /** Sender: ask for the system capture dialog, then start the foreground service. */
        @JavascriptInterface
        public void startShare() {
            List<String> need = new ArrayList<>();
            need.add(Manifest.permission.RECORD_AUDIO);
            if (Build.VERSION.SDK_INT >= 33) need.add("android.permission.POST_NOTIFICATIONS");
            ensurePerms(need.toArray(new String[0]), new Runnable() {
                @Override public void run() {
                    try {
                        android.media.projection.MediaProjectionManager mpm =
                                (android.media.projection.MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
                        ev("share: asking system capture dialog");
                        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJ);
                    } catch (Throwable t) {
                        ev("share dialog failed " + t.getClass().getSimpleName());
                        js("wz.onShareError(" + q(t.getClass().getSimpleName()) + ")");
                    }
                }
            });
        }

        /** Sends a generated moving picture, no screen capture involved. */
        @JavascriptInterface
        public void startTest() {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    TestPattern.start();
                    ev("test pattern " + TestPattern.note + " " + ScreenEncoder.note);
                    js("wz.onTestState(" + q(TestPattern.note) + ")");
                }
            });
        }

        @JavascriptInterface
        public void dumpFrame() { Runnable r = ScreenShareService.dumpHook; if (r != null) r.run(); }

        @JavascriptInterface
        public void stopTest() { TestPattern.stop(); }

        @JavascriptInterface
        public void stopShare() {
            try { stopService(new Intent(MainActivity.this, ScreenShareService.class)); } catch (Throwable ignored) { }
        }

        @JavascriptInterface
        public String dndState() { return DndHelper.state(MainActivity.this); }

        @JavascriptInterface
        public String dndToggle() {
            final String[] r = {""};
            final java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
            runOnUiThread(new Runnable() {
                @Override public void run() { r[0] = DndHelper.toggle(MainActivity.this); l.countDown(); }
            });
            try { l.await(2, java.util.concurrent.TimeUnit.SECONDS); } catch (Throwable ignored) { }
            return r[0];
        }

        /** Receiver: open the live screen. */
        @JavascriptInterface
        public void watchScreen(final String host, final String port, final String vport, final String token) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        Intent p = new Intent(MainActivity.this, ScreenViewActivity.class);
                        p.putExtra(ScreenViewActivity.EX_HOST, host);
                        p.putExtra(ScreenViewActivity.EX_PORT, Integer.parseInt(port.trim()));
                        p.putExtra(ScreenViewActivity.EX_VPORT, Integer.parseInt(vport == null || vport.trim().isEmpty() ? "0" : vport.trim()));
                        p.putExtra(ScreenViewActivity.EX_TOKEN, token);
                        startActivity(p);
                        ev("watch screen " + host + ":" + port);
                    } catch (Throwable t) {
                        toast("screen: " + t.getClass().getSimpleName());
                    }
                }
            });
        }

        @JavascriptInterface
        public void scan() {
            ensurePerms(new String[]{Manifest.permission.CAMERA}, new Runnable() {
                @Override public void run() { launchScanner(); }
            });
        }

        @JavascriptInterface
        public void joinNetwork(final String ssid, final String pass) {
            if (ssid == null || ssid.isEmpty()) { js("wz.onNet(true,'')"); return; }
            String[] perms = Build.VERSION.SDK_INT >= 33
                    ? new String[]{Manifest.permission.NEARBY_WIFI_DEVICES}
                    : new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
            ensurePerms(perms, new Runnable() {
                @Override public void run() {
                    boolean wifiOn = true, locOn = true;
                    try {
                        android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager)
                                getApplicationContext().getSystemService(WIFI_SERVICE);
                        wifiOn = wm == null || wm.isWifiEnabled();
                    } catch (Throwable ignored) { }
                    try {
                        android.location.LocationManager lm = (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
                        locOn = lm == null || (Build.VERSION.SDK_INT >= 28 ? lm.isLocationEnabled() : true);
                    } catch (Throwable ignored) { }
                    ev("join pre-check wifi=" + wifiOn + " location=" + locOn);
                    if (!wifiOn) { js("wz.onNet(false,'wifioff')"); return; }
                    if (!locOn) { js("wz.onNet(false,'locoff')"); return; }
                    attemptJoin(ssid, pass, false);
                }
            });
        }

        @JavascriptInterface
        public void leaveNetwork() {
            try { joiner.release(); } catch (Throwable ignored) { }
        }

        @JavascriptInterface
        public void connect(final String ips, final int port, final String token) {
            new Thread(new Runnable() {
                @Override public void run() {
                    String bindInfo = joiner.bindToWifi();
                    ev("bindToWifi " + bindInfo);
                    List<String> hosts = new ArrayList<>();
                    String gw = joiner.gateway();
                    if (gw != null && !gw.isEmpty()) hosts.add(gw);
                    for (String ip : (ips == null ? "" : ips).split(",")) {
                        String h = ip.trim();
                        if (!h.isEmpty() && !hosts.contains(h)) hosts.add(h);
                    }
                    StringBuilder errs = new StringBuilder();
                    for (int round = 0; round < 2; round++) {
                        for (String host : hosts) {
                            try {
                                String body = httpGet("http://" + host + ":" + port + "/api/manifest?t=" + token, 3500);
                                if (body != null && body.contains("\"items\"")) {
                                    recvInfo = "ok " + host + ":" + port;
                                    ev("connect ok " + host + ":" + port);
                                    js("wz.onManifest(" + q(body) + "," + q(host) + ")");
                                    return;
                                }
                                errs.append(host).append(":nobody ");
                            } catch (Throwable t) {
                                errs.append(host).append(':').append(t.getClass().getSimpleName()).append(' ');
                            }
                        }
                    }
                    recvInfo = "failed (" + bindInfo + ") " + errs;
                    ev("connect failed " + errs);
                    js("wz.onConnectFailed(" + q(errs.toString()) + ")");
                }
            }).start();
        }

        /** Host: open the picked file and start publishing its playback state. */
        @JavascriptInterface
        public void startShow() {
            if (picked.isEmpty()) { js("wz.onSenderFailed('nofile')"); return; }
            final LocalServer.Item it = picked.get(0);
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        Intent p = new Intent(MainActivity.this, PlayerActivity.class);
                        p.putExtra(PlayerActivity.EXTRA_MODE, "host");
                        p.putExtra(PlayerActivity.EXTRA_INDEX, 0);
                        p.putExtra(PlayerActivity.EXTRA_VPORT, server == null ? 0 : server.voicePort);
                        p.putExtra(PlayerActivity.EXTRA_TITLE, it.name);
                        String u = (it.path != null && !it.path.isEmpty())
                                ? Uri.fromFile(new File(it.path)).toString() : it.uri;
                        p.putExtra(PlayerActivity.EXTRA_URL, u);
                        startActivity(p);
                        ev("host show item 0");
                    } catch (Throwable t) {
                        toast("player: " + t.getClass().getSimpleName());
                    }
                }
            });
        }

        /** Receiver: follow the host. No controls, just watch. */
        @JavascriptInterface
        public void watch(final String base, final String stateUrl) {
            watchFull(base, stateUrl, "", "", "");
        }

        @JavascriptInterface
        public void watchFull(final String base, final String stateUrl, final String host,
                              final String vport, final String token) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        Intent p = new Intent(MainActivity.this, PlayerActivity.class);
                        p.putExtra(PlayerActivity.EXTRA_MODE, "guest");
                        p.putExtra(PlayerActivity.EXTRA_BASE, base);
                        p.putExtra(PlayerActivity.EXTRA_STATE, stateUrl);
                        p.putExtra(PlayerActivity.EXTRA_HOST, host);
                        p.putExtra(PlayerActivity.EXTRA_TOKEN, token);
                        int vp = 0;
                        try { vp = Integer.parseInt(vport == null ? "0" : vport.trim()); } catch (Throwable ignored) { }
                        p.putExtra(PlayerActivity.EXTRA_VPORT, vp);
                        startActivity(p);
                        ev("guest watch " + stateUrl);
                    } catch (Throwable t) {
                        toast("player: " + t.getClass().getSimpleName());
                    }
                }
            });
        }

        @JavascriptInterface
        public void play(final String url, final String title) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    try {
                        Intent p = new Intent(MainActivity.this, PlayerActivity.class);
                        p.putExtra(PlayerActivity.EXTRA_URL, url);
                        p.putExtra(PlayerActivity.EXTRA_TITLE, title);
                        startActivity(p);
                    } catch (Throwable t) {
                        toast("player: " + t.getClass().getSimpleName());
                    }
                }
            });
        }
    }

    // ---------------------------------------------------------------- sender

    private void startHotspotThenServer(final String mode) {
        postToUi(new Runnable() {
            @Override public void run() { beginHotspot(mode); }
        });
    }

    private void beginHotspot(final String mode) {
        final String token = token();
        final boolean[] done = {false};
        final android.os.Handler h = new android.os.Handler(getMainLooper());
        final Runnable fallback = new Runnable() {
            @Override public void run() {
                if (done[0]) return;
                done[0] = true;
                hotspotInfo = "timeout 15s -> lan";
                ev("hotspot timed out, falling back to the current network");
                serve(mode, token, "", "", "lan");
            }
        };
        h.postDelayed(fallback, 15000);
        hotspot.start(new HotspotManager.Callback() {
            @Override public void onReady(final String ssid, final String password) {
                if (done[0]) { try { hotspot.stop(); } catch (Throwable ignored) { } ev("late hotspot closed"); return; }
                done[0] = true;
                h.removeCallbacks(fallback);
                hotspotInfo = "ready ssid=" + ssid;
                ev("hotspot ready ssid=" + ssid);
                h.postDelayed(new Runnable() {
                    @Override public void run() { serve(mode, token, ssid, password, "hotspot"); }
                }, 1500);
            }
            @Override public void onFailed(String reason) {
                if (done[0]) return;
                done[0] = true;
                h.removeCallbacks(fallback);
                hotspotInfo = "failed " + reason + " -> lan";
                ev("hotspot unavailable: " + reason);
                serve(mode, token, "", "", "lan");
            }
        });
    }

    private void serve(String mode, String token, String ssid, String password, String net) {
        try {
            PlaySync.clear();
            int port = server.start(picked, mode, token);
            try {
                int vp = voice.start(token);
                server.voicePort = vp;
                ev("voice port=" + vp);
            } catch (Throwable t) {
                server.voicePort = 0;
                ev("voice failed " + t.getClass().getSimpleName());
            }
            server.screenPort = 0;
            if ("screen".equals(mode)) {
                try {
                    if (screenServer != null) screenServer.stop();
                    screenServer = new ScreenServer();
                    server.screenPort = screenServer.start(token);
                    ev("screen port=" + server.screenPort);
                } catch (Throwable t) {
                    ev("screen server failed " + t.getClass().getSimpleName());
                    throw t;
                }
            }
            List<String> ips = LocalServer.localIpv4();
            String ipCsv = android.text.TextUtils.join(",", ips);
            ev("serve net=" + net + " port=" + port + " ips=" + ipCsv);
            String payload = "WOTCHZ1|" + mode + "|" + token + "|" + port + "|" + ipCsv + "|"
                    + URLEncoder.encode(ssid == null ? "" : ssid, "UTF-8") + "|"
                    + URLEncoder.encode(password == null ? "" : password, "UTF-8");
            JSONObject o = new JSONObject();
            o.put("ok", true);
            o.put("mode", mode);
            o.put("port", port);
            o.put("ip", ips.isEmpty() ? "" : ips.get(0));
            o.put("ips", ipCsv);
            o.put("ssid", ssid == null ? "" : ssid);
            o.put("pass", password == null ? "" : password);
            o.put("net", net);
            o.put("payload", payload);
            o.put("qr", QrUtil.encodeDataUrl(payload, 760));
            o.put("model", deviceName());
            js("wz.onSenderReady(" + o.toString() + ")");
        } catch (Throwable t) {
            Log.w(TAG, "serve: " + t);
            keepAwake(false);
            js("wz.onSenderFailed(" + q(t.getClass().getSimpleName()) + ")");
        }
    }

    private static String token() {
        String abc = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        Random r = new Random();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) sb.append(abc.charAt(r.nextInt(abc.length())));
        return sb.toString();
    }

    // ---------------------------------------------------------------- picker

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PROJ) {
            ev("share dialog result code=" + resultCode + " data=" + (data != null));
            if (resultCode != RESULT_OK || data == null) { js("wz.onShareError('cancel')"); return; }
            try {
                Intent si = new Intent(this, ScreenShareService.class).setAction(ScreenShareService.ACTION_START);
                si.putExtra("rc", resultCode);
                si.putExtra("data", data);
                ContextCompat.startForegroundService(this, si);
                js("wz.onShareStarted()");
                final android.os.Handler hh = new android.os.Handler(getMainLooper());
                hh.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (ScreenShareService.live) {
                            ev("share live " + ScreenShareService.info + " audio " + ScreenShareService.audioInfo);
                            moveTaskToBack(true);
                        } else {
                            ev("share not live: " + ScreenShareService.info + " " + ScreenShareService.error);
                            js("wz.onShareError(" + q(ScreenShareService.error.isEmpty() ? "notlive" : ScreenShareService.error) + ")");
                        }
                    }
                }, 1400);
            } catch (Throwable t) {
                ev("share start failed " + t);
                js("wz.onShareError(" + q(t.getClass().getSimpleName()) + ")");
            }
            return;
        }
        if (requestCode == REQ_PICK) {
            ev("picker result code=" + resultCode + " data=" + (data != null));
            if (resultCode != RESULT_OK) { js("wz.onPickCancel()"); return; }
            if (data == null) { js("wz.onPickError('nodata')"); return; }
            List<Uri> uris = new ArrayList<>();
            try {
                ClipData clip = data.getClipData();
                if (clip != null) {
                    for (int i = 0; i < clip.getItemCount() && uris.size() < 12; i++) {
                        Uri u = clip.getItemAt(i).getUri();
                        if (u != null) uris.add(u);
                    }
                } else if (data.getData() != null) {
                    uris.add(data.getData());
                }
            } catch (Throwable t) {
                Log.w(TAG, "pick result: " + t);
            }
            if (uris.isEmpty()) { js("wz.onPickError('empty')"); return; }
            picked.clear();
            for (Uri u : uris) {
                try {
                    getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Throwable ignored) { }
                try {
                    picked.add(describe(u));
                } catch (Throwable t) {
                    Log.w(TAG, "describe: " + t);
                }
            }
            ev("picker picked " + picked.size());
            if (picked.isEmpty()) { js("wz.onPickError('unreadable')"); return; }
            sendPicked();
        }
    }

    private LocalServer.Item describe(Uri uri) {
        LocalServer.Item it = new LocalServer.Item();
        it.uri = uri.toString();
        it.name = "video";
        it.type = "video/mp4";
        String t = null;
        try { t = getContentResolver().getType(uri); } catch (Throwable ignored) { }
        if (t != null && t.startsWith("video/")) it.type = t;
        Cursor c = null;
        try {
            c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null);
            if (c != null && c.moveToFirst()) {
                if (!c.isNull(0)) it.name = c.getString(0);
                if (!c.isNull(1)) it.size = c.getLong(1);
            }
        } catch (Throwable ignored) {
        } finally { if (c != null) c.close(); }
        if (it.size <= 0) {
            try {
                android.content.res.AssetFileDescriptor afd = getContentResolver().openAssetFileDescriptor(uri, "r");
                if (afd != null) { it.size = afd.getLength(); afd.close(); }
            } catch (Throwable ignored) { }
        }
        if (it.name != null) {
            String lower = it.name.toLowerCase(Locale.US);
            if (it.type.equals("video/mp4") && lower.endsWith(".mkv")) it.type = "video/x-matroska";
            else if (it.type.equals("video/mp4") && lower.endsWith(".webm")) it.type = "video/webm";
        }
        return it;
    }

    /** Some phones build their hotspot as WPA3, so retry once with that. */
    private void attemptJoin(final String ssid, final String pass, final boolean wpa3) {
        ev("join " + ssid + " wpa3=" + wpa3 + " (15 s limit)");
        joiner.join(ssid, pass, wpa3, new WifiJoiner.Callback() {
            @Override public void onConnected() { ev("join ok gw=" + joiner.gateway()); js("wz.onNet(true,'')"); }
            @Override public void onFailed(String reason) {
                ev("join failed " + reason);
                js("wz.onNet(false," + q(reason) + ")");
            }
        });
    }

    // ---------------------------------------------------------------- gallery

    private static String[] mediaPerms() {
        if (Build.VERSION.SDK_INT >= 34) {
            return new String[]{Manifest.permission.READ_MEDIA_VIDEO, PERM_MEDIA_PARTIAL};
        }
        if (Build.VERSION.SDK_INT >= 33) return new String[]{Manifest.permission.READ_MEDIA_VIDEO};
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    private static Uri videoCollection() {
        if (Build.VERSION.SDK_INT >= 29) return MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
        return MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
    }

    private static final String[] VIDEO_EXT = {
            ".mp4", ".mkv", ".webm", ".avi", ".mov", ".3gp", ".m4v", ".ts", ".flv", ".wmv", ".mpg", ".mpeg"
    };

    private static boolean isVideoName(String n) {
        if (n == null) return false;
        String l = n.toLowerCase(Locale.US);
        for (String e : VIDEO_EXT) if (l.endsWith(e)) return true;
        return false;
    }

    private static String nameFromUrl(String u) {
        try {
            String p = u;
            int qm = p.indexOf('?');
            if (qm > 0) p = p.substring(0, qm);
            int slash = p.lastIndexOf('/');
            String last = slash >= 0 ? p.substring(slash + 1) : p;
            try { last = URLDecoder.decode(last, "UTF-8"); } catch (Throwable ignored) { }
            if (last.isEmpty()) last = "video.mp4";
            if (last.length() > 60) last = last.substring(0, 60);
            return last;
        } catch (Throwable t) {
            return "video.mp4";
        }
    }

    private static String typeFor(String n) {
        String l = n == null ? "" : n.toLowerCase(Locale.US);
        if (l.endsWith(".mkv")) return "video/x-matroska";
        if (l.endsWith(".webm")) return "video/webm";
        if (l.endsWith(".avi")) return "video/x-msvideo";
        if (l.endsWith(".mov")) return "video/quicktime";
        if (l.endsWith(".3gp")) return "video/3gpp";
        if (l.endsWith(".ts")) return "video/mp2t";
        if (l.endsWith(".flv")) return "video/x-flv";
        if (l.endsWith(".wmv")) return "video/x-ms-wmv";
        if (l.endsWith(".mpg") || l.endsWith(".mpeg")) return "video/mpeg";
        return "video/mp4";
    }

    /** Videos found by walking the usual folders. Works even when MediaStore has not indexed them. */
    private int scanFolders(JSONArray arr, java.util.Set<String> seenKey) {
        String root = Environment.getExternalStorageDirectory().getAbsolutePath();
        String[] rels = {
                "DCIM", "DCIM/Camera", "Movies", "Download", "Downloads", "Pictures",
                "WhatsApp/Media/WhatsApp Video", "WhatsApp/Media/WhatsApp Video/Sent",
                "Telegram/Telegram Video", "Snapchat", "Instagram",
                "Android/media/org.telegram.messenger/Telegram/Telegram Video"
        };
        int added = 0;
        for (String rel : rels) {
            File d = new File(root, rel);
            added += scanOne(d, arr, seenKey, 2);
        }
        return added;
    }

    private int scanOne(File dir, JSONArray arr, java.util.Set<String> seenKey, int depth) {
        if (dir == null || depth < 0 || !dir.isDirectory()) return 0;
        File[] kids;
        try { kids = dir.listFiles(); } catch (Throwable t) { return 0; }
        if (kids == null) return 0;
        int added = 0;
        for (File f : kids) {
            if (f == null || f.isHidden()) continue;
            try {
                if (f.isDirectory()) {
                    if (depth > 0) added += scanOne(f, arr, seenKey, depth - 1);
                } else if (isVideoName(f.getName()) && f.length() > 0) {
                    String key = f.getName() + ":" + f.length();
                    if (!seenKey.add(key)) continue;
                    JSONObject o = new JSONObject();
                    o.put("name", f.getName());
                    o.put("path", f.getAbsolutePath());
                    o.put("size", f.length());
                    o.put("mb", Math.round(f.length() / 1048576.0));
                    o.put("type", typeFor(f.getName()));
                    arr.put(o);
                    added++;
                }
            } catch (Throwable ignored) { }
        }
        return added;
    }

    private String lastScan = "";

    private JSONArray queryVideos() {
        JSONArray arr = new JSONArray();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        java.util.Set<String> seenKey = new java.util.HashSet<>();
        List<Uri> targets = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 29) {
            targets.add(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL));
            targets.add(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY));
        } else {
            targets.add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
        }
        for (Uri base : targets) {
            Cursor c = null;
            try {
                String[] proj = {
                        MediaStore.Video.Media._ID,
                        MediaStore.Video.Media.DISPLAY_NAME,
                        MediaStore.Video.Media.SIZE,
                        MediaStore.Video.Media.MIME_TYPE
                };
                c = getContentResolver().query(base, proj, null, null,
                        MediaStore.Video.Media.DATE_ADDED + " DESC");
                if (c == null) continue;
                int iId = c.getColumnIndex(MediaStore.Video.Media._ID);
                int iName = c.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME);
                int iSize = c.getColumnIndex(MediaStore.Video.Media.SIZE);
                int iType = c.getColumnIndex(MediaStore.Video.Media.MIME_TYPE);
                if (iId < 0) continue;
                while (c.moveToNext() && arr.length() < 400) {
                    try {
                        long id = c.getLong(iId);
                        if (!seen.add(id)) continue;
                        long size = iSize >= 0 && !c.isNull(iSize) ? c.getLong(iSize) : 0;
                        JSONObject o = new JSONObject();
                        o.put("id", String.valueOf(id));
                        o.put("name", iName >= 0 && !c.isNull(iName) ? c.getString(iName) : "video");
                        o.put("size", size);
                        o.put("mb", Math.round(size / 1048576.0));
                        o.put("type", iType >= 0 && !c.isNull(iType) ? c.getString(iType) : "video/mp4");
                        seenKey.add(o.optString("name") + ":" + size);
                        arr.put(o);
                    } catch (Throwable ignored) { }
                }
            } catch (Throwable t) {
                Log.w(TAG, "queryVideos " + base + ": " + t.getClass().getSimpleName() + " " + t.getMessage());
            } finally {
                if (c != null) c.close();
            }
        }
        if (arr.length() == 0) {
            // Some ROMs keep the video table empty; fall back to the file index.
            Cursor f = null;
            try {
                Uri files = MediaStore.Files.getContentUri("external");
                String[] proj = {MediaStore.Files.FileColumns._ID,
                        MediaStore.Files.FileColumns.DISPLAY_NAME,
                        MediaStore.Files.FileColumns.SIZE,
                        MediaStore.Files.FileColumns.MIME_TYPE};
                String sel = MediaStore.Files.FileColumns.MEDIA_TYPE + "=" + MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO;
                f = getContentResolver().query(files, proj, sel, null,
                        MediaStore.Files.FileColumns.DATE_ADDED + " DESC");
                if (f != null) {
                    int iId = f.getColumnIndex(MediaStore.Files.FileColumns._ID);
                    int iName = f.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME);
                    int iSize = f.getColumnIndex(MediaStore.Files.FileColumns.SIZE);
                    int iType = f.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE);
                    while (f.moveToNext() && arr.length() < 400) {
                        try {
                            long size = iSize >= 0 && !f.isNull(iSize) ? f.getLong(iSize) : 0;
                            JSONObject o = new JSONObject();
                            o.put("id", String.valueOf(f.getLong(iId)));
                            o.put("name", iName >= 0 && !f.isNull(iName) ? f.getString(iName) : "video");
                            o.put("size", size);
                            o.put("mb", Math.round(size / 1048576.0));
                            o.put("type", iType >= 0 && !f.isNull(iType) ? f.getString(iType) : "video/mp4");
                            seenKey.add(o.optString("name") + ":" + size);
                            arr.put(o);
                        } catch (Throwable ignored) { }
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "queryVideos files fallback: " + t.getClass().getSimpleName());
            } finally {
                if (f != null) f.close();
            }
        }
        int media = arr.length();
        int extra = 0;
        try { extra = scanFolders(arr, seenKey); } catch (Throwable t) { Log.w(TAG, "scan " + t); }
        lastScan = "store " + media + " · folders " + extra;
        ev("queryVideos " + lastScan);
        Log.i(TAG, "queryVideos found " + arr.length() + " (" + lastScan + ")");
        return arr;
    }

    private void sendPicked() {
        JSONArray arr = new JSONArray();
        for (LocalServer.Item it : picked) {
            try {
                JSONObject o = new JSONObject();
                o.put("name", it.name);
                o.put("size", it.size);
                o.put("type", it.type);
                o.put("mb", Math.round(it.size / 1048576.0));
                o.put("id", it.id);
                if (it.path != null && !it.path.isEmpty()) o.put("path", it.path);
                arr.put(o);
            } catch (Exception ignored) { }
        }
        js("wz.onPicked(" + q(arr.toString()) + ")");
    }

    // ---------------------------------------------------------------- scanner

    private void launchScanner() {
        pickingQr = true;
        postToUi(new Runnable() {
            @Override public void run() { doLaunchScanner(); }
        });
    }

    private void doLaunchScanner() {
        try {
            ScanOptions options = new ScanOptions();
            options.setDesiredBarcodeFormats(ScanOptions.QR_CODE);
            options.setPrompt(getString(com.wotchz.app.R.string.app_name));
            options.setBeepEnabled(false);
            options.setOrientationLocked(true);
            options.setBarcodeImageEnabled(false);
            options.setCaptureActivity(com.journeyapps.barcodescanner.CaptureActivity.class);
            scanLauncher.launch(options);
        } catch (Throwable t) {
            js("wz.onScan('')");
        }
    }

    private final androidx.activity.result.ActivityResultLauncher<ScanOptions> scanLauncher =
            registerForActivityResult(new ScanContract(), result -> {
                String text = result == null ? null : result.getContents();
                js("wz.onScan(" + q(text == null ? "" : text) + ")");
            });

    // ---------------------------------------------------------------- http

    private static String httpGet(String url, int timeoutMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setRequestProperty("Accept", "application/json");
        try {
            int code = c.getResponseCode();
            if (code != 200) return null;
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            in.close();
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }
}
