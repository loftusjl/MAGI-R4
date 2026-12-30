package org.magir4.audio;

import android.content.Intent;
import android.service.quicksettings.Tile;

import java.util.Map;

/** "Work Mode": shows the current mode and opens the list of modes. */
public final class WorkModeTile extends QsTile {
    @Override void refresh() {
        Map<String, String> st = bridge();
        show(st == null ? Tile.STATE_UNAVAILABLE : Tile.STATE_INACTIVE, "Work Mode",
                st == null ? "Unavailable" : WorkModeActivity.MODES[WorkModeActivity.mode(st)]);
    }

    @Override public void onClick() {
        open(new Intent(this, WorkModeActivity.class));
    }
}
