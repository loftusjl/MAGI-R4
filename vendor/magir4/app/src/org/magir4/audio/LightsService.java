package org.magir4.audio;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Keeps {@link Lights} running: a notification listener is bound by Android for as long as its access is granted,
 * through restarts too, with no notification of its own. Granted only while the lights are Custom.
 */
public final class LightsService extends NotificationListenerService {
    static void allow(Context c, boolean on) {
        c.getSystemService(NotificationManager.class)
                .setNotificationListenerAccessGranted(new ComponentName(c, LightsService.class), on);
    }

    @Override public void onListenerConnected() {
        Lights.start(this);
    }

    @Override public void onListenerDisconnected() {
        Lights.stop();
    }

    /** New, clearable notifications of normal or higher importance; not media, service or progress ones. */
    @Override public void onNotificationPosted(StatusBarNotification sbn, RankingMap rankings) {
        if (sbn == null || !sbn.isClearable() || getPackageName().equals(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if ((n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE
                | Notification.FLAG_GROUP_SUMMARY)) != 0) return;
        if (Notification.CATEGORY_TRANSPORT.equals(n.category) || Notification.CATEGORY_SERVICE.equals(n.category)
                || Notification.CATEGORY_PROGRESS.equals(n.category)) return;
        Ranking r = new Ranking();
        if (rankings != null && rankings.getRanking(sbn.getKey(), r)
                && r.getImportance() < NotificationManager.IMPORTANCE_DEFAULT) return;
        Lights.onNotification();
    }
}
