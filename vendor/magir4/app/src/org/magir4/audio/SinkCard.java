package org.magir4.audio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemProperties;
import android.util.Log;

/**
 * Bluetooth receiver: Android's media card for what the phone is playing. The stack keeps a media session for the phone
 * but posts no notification, and Android draws the card from one. Runs only while the R4 is a receiver.
 */
public final class SinkCard extends Service {
    private static final String CHANNEL = "sink", TAG = "Magir4Sink";
    private static final int ID = 7;
    private static final long RETRY_MS = 3000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable connect = this::connect;
    private MediaBrowser browser;
    private MediaController controller;

    private final MediaController.Callback changes = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata metadata) {
            show();
        }

        @Override public void onPlaybackStateChanged(PlaybackState state) {
            show();
        }
    };

    /** Starts or stops the service to match the working mode. */
    static void sync(Context c) {
        Intent service = new Intent(c, SinkCard.class);
        if ("1".equals(SystemProperties.get("sys.magi.bt_sink"))) c.startForegroundService(service);
        else c.stopService(service);
    }

    @Override public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Bluetooth receiver", NotificationManager.IMPORTANCE_LOW));
        startForeground(ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        connect();
    }

    /** Bluetooth restarts as the mode changes, so a refused or lost connection is tried again. */
    private void connect() {
        drop();
        browser = new MediaBrowser(this, new ComponentName("com.android.bluetooth",
                "com.android.bluetooth.avrcpcontroller.BluetoothMediaBrowserService"),
                new MediaBrowser.ConnectionCallback() {
                    @Override public void onConnected() {
                        controller = new MediaController(SinkCard.this, browser.getSessionToken());
                        controller.registerCallback(changes, handler);
                        show();
                    }

                    @Override public void onConnectionSuspended() {
                        retry();
                    }

                    @Override public void onConnectionFailed() {
                        retry();
                    }
                }, null);
        browser.connect();
    }

    private void retry() {
        drop();
        show();
        handler.removeCallbacks(connect);
        handler.postDelayed(connect, RETRY_MS);
    }

    private void drop() {
        if (controller != null) controller.unregisterCallback(changes);
        controller = null;
        if (browser != null) browser.disconnect();
        browser = null;
    }

    private void show() {
        getSystemService(NotificationManager.class).notify(ID, build());
    }

    /** The card once the phone says what it is playing, a plain line until then. */
    private Notification build() {
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_tile_audio)
                .setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, WorkModeActivity.class),
                        PendingIntent.FLAG_IMMUTABLE));
        MediaMetadata m = controller == null ? null : controller.getMetadata();
        String title = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_TITLE);
        if (title == null || title.isEmpty()) {
            return b.setContentTitle("Bluetooth receiver").setContentText("Play something on your phone").build();
        }
        Bitmap art = art(m.getDescription());
        if (art != null) b.setLargeIcon(art);
        return b.setContentTitle(title)
                .setContentText(m.getString(MediaMetadata.METADATA_KEY_ARTIST))
                .setStyle(new Notification.MediaStyle().setMediaSession(controller.getSessionToken()))
                .build();
    }

    private Bitmap art(MediaDescription d) {
        Uri uri = d.getIconUri();
        if (uri == null) return d.getIconBitmap();
        try {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri),
                    (decoder, info, source) -> decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE));
        } catch (Exception e) {
            Log.w(TAG, "no cover art", e);
            return null;
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        return START_STICKY;
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(connect);
        drop();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
