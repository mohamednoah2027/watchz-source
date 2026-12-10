/*
 * watchz RN - shared engine: ViewerKeepAlive.java
 *
 * Keeps the viewer awake (same code as the Java app, language from Lang.code()).
 */
package com.wotchz.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** Keeps the receiver's connection alive while the user uses other apps. Tapping the notification returns to the stream. */
public class ViewerKeepAlive extends Service {
    private static final String CH = "wotchz_view";

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent in, int flags, int id) {
        boolean ar = "ar".equals(Lang.code());
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CH, "watchz stream", NotificationManager.IMPORTANCE_LOW));
        Intent back = new Intent(this, ScreenViewActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 1, back, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        Notification n = nb.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(ar ? "watchz: أنت في بث" : "watchz: you're in a stream")
                .setContentText(ar ? "اضغط للرجوع للبث" : "Tap to return to the stream")
                .setContentIntent(pi).setOngoing(true).build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK;
                if (Build.VERSION.SDK_INT >= 30 && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                    type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
                startForeground(42, n, type);
            }
            else startForeground(42, n);
        } catch (Throwable t) { stopSelf(); }
        return START_NOT_STICKY;
    }
}
