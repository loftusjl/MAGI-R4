package org.magir4.audio;

import android.content.Intent;
import android.service.quicksettings.Tile;

/** "AirPlay/DLNA": opens HiBy's receiver app, which stays in the vendor partition under the base ROM. */
public final class RenderTile extends QsTile {
    private Intent receiver() {
        return getPackageManager().getLaunchIntentForPackage("com.hiby.dlna.dlnarendor");
    }

    @Override void refresh() {
        boolean installed = receiver() != null;
        show(installed ? Tile.STATE_INACTIVE : Tile.STATE_UNAVAILABLE, "AirPlay/DLNA",
                installed ? "Audio Receiver" : "Not installed");
    }

    @Override public void onClick() {
        Intent i = receiver();
        if (i != null) open(i);
    }
}
