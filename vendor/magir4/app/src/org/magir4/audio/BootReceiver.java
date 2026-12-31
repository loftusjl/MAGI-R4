package org.magir4.audio;

import android.provider.Settings;
import android.os.SystemProperties;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothAdapter;
import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Process;
import android.util.Log;

import java.io.IOException;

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

    /**
     * The starting look of a fresh install: MAGI Amber, the cage rail bar with a segmented battery, the cage bulkhead
     * lock screen and double-ring icons. Nothing already chosen is touched.
     *
     * @returns whether this is the first start
     */
    private static boolean defaults(Context ctx) {
        if (!Device.get("defaults_set", "").isEmpty()) return false;
        Device.set(ctx, "defaults_set", "1");
        if (!Device.get("theme", "").isEmpty()) return false;   // set up before there were defaults
        Sys.set(ctx, "theme", "magi-amber");
        Sys.set(ctx, "topbar", "rail");
        Sys.set(ctx, "battery", "segments");
        Device.set(ctx, "lock", LockView.CAGE);   // the caller starts the lock screen
        return true;
    }

    /** Draws the icon pack; Lawnchair selects it by itself the first time (framework MagiLauncherHook). */
    private void icons(Context ctx) {
        Context app = ctx.getApplicationContext();
        PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                IconPacks.apply(app, "double", "", false);
            } catch (IOException | RuntimeException e) {
                Log.w("Magir4Icons", "could not draw the default icons", e);
            } finally {
                pending.finish();
            }
        }).start();
    }

    /**
     * Apps of HiBy's partition that do not belong here: its second browser (Via) and the manual for HiBy's own
     * software. They cannot be left out of our image, so each is switched off, once: one switched back on stays on.
     */
    private static void hideVendorApps(Context ctx) {
        if (!Device.get("vendor_apps_off", "").isEmpty()) return;
        Device.set(ctx, "vendor_apps_off", "1");
        for (String app : new String[] {"mark.via", "com.hiby.instructions"}) {
            try {
                ctx.getPackageManager().setApplicationEnabledSetting(app,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER, 0);
            } catch (IllegalArgumentException notInstalled) {
                Log.i("Magir4Home", app + " is not there to switch off");
            }
        }
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        // an update stops the services: the receiver's media card comes back with it
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            SinkCard.sync(ctx);
            LockService.sync(ctx);
            Sys.accent(ctx);   // the clock widget, and the icons' redraw service
        }
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        boolean fresh = defaults(ctx);
        Sys.accent(ctx);
        LockService.sync(ctx);
        // Custom lights (the default: amber) run from the listener this grants
        if (Sys.light("led_mode").equals("custom")) LightsService.allow(ctx, true);
        name(ctx);
        IconService.sync(ctx);
        home(ctx);
        hideVendorApps(ctx);
        if (fresh) icons(ctx);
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

