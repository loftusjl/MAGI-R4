package org.magir4.audio;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemProperties;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The settings the Android 14 app changed through its root service (magir4d.sh), with the same calls. Here a change is
 * a property write that init applies at once, so every request is answered before it returns.
 */
final class Bridge {
    /** name, property, value when unset. */
    private static final String[][] KEYS = {
        {"bal_class", "class", "zoom_ab"},
        {"timbre", "timbre", "transistor_t"},
        {"power_mode", "power", "power_p"},
        {"knob_reverse", "knob_reverse", "off"},
        {"gain_lock", "gain_lock", "no"},
        {"volume_lock", "volume_lock", "no"},
        {"dsd_digital_filter", "dsd_digital", "iir_47k"},
        {"dsd_filter", "dsd_filter", "dsd_high"},
        {"dsd_bit", "dsd_bit", "dsd64"},
        {"mqa", "mqa", "on"},
        {"charge_limit", "charge_limit", "100"},
        {"cpu_mode", "cpu", "schedutil"},
    };
    private static int seq;
    private static String error = "";

    private Bridge() {
    }

    /**
     * Makes one change.
     *
     * @returns the sequence number {@link #state} acknowledges it with
     * @throws IOException never; kept so callers handle a refused change one way
     */
    static synchronized String request(Context c, String key, String value) throws IOException {
        error = "";
        if (key.equals("output")) {
            if (!Outputs.select(c, value)) error = "Could not switch output";
        } else if (key.equals("usb_dac")) {
            usbDac(c, value);
        } else if (key.equals("bt_sink")) {
            bluetoothSink(c, value.equals("1"));
        } else if (key.equals("dac_lineout")) {
            Device.set(c, "dac_lineout", value);
            if (!"off".equals(SystemProperties.get(DAC, "off"))) lineOut(c, value.equals("on"));
        } else {
            for (String[] k : KEYS) if (k[0].equals(key)) Device.set(c, k[1], value);
        }
        return String.valueOf(++seq);
    }

    /** The mode asked for since the last restart: off, on or nocharge. */
    private static final String DAC = "sys.magi.usb_mode";
    private static final String SINK = "sys.magi.bt_sink";

    /** As HiBy's own working mode: USB device side, the vendor's UAC2 gadget, then our bridge (magi.rc). */
    private static void usbDac(Context c, String mode) {
        boolean on = !mode.equals("off");
        if (!on && "off".equals(SystemProperties.get(DAC, "off"))) return;
        String usual = SystemProperties.get("persist.sys.usb.config", "adb");
        String adb = usual.contains("adb") ? ",adb" : "";
        if (on) {
            c.getSystemService(AudioManager.class)
                    .setParameters("vendor.usb.input_suspend=" + (mode.equals("nocharge") ? 1 : 0));
            SystemProperties.set("sys.magi.usb_charge", mode.equals("nocharge") ? "0" : "1");
            SystemProperties.set("sys.magi.usb_cfg", (mode.equals("nocharge") ? "audio_nopower" : "audio") + adb);
            if ("on".equals(Device.get("dac_lineout", "off"))) lineOut(c, true);
        } else {
            c.getSystemService(AudioManager.class).setParameters("vendor.usb.input_suspend=0");
            SystemProperties.set("sys.magi.usb_cfg", usual.isEmpty() || usual.startsWith("audio") ? "adb" : usual);
            lineOut(c, false);
        }
        SystemProperties.set(DAC, mode);
        SystemProperties.set("sys.magi.usb_dac", on ? "1" : "0");
    }

    /** "Line out when DAC starts": both jacks to line out for as long as DAC mode lasts, then as they were. */
    private static void lineOut(Context c, boolean on) {
        String saved = Device.get("lineout_prev", "");
        if (on && saved.isEmpty()) {
            Device.set(c, "lineout_prev", Device.get("lineout", "false") + "," + Device.get("out44", "bal_po"));
            Device.set(c, "lineout", "true");
            Device.set(c, "out44", "bal_lo");
        } else if (!on && !saved.isEmpty()) {
            String[] was = saved.split(",");
            Device.set(c, "lineout", was[0]);
            Device.set(c, "out44", was[1]);
            Device.set(c, "lineout_prev", "");
        }
    }

    /** The R4 as a Bluetooth speaker for a phone: change what the stack offers, then restart it. */
    @SuppressWarnings("deprecation")
    private static void bluetoothSink(Context c, boolean on) {
        if (on == "1".equals(SystemProperties.get(SINK, "0"))) return;
        BluetoothAdapter bt = c.getSystemService(BluetoothManager.class).getAdapter();
        if (on) SystemProperties.set("sys.magi.bt_was_on", bt.isEnabled() ? "1" : "0");
        boolean keep = on || "1".equals(SystemProperties.get("sys.magi.bt_was_on", "1"));
        bt.disable();
        SystemProperties.set(SINK, on ? "1" : "0");
        SinkCard.sync(c);
        Handler main = new Handler(Looper.getMainLooper());
        if (keep) main.postDelayed(bt::enable, 2500);
    }

    static boolean pending(Context c) {
        return false;
    }

    static void sendAll(Context c, Handler main, List<String[]> changes, Consumer<String> done) {
        String problem = null;
        for (String[] change : changes) {
            try {
                request(c, change[0], change[1]);
            } catch (IOException e) {
                problem = "Could not send request";
            }
            if (problem == null && !error.isEmpty()) problem = error;
            if (problem != null) break;
        }
        String result = problem;
        main.postDelayed(() -> done.accept(result), 250);   // the jacks and the DAC need a moment
    }

    static synchronized Map<String, String> state(Context c) {
        Map<String, String> m = new HashMap<>();
        m.put("daemon", "running");
        m.put("ack", String.valueOf(seq));
        m.put("error", error);
        m.put("usb_dac", SystemProperties.get(DAC, "off"));
        m.put("bt_sink", SystemProperties.get(SINK, "0"));
        m.put("dac_lineout", Device.get("dac_lineout", "off"));
        for (String[] k : KEYS) m.put(k[0], Device.get(k[1], k[2]));
        m.put("outputs", Outputs.list(c));
        return m;
    }
}
