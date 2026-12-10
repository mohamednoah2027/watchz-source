/*
 * watchz - HotspotManager.java
 *
 * Starts and stops the phone's own Wi-Fi hotspot (Android 13+ API), so guests can
 * join with no router.
 */
package com.wotchz.app;

import android.content.Context;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/** Sender side: turns the phone into its own Wi-Fi network so no router is needed. */
public class HotspotManager {

    private static final String TAG = "wotchz-hotspot";

    public interface Callback {
        void onReady(String ssid, String password);
        void onFailed(String reason);
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WifiManager.LocalOnlyHotspotReservation reservation;

    public HotspotManager(Context ctx) {
        this.app = ctx.getApplicationContext();
    }

    public boolean isActive() { return reservation != null; }

    public void start(final Callback cb) {
        if (Build.VERSION.SDK_INT < 26) { cb.onFailed("unsupported"); return; }
        WifiManager wm = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
        if (wm == null) { cb.onFailed("nowifi"); return; }
        try {
            wm.startLocalOnlyHotspot(new WifiManager.LocalOnlyHotspotCallback() {
                @Override public void onStarted(WifiManager.LocalOnlyHotspotReservation res) {
                    reservation = res;
                    try {
                        WifiConfiguration cfg = res.getWifiConfiguration();
                        String ssid = cfg == null ? null : cfg.SSID;
                        String pass = cfg == null ? null : cfg.preSharedKey;
                        if (ssid != null && ssid.length() >= 2 && ssid.startsWith("\"") && ssid.endsWith("\"")) {
                            ssid = ssid.substring(1, ssid.length() - 1);
                        }
                        if ((ssid == null || ssid.isEmpty()) && Build.VERSION.SDK_INT >= 30) {
                            try {
                                android.net.wifi.SoftApConfiguration sc = res.getSoftApConfiguration();
                                if (sc != null) { ssid = sc.getSsid(); pass = sc.getPassphrase(); }
                            } catch (Throwable ignored) { }
                        }
                        cb.onReady(ssid == null ? "" : ssid, pass == null ? "" : pass);
                    } catch (Throwable t) {
                        cb.onFailed("config");
                    }
                }

                @Override public void onStopped() {
                    Log.i(TAG, "hotspot stopped");
                }

                @Override public void onFailed(int reason) {
                    Log.w(TAG, "hotspot failed " + reason);
                    cb.onFailed("code" + reason);
                }
            }, main);
        } catch (SecurityException se) {
            cb.onFailed("perm");
        } catch (Throwable t) {
            Log.w(TAG, "hotspot throw " + t);
            cb.onFailed(t.getClass().getSimpleName());
        }
    }

    public void stop() {
        try {
            if (reservation != null) reservation.close();
        } catch (Throwable ignored) { }
        reservation = null;
    }
}
