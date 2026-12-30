package org.magir4.audio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import java.io.IOException;

/**
 * Runs only while our icon pack is in use: redraws it when apps come, go or change. Android does not tell an app that
 * is not running.
 */
public final class IconService extends Service {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable redraw = () -> redraw(getApplicationContext());
    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            String changed = intent.getData() == null ? "" : intent.getData().getSchemeSpecificPart();
            if (IconPacks.OURS.equals(changed)) return;
            main.removeCallbacks(redraw);
            main.postDelayed(redraw, 10000);   // an update is a removal and an addition: draw once, after
        }
    };

    static void sync(Context c) {
        Intent service = new Intent(c, IconService.class);
        if (IconPacks.drawn(c)) c.startForegroundService(service);
        else c.stopService(service);
    }

    private static void redraw(Context app) {
        new Thread(() -> {
            try {
                if (IconPacks.drawn(app) && !IconPacks.current(app)) {
                    IconPacks.apply(app, IconPacks.choice(app), IconPacks.pack(app), IconPacks.tinted(app));
                }
            } catch (IOException | RuntimeException e) {
                Log.w("Magir4Icons", "could not redraw the icons", e);
            }
        }).start();
    }

    @Override public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("icons", "Icon style", NotificationManager.IMPORTANCE_MIN));
        startForeground(2, new Notification.Builder(this, "icons").setSmallIcon(R.drawable.ic_themes)
                .setContentTitle("MAGI-R4 icons are kept up to date").build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        IntentFilter filter = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addDataScheme("package");
        registerReceiver(packages, filter);
        main.post(redraw);   // anything that changed while we were not running
    }

    /** A new theme: the frames are drawn in its colours. */
    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        main.removeCallbacks(redraw);
        main.postDelayed(redraw, 5000);
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        return START_STICKY;
    }

    @Override public void onDestroy() {
        main.removeCallbacks(redraw);
        unregisterReceiver(packages);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
