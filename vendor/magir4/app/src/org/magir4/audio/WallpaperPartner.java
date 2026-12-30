package org.magir4.audio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Only declared so the wallpaper picker finds this app's resources; there is nothing to receive. */
public final class WallpaperPartner extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
    }
}
