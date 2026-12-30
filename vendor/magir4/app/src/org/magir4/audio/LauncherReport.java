package org.magir4.audio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Which icon pack Lawnchair has selected, from the hook in its process (framework MagiLauncherHook). */
public final class LauncherReport extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        if (!IconPacks.LAUNCHER.equals(getSentFromPackage())) return;
        IconPacks.report(c, intent.getStringExtra("pack"));
    }
}
