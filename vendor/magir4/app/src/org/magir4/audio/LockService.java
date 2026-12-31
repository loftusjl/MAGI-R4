package org.magir4.audio;

import android.graphics.drawable.Icon;
import android.graphics.Bitmap;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.provider.Settings;
import android.util.Log;

/**
 * Puts the chosen lock screen up as the display turns off, so it is already there when it comes back on. Runs only
 * while a MAGI-R4 lock screen is chosen.
 *
 * @remarks Starting a screen from the background needs "Display over other apps": ours by our signature.
 */
public final class LockService extends Service {
    static final String OFF = "off";

    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            if (OFF.equals(style(c)) || !Settings.canDrawOverlays(c)) return;
            try {
                c.startActivity(new Intent(c, LockActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            } catch (RuntimeException e) {
                Log.w("Magir4Lock", "Could not show the lock screen", e);
            }
        }
    };

    /** @returns the chosen {@link LockView} style, or {@link #OFF} for none. */
    static String style(Context c) {
        String chosen = Device.get("lock", OFF);
        // M4RT33 was removed: still a MAGI-R4 lock screen
        return LockView.DECK.equals(chosen) && !Deck.available(c) ? LockView.CAGE : chosen;
    }

    /** Starts or stops the service to match the choice. */
    static void sync(Context c) {
        Intent service = new Intent(c, LockService.class);
        if (OFF.equals(style(c))) c.stopService(service);
        else c.startForegroundService(service);
    }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(
                new NotificationChannel("lock", "Lock screen", NotificationManager.IMPORTANCE_MIN));
        startForeground(1, new Notification.Builder(this, "lock")
                // a running service needs a notification; an empty icon keeps it out of the top bar, where it was a
                // second blank plate beside the date
                .setSmallIcon(Icon.createWithBitmap(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)))
                .setContentTitle("MAGI-R4 lock screen is on").build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        return START_STICKY;
    }

    @Override public void onDestroy() {
        unregisterReceiver(screenOff);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
