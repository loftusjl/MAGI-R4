package org.magir4.audio;

import android.content.Context;
import android.content.Intent;
import android.content.om.OverlayManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.util.Log;

import java.io.IOException;

import java.util.Map;

/**
 * The settings the Android 14 app read from the base ROM's HiBy service, under the same names, now kept in
 * persist.magi.* properties ({@link Device}). A setting not listed here isn't ported yet and reads as "".
 */
final class Sys {
    /** name, property, value when unset, then pairs of name-value=property-value where the two differ. */
    private static final String[][] KEYS = {
        {"gain", "gain", "low"},
        {"filter", "filter", "fast_rolloff"},
        {"out35", "lineout", "headphone", "headphone=false", "lineout=true"},
        {"out44", "out44", "bal_po"},
        {"balance", "balance", "0"},
        {"dsd_comp", "dsd_comp", "6"},
        {"remote", "remote", "0", "0=disable", "1=enable"},
        {"usb_nocharge", "usb_nocharge", "0", "0=off", "1=on"},
        {"vol_steps", "vol_steps", "50"},
        {"out_rate", "out_rate", "96000"},
        {"bit_perfect", "bit_perfect", "1"},
        {"lo_gain", "lo_gain", "high"},
        {"vol_restore", "vol_restore", "last"},
        {"vol_boot", "vol_boot", "20"},
        {"btn_wake", "btn_wake", "0"},
        {"led_mode", "led", "custom", "hiby=on", "off=off", "custom=custom"},
        {"led_color", "led_color", "ffb020"},
        {"led_bright", "led_bright", "60"},
        {"led_effect", "led_effect", "solid"},
        {"led_charge", "led_charge", "1"},
        {"led_screen", "led_screen", "0"},
        {"led_back", "led_back", "screen"},
        {"led_back_charge", "led_back_charge", "0"},
        {"led_back_notif", "led_back_notif", "0"},
        {"led_back_beat", "led_back_beat", "0"},
        {"led_notif", "led_notif", "0"},
        {"led_notif_color", "led_notif_color", "4fc3ff"},
        {"led_lowbat", "led_lowbat", "0"},
        {"led_lowbat_level", "led_lowbat_level", "15"},
        {"led_quality", "led_quality", "0"},
        {"led_q_cd", "led_q_cd", "ff9030"},
        {"led_q_hires", "led_q_hires", "ff3c30"},
        {"led_q_ultra", "led_q_ultra", "ff3c8c"},
        {"led_beat", "led_beat", "0"},
        {"topbar", "topbar", "magi"},
        {"theme", "theme", "android"},
        {"battery", "battery", "chevrons"},
        {"bar_size", "barsize", "normal"},
        {"lock", "lock", "off"},
        {"theme_sync", "theme_sync", "1"},
        {"hold_level", "hold_level", "volume"},
        {"hold_sleep", "hold_sleep", "1", "0=false", "1=true"},
    };

    private Sys() {
    }

    static Bundle get(Context c) {
        Bundle out = new Bundle();
        out.putString("ready", "1");
        for (String[] k : KEYS) {
            String raw = Device.get(k[1], "");
            String value = raw.isEmpty() ? k[2] : raw;
            for (int i = 3; i < k.length; i++) {
                String[] pair = k[i].split("=");
                if (pair[1].equals(raw)) value = pair[0];
            }
            out.putString(k[0], value);
        }
        out.putString("st_output", output(c));
        out.putString("st_rate", SystemProperties.get("sys.magi.rate", ""));
        out.putString("st_quality", SystemProperties.get("sys.magi.quality", ""));
        return out;
    }

    static boolean set(Context c, String name, String value) {
        for (String[] k : KEYS) {
            if (!k[0].equals(name)) continue;
            String raw = value;
            for (int i = 3; i < k.length; i++) {
                String[] pair = k[i].split("=");
                if (pair[0].equals(value)) raw = pair[1];
            }
            Device.set(c, k[1], raw);
            if (name.equals("theme") && Themes.matchWallpaper()) wallpaper(c, value);
            if (name.equals("theme")) accent(c);
            if (name.equals("lock")) LockService.sync(c);
            if (name.equals("bar_size")) barSize(c, value);
            if (name.equals("led_mode")) lights(c, value);
            else if (name.startsWith("led_")) Lights.changed();
            return true;
        }
        return false;
    }

    /** Tells the clocks the theme's colour: the lock screen's read the property, the widget is redrawn. */
    static void accent(Context c) {
        int colour = Themes.colour(c, Themes.current(), "primary", 0);
        Device.set(c, "accent", colour == 0 ? "" : String.format("%06x", colour & 0xFFFFFF));
        ClockWidget.refresh(c);
        IconService.sync(c);   // it redraws the icons once the new colours are in
        // M4RT33's widgets follow the theme without being opened
        c.sendBroadcast(new Intent("net.stytches.m4rt33.THEME_CHANGED").setPackage("net.stytches.m4rt33"));
    }

    /** The theme's picture, if it has one, on the home and lock screens. */
    private static void wallpaper(Context c, String theme) {
        new Thread(() -> {
            try {
                Themes.setWallpaper(c, theme);
            } catch (IOException e) {
                Log.w("Magir4Wallpaper", "Could not set the wallpaper of " + theme, e);
            }
        }).start();
    }

    /** The top bar's height: our built-in overlays (barsize/), one pair per size; none for normal. */
    private static void barSize(Context c, String size) {
        OverlayManager overlays = c.getSystemService(OverlayManager.class);
        for (String s : new String[] {"large", "xl"}) {
            for (String part : new String[] {"android", "systemui"}) {
                try {
                    overlays.setEnabled("org.magir4.bar." + s + "." + part, s.equals(size), UserHandle.SYSTEM);
                } catch (RuntimeException e) {
                    Log.w("Magir4Bar", "Could not switch the " + s + " bar (" + part + ")", e);
                }
            }
        }
    }

    /** A light setting's value, its default when never set. */
    static String light(String name) {
        for (String[] k : KEYS) if (k[0].equals(name)) return Device.get(k[1], k[2]);
        return "";
    }

    /** Custom lights are drawn by {@link Lights}; leaving them, HiBy's resting pattern is put back once. */
    private static void lights(Context c, String mode) {
        LightsService.allow(c, mode.equals("custom"));
        if (mode.equals("custom")) {
            Lights.changed();
            return;
        }
        Lights.stop();
        SystemProperties.set("sys.magi.led_idx", mode.equals("off") ? "0" : "1");
        SystemProperties.set("sys.magi.led_back", mode.equals("off") ? "off" : "on");
    }

    /** HiBy's name for the jack in use: Headphone, Balance, Lineout, BalanceLo, or "none". */
    private static String output(Context c) {
        for (AudioDeviceInfo d : c.getSystemService(AudioManager.class).getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            if (d.getType() != AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    && d.getType() != AudioDeviceInfo.TYPE_WIRED_HEADSET) continue;
            if (d.getAddress().startsWith("Balance")) {
                return "bal_lo".equals(Device.get("out44", "")) ? "BalanceLo" : "Balance";
            }
            return "true".equals(Device.get("lineout", "")) ? "Lineout" : "Headphone";
        }
        return "none";
    }
}
