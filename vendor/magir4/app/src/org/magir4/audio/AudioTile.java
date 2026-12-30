package org.magir4.audio;

import android.content.Intent;
import android.service.quicksettings.Tile;

/** "Audio Settings": opens MAGI-R4 Audio. */
public final class AudioTile extends QsTile {
    @Override void refresh() {
        show(Tile.STATE_INACTIVE, "Audio Settings", "Open");
    }

    @Override public void onClick() {
        open(new Intent(this, AudioConsole.class));
    }
}
