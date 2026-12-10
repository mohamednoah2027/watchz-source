/*
 * watchz - WifiJoiner.java
 *
 * On the guest side: joins the host's Wi-Fi network automatically (Android 10+).
 */
package com.wotchz.app;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/** Receiver side: joins the sender's own Wi-Fi network straight from the QR code. */
public class WifiJoiner {

    private static final String TAG = "wotchz-join";

    public interface Callback {
        void onConnected();
        void onFailed(String reason);
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ConnectivityManager.NetworkCallback callback;
    private Network bound;
    private volatile String gateway = "";
    private volatile long joinStart = 0;

    private static String gatewayOf(ConnectivityManager cm, Network n) {
        try {
            android.net.LinkProperties lp = cm.getLinkProperties(n);
            if (lp != null) {
                for (android.net.RouteInfo r : lp.getRoutes()) {
                    if (r.isDefaultRoute() && r.getGateway() instanceof java.net.Inet4Address) {
                        return r.getGateway().getHostAddress();
                    }
                }
            }
        } catch (Throwable ignored) { }
        return "";
    }

    /** After a manual join (or on a shared Wi-Fi), force this app's traffic onto the Wi-Fi network instead of mobile data. */
    public String bindToWifi() {
        ConnectivityManager cm = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return "nocm";
        try {
            if (bound != null) return "already-bound gw=" + gateway;
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities c = cm.getNetworkCapabilities(n);
                if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    boolean ok = cm.bindProcessToNetwork(n);
                    bound = n;
                    String g = gatewayOf(cm, n);
                    if (!g.isEmpty()) gateway = g;
                    return "bound=" + ok + " gw=" + g;
                }
            }
            return "no-wifi-network";
        } catch (Throwable t) {
            return "bind-err " + t.getClass().getSimpleName();
        }
    }

    public String gateway() { return gateway; }

    public WifiJoiner(Context ctx) {
        this.app = ctx.getApplicationContext();
    }

    public boolean isSupported() { return Build.VERSION.SDK_INT >= 29; }

    public void join(final String ssid, final String password, final Callback cb) {
        join(ssid, password, false, cb);
    }

    public void join(final String ssid, final String password, final boolean wpa3, final Callback cb) {
        if (!isSupported()) { cb.onFailed("manual"); return; }
        final ConnectivityManager cm = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) { cb.onFailed("nonet"); return; }
        release();
        gateway = "";
        joinStart = System.currentTimeMillis();
        try {
            WifiNetworkSpecifier.Builder b = new WifiNetworkSpecifier.Builder().setSsid(ssid);
            if (password != null && password.length() >= 8) {
                if (wpa3 && Build.VERSION.SDK_INT >= 30) b.setWpa3Passphrase(password);
                else b.setWpa2Passphrase(password);
            }
            NetworkRequest req = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .setNetworkSpecifier(b.build())
                    .build();
            callback = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network network) {
                    try { cm.bindProcessToNetwork(network); } catch (Throwable ignored) { }
                    bound = network;
                    try {
                        android.net.LinkProperties lp = cm.getLinkProperties(network);
                        if (lp != null) {
                            for (android.net.RouteInfo r : lp.getRoutes()) {
                                if (r.isDefaultRoute() && r.getGateway() instanceof java.net.Inet4Address) {
                                    gateway = r.getGateway().getHostAddress();
                                    break;
                                }
                            }
                        }
                    } catch (Throwable ignored) { }
                    main.post(new Runnable() { @Override public void run() { cb.onConnected(); } });
                }

                @Override public void onUnavailable() {
                    main.post(new Runnable() { @Override public void run() { cb.onFailed("unavailable " + (System.currentTimeMillis() - joinStart) + "ms"); } });
                }

                @Override public void onLost(Network network) {
                    bound = null;
                }
            };
            cm.requestNetwork(req, callback, main, 15000);
        } catch (SecurityException se) {
            cb.onFailed("perm");
        } catch (Throwable t) {
            Log.w(TAG, "join " + t);
            cb.onFailed(t.getClass().getSimpleName());
        }
    }

    public void release() {
        ConnectivityManager cm = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        try {
            if (cm != null && callback != null) cm.unregisterNetworkCallback(callback);
        } catch (Throwable ignored) { }
        callback = null;
        try { if (cm != null) cm.bindProcessToNetwork(null); } catch (Throwable ignored) { }
        bound = null;
    }
}
