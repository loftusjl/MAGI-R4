package org.magir4.audio;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

import java.io.IOException;
import java.util.Map;

/**
 * Shared base of MAGI-R4's quick-settings tiles, which mirror stock HiBy OS's own tiles.
 */
abstract class QsTile extends TileService {
    private static final String TAG = "Magir4Tile";
    final Handler main = new Handler(Looper.getMainLooper());

    /** Reads the current state and redraws the tile. */
    abstract void refresh();

    @Override public void onStartListening() {
        refresh();
    }

    void show(int state, String label, String subtitle) {
        Tile t = getQsTile();
        if (t == null) return;
        t.setState(state);
        t.setLabel(label);
        if (Build.VERSION.SDK_INT >= 29) t.setSubtitle(subtitle);
        t.updateTile();
    }

    /** @returns the bridge's state, or null when the bridge is not running. */
    Map<String, String> bridge() {
        Map<String, String> st = Bridge.state(this);
        return "running".equals(st.get("daemon")) ? st : null;
    }

    /** Sends one bridge change and redraws the tile once the bridge has applied it. */
    void send(String key, String value) {
        try {
            waitFor(Bridge.request(this, key, value), 0);
        } catch (IOException e) {
            Log.w(TAG, "Could not send " + key, e);
        }
    }

    private void waitFor(String seq, int tries) {
        main.postDelayed(() -> {
            if (seq.equals(Bridge.state(this).get("ack")) || tries >= 60) refresh();
            else waitFor(seq, tries + 1);
        }, 250);
    }

    /** Opens a screen and closes the quick-settings panel. */
    @SuppressWarnings("deprecation")
    void open(Intent intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        } else {
            startActivityAndCollapse(intent);
        }
    }
}
