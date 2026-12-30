package org.magir4.audio;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.audiopolicy.AudioProductStrategy;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The connected outputs, and which one Android plays music on. */
final class Outputs {
    private static final Pattern ONE = Pattern.compile("Bundle\\[\\{([^{}]*)\\}\\]");

    private Outputs() {
    }

    static final class Output {
        final String id, kind, name, codec;
        final boolean active;

        private Output(String body) {
            id = field(body, "id");
            kind = field(body, "kind");
            name = field(body, "name");
            codec = field(body, "codec");
            active = "1".equals(field(body, "active"));
        }

        private Output(String kind, String name) {   // the empty place of something not connected
            id = "";
            this.kind = kind;
            this.name = name;
            codec = "";
            active = false;
        }

        boolean connected() {
            return !id.isEmpty();
        }

        boolean wired() {
            return id.startsWith("wired") || kind.equals("wired");
        }

        /** Short enough for a button. */
        String label() {
            switch (kind) {
                case "headphone_35": return "3.5 mm";
                case "lineout_35": return "Line out 3.5";
                case "balanced_44": return "4.4 mm";
                case "balanced_lineout_44": return "Line out 4.4";
                default: return name;
            }
        }
    }

    private static String field(String body, String key) {
        Matcher m = Pattern.compile("(?:^|, )" + key + "=(.*?)(?=, [a-z_]+=|$)").matcher(body);
        return m.find() ? m.group(1) : "";
    }

    private static final AudioAttributes MEDIA = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).build();

    private static String kind(AudioDeviceInfo d) {
        switch (d.getType()) {
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                if (d.getAddress().startsWith("Balance")) {
                    return "bal_lo".equals(Device.get("out44", "")) ? "balanced_lineout_44" : "balanced_44";
                }
                return "true".equals(Device.get("lineout", "")) ? "lineout_35" : "headphone_35";
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
            case AudioDeviceInfo.TYPE_BLE_SPEAKER:
                return "bluetooth";
            case AudioDeviceInfo.TYPE_USB_DEVICE:
            case AudioDeviceInfo.TYPE_USB_HEADSET:
                return "usb";
            default:
                return null;
        }
    }

    private static String id(AudioDeviceInfo d, String kind) {
        if (kind.equals("bluetooth")) return "bt:" + d.getAddress();
        if (kind.equals("usb")) return "usb:" + d.getAddress();
        return kind.startsWith("balanced") ? "wired44" : "wired";
    }

    /** The outputs in the text form {@link #parse} reads. */
    static String list(Context c) {
        AudioManager am = c.getSystemService(AudioManager.class);
        List<AudioDeviceAttributes> playing;
        try {
            playing = am.getDevicesForAttributes(MEDIA);
        } catch (SecurityException e) {   // an adb-installed update isn't given the routing permission
            playing = java.util.Collections.emptyList();
        }
        StringBuilder out = new StringBuilder();
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            String kind = kind(d);
            if (kind == null) continue;
            boolean active = false;
            for (AudioDeviceAttributes a : playing) {
                active |= a.getType() == d.getType()
                        && (a.getAddress().isEmpty() || a.getAddress().equals(d.getAddress()));
            }
            String name = String.valueOf(d.getProductName()).replaceAll("[{}=,]", " ");
            out.append("Bundle[{id=").append(id(d, kind)).append(", kind=").append(kind).append(", name=")
                    .append(name).append(", codec=, active=").append(active ? 1 : 0).append("}]");
        }
        return out.toString();
    }

    /** Plays music on {@code wanted}, or lets Android choose for "auto". */
    static boolean select(Context c, String wanted) {
        if (wanted.equals("refresh")) return true;
        AudioManager am = c.getSystemService(AudioManager.class);
        if (c.checkSelfPermission("android.permission.MODIFY_AUDIO_ROUTING")
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        for (AudioProductStrategy strategy : AudioManager.getAudioProductStrategies()) {
            if (!strategy.supportsAudioAttributes(MEDIA)) continue;
            if (wanted.equals("auto")) return am.removePreferredDeviceForStrategy(strategy);
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                String kind = kind(d);
                if (kind != null && id(d, kind).equals(wanted)) {
                    return am.setPreferredDeviceForStrategy(strategy, new AudioDeviceAttributes(d));
                }
            }
        }
        return false;
    }

    static List<Output> parse(String answer) {
        List<Output> out = new ArrayList<>();
        Matcher m = ONE.matcher(answer);
        while (m.find()) {
            Output o = new Output(m.group(1));
            if (o.connected()) out.add(o);
        }
        return out;
    }

    /** The buttons to show: wired and Bluetooth always have a place, connected or not. */
    static List<Output> slots(List<Output> connected) {
        List<Output> wired = new ArrayList<>(), bluetooth = new ArrayList<>(), rest = new ArrayList<>();
        for (Output o : connected) (o.wired() ? wired : o.kind.equals("bluetooth") ? bluetooth : rest).add(o);
        if (wired.isEmpty()) wired.add(new Output("wired", "Wired"));
        if (bluetooth.isEmpty()) bluetooth.add(new Output("bluetooth", "Bluetooth"));
        wired.addAll(bluetooth);
        wired.addAll(rest);
        return wired;
    }
}
