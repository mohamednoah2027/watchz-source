/*
 * watchz - DndHelper.java
 *
 * Small helper for Do Not Disturb, so calls and notifications do not pop over the
 * shared screen.
 */
package com.wotchz.app;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;

/** Do Not Disturb helper: alarms only while sharing, put back afterwards. */
public class DndHelper {
    private static NotificationManager nm(Context c) {
        return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    public static boolean hasAccess(Context c) {
        try { return nm(c).isNotificationPolicyAccessGranted(); } catch (Throwable t) { return false; }
    }

    public static boolean isOn(Context c) {
        try {
            int f = nm(c).getCurrentInterruptionFilter();
            return f == NotificationManager.INTERRUPTION_FILTER_ALARMS
                    || f == NotificationManager.INTERRUPTION_FILTER_NONE;
        } catch (Throwable t) { return false; }
    }

    /** "on", "off" or "noaccess". */
    public static String state(Context c) {
        if (!hasAccess(c)) return "noaccess";
        return isOn(c) ? "on" : "off";
    }

    public static boolean enable(Context c) {
        try {
            if (!hasAccess(c)) return false;
            SharedPreferences sp = c.getSharedPreferences("wotchz", Context.MODE_PRIVATE);
            if (!isOn(c)) {
                sp.edit().putInt("dnd_prev", nm(c).getCurrentInterruptionFilter()).apply();
                nm(c).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS);
            }
            return true;
        } catch (Throwable t) { return false; }
    }

    /** Only undoes what this app switched on. */
    public static void restore(Context c) {
        try {
            SharedPreferences sp = c.getSharedPreferences("wotchz", Context.MODE_PRIVATE);
            int prev = sp.getInt("dnd_prev", -1);
            if (prev >= 0 && hasAccess(c)) {
                nm(c).setInterruptionFilter(prev == 0 ? NotificationManager.INTERRUPTION_FILTER_ALL : prev);
            }
            sp.edit().remove("dnd_prev").apply();
        } catch (Throwable ignored) { }
    }

    public static void openAccess(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Throwable t) {
            try {
                Intent i = new Intent(Settings.ACTION_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
            } catch (Throwable ignored) { }
        }
    }

    /** Turn on if allowed, restore if already on by us, or open the access screen. Returns the new state. */
    public static String toggle(Context c) {
        if (!hasAccess(c)) { openAccess(c); return "noaccess"; }
        if (isOn(c)) { restore(c); return state(c); }
        enable(c);
        return state(c);
    }
}
