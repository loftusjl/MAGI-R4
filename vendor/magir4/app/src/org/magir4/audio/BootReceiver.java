package org.magir4.audio;

import android.provider.Settings;
import android.os.SystemProperties;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothAdapter;
import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Process;
import android.util.Log;

/** Once Android has booted: the saved sound tuning goes to HiBy's audio driver, and the lock screen is put back on watch. */
public final class BootReceiver extends BroadcastReceiver {
    /** Makes Lawnchair the home screen, once: another launcher chosen later stays chosen. */
    private static void home(Context ctx) {
        if (!Device.get("home_set", "").isEmpty()) return;
        ctx.getSystemService(RoleManager.class).addRoleHolderAsUser(RoleManager.ROLE_HOME, "app.lawnchair", 0,
                Process.myUserHandle(), ctx.getMainExecutor(), done -> {
                    if (done) Device.set(ctx, "home_set", "1");
                    else Log.w("Magir4Home", "Lawnchair could not be made the home screen");
                });
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        // an update stops the services: the receiver's media card comes back with it
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) SinkCard.sync(ctx);
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        LockService.sync(ctx);
        name(ctx);
        IconService.sync(ctx);
        home(ctx);
        try {
            HibyDsp.get(ctx).applyAll();
        } catch (RuntimeException e) {
            Log.w("Magir4Dsp", "boot restore failed", e);
        }
    }

    /** "HiBy R4", as test19 showed it (the base system says just "R4"). Once: the user may rename it. */
    private static void name(Context ctx) {
        if ("1".equals(SystemProperties.get("persist.magi.named"))) return;
        Settings.Global.putString(ctx.getContentResolver(), Settings.Global.DEVICE_NAME, "HiBy R4");
        BluetoothAdapter bluetooth = ctx.getSystemService(BluetoothManager.class).getAdapter();
        // the name can only be set while Bluetooth is on: otherwise try again at the next start
        if (bluetooth != null && bluetooth.isEnabled() && bluetooth.setName("HiBy R4")) {
            SystemProperties.set("persist.magi.named", "1");
        }
    }
}

