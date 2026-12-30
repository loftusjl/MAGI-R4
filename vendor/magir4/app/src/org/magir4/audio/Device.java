package org.magir4.audio;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.SystemProperties;
import android.provider.Settings;

/**
 * The player's settings are Android properties named persist.magi.*: init hands them to HiBy's driver (magi.rc), and
 * Android's own volume and key code reads the rest (MagiDac, MagiHold). No service or root script in between.
 */
final class Device {
    private Device() {
    }

    static String get(String key, String fallback) {
        return SystemProperties.get("persist.magi." + key, fallback);
    }

    static void set(Context c, String key, String value) {
        SystemProperties.set("persist.magi." + key, value);
        if (key.equals("topbar") || key.equals("theme") || key.equals("battery")) {   // SystemUI redraws the bar when this changes
            Settings.Global.putLong(c.getContentResolver(), "magi_look_refresh", System.nanoTime());
        }
        // line out, balance and the two gains are Android's to apply: tell it they changed (see AudioService)
        if (key.equals("lineout") || key.equals("balance") || key.endsWith("gain")) {
            Settings.Global.putLong(c.getContentResolver(), "magi_audio_refresh", System.nanoTime());
        }
    }

    /** What is plugged in, in words. */
    static String jack(Context c) {
        for (AudioDeviceInfo d : c.getSystemService(AudioManager.class).getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            if (d.getType() == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    || d.getType() == AudioDeviceInfo.TYPE_WIRED_HEADSET) {
                return d.getAddress().startsWith("Balance") ? "4.4 mm" : "3.5 mm";
            }
            if (d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return "Bluetooth";
        }
        return "Nothing plugged in";
    }
}
