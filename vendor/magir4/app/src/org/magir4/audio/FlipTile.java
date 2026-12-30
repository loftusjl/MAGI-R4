package org.magir4.audio;

import android.os.RemoteException;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.util.Log;
import android.view.IWindowManager;
import android.view.Surface;
import android.view.WindowManagerGlobal;

/** "Flip vertically": the whole display upside down, forced on every app. */
public final class FlipTile extends QsTile {
    @Override void refresh() {
        boolean on = "1".equals(Device.get("flip", "0"));
        show(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE, "Flip vertically", on ? "On" : "Off");
    }

    @Override public void onClick() {
        boolean on = !"1".equals(Device.get("flip", "0"));
        IWindowManager wm = WindowManagerGlobal.getWindowManagerService();
        try {
            if (on) {   // remember whether auto-rotate was on, to put it back
                Device.set(this, "flip_auto", String.valueOf(Settings.System.getInt(
                        getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0)));
                wm.setFixedToUserRotation(0, IWindowManager.FIXED_TO_USER_ROTATION_ENABLED);
                wm.freezeRotation(Surface.ROTATION_180, "magi-flip");
            } else {
                wm.setFixedToUserRotation(0, IWindowManager.FIXED_TO_USER_ROTATION_DEFAULT);
                wm.freezeRotation(Surface.ROTATION_0, "magi-flip");
                if ("1".equals(Device.get("flip_auto", "0"))) wm.thawRotation("magi-flip");
            }
            Device.set(this, "flip", on ? "1" : "0");
        } catch (RemoteException e) {
            Log.w("Magir4Tile", "Could not flip", e);
        }
        refresh();
    }
}
