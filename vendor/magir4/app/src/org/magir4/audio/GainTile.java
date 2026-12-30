package org.magir4.audio;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick-settings tile: headphone gain, low, middle, high. */
public final class GainTile extends TileService {
    private static final String[] GAIN = {"low", "middle", "high"};

    @Override public void onStartListening() {
        show();
    }

    @Override public void onClick() {
        String now = Device.get("gain", "low");
        int next = 0;
        for (int i = 0; i < GAIN.length; i++) if (GAIN[i].equals(now)) next = (i + 1) % GAIN.length;
        Device.set(this, "gain", GAIN[next]);
        show();
    }

    private void show() {
        Tile tile = getQsTile();
        if (tile == null) return;
        String gain = Device.get("gain", "low");
        tile.setSubtitle(Character.toUpperCase(gain.charAt(0)) + gain.substring(1));
        tile.setState(gain.equals("low") ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE);
        tile.updateTile();
    }
}
