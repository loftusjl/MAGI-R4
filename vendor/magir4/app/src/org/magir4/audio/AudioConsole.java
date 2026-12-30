package org.magir4.audio;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * "MAGI-R4 Audio" (pen board 17): a home page with the preset in use and the state of the output, leading to Sound
 * tuning and four short pages of settings. The same activity shows a page when given the {@code page} extra.
 *
 * @remarks The two groups of settings keep the Android 14 app's names and calls: {@link Sys} and {@link Bridge}.
 * Settings not built into this OS yet are left off the pages (see os/PARITY.md).
 */
public final class AudioConsole extends Activity {
    private static final String TAG = "Magir4Audio";

    private static final String[] COLOURS = {"ff3c30", "ff9030", "f9f2ec", "ff3c8c", "ff00af", "ff2020", "ff7a1a",
        "ffd21a", "3ddc84", "1de9b6", "4fc3ff", "2962ff", "9c4dff"};
    private static final String[] COLOUR_NAMES = {"Coral", "Amber", "Cream", "Pink", "Magenta", "Red", "Orange",
        "Yellow", "Green", "Teal", "Light blue", "Blue", "Purple"};

    /** key, label, values... ({@link Sys}). */
    private static final String[][] SYSTEM = {
        {"gain", "Headphone gain", "low", "middle", "high"},
        {"lo_gain", "Line-out gain", "low", "middle", "high"},
        {"filter", "Digital filter", "fast_rolloff", "slow_rolloff", "minimum_phase"},
        {"out35", "3.5 mm output", "headphone", "lineout"},
        {"out44", "4.4 mm output", "bal_po", "bal_lo"},
        {"out_rate", "Output sample rate (Hz)", "44100", "48000", "88200", "96000", "176400", "192000", "352800",
            "384000"},
        {"bit_perfect", "Bit-perfect playback", "0", "1"},
        {"balance", "Channel balance", "-10", "-9", "-8", "-7", "-6", "-5", "-4", "-3", "-2", "-1", "0", "1", "2", "3",
            "4", "5", "6", "7", "8", "9", "10"},
        {"dsd_comp", "DSD gain compensation (dB)", "0", "1", "2", "3", "4", "5", "6", "7", "8", "9"},
        {"remote", "Headset remote buttons", "0", "1"},
        {"usb_nocharge", "Don't charge from USB audio", "0", "1"},
        {"vol_steps", "Volume steps", "15", "25", "50", "100"},
        {"vol_restore", "Volume after restart", "last", "fixed"},
        {"vol_boot", "Start volume", "0", "100"},   // a slider over the range
        {"btn_wake", "Media buttons wake the screen", "0", "1"},
        {"led_mode", "Lights", "hiby", "off", "custom"},
        {"led_color", "Colour"},
        {"led_bright", "Brightness", "0", "100"},
        {"led_effect", "Effect", "solid", "breath"},
        {"led_screen", "Off with screen", "0", "1"},
        {"led_lowbat", "Low battery", "0", "1"},
        {"led_lowbat_level", "Warn below", "5", "10", "15", "20", "25", "30"},
        {"led_notif", "Notifications", "0", "1"},
        {"led_notif_color", "Notification colour"},
        {"led_charge", "Charging", "0", "1"},
        {"led_quality", "Audio quality colour", "0", "1"},
        {"led_q_cd", "Up to 48 kHz"},
        {"led_q_hires", "88 to 192 kHz"},
        {"led_q_ultra", "Above 192 kHz"},
        {"led_beat", "Bass pulse", "0", "1"},
        {"led_back", "Back light on when", "screen", "on", "off", "music"},
        {"led_back_notif", "Back light for notifications", "0", "1"},
        {"led_back_charge", "Back light while charging", "0", "1"},
        {"led_back_beat", "Back light bass hits", "0", "1"},
        {"hold_level", "Hold switch locks", "media", "volume", "all"},
        {"hold_sleep", "Screen follows hold switch", "0", "1"},
    };

    /** key, label, values... ({@link Bridge}). */
    private static final String[][] BRIDGE = {
        {"bal_class", "4.4 mm amplifier class", "zoom_ab", "zoom_a"},
        {"timbre", "Amplifier timbre", "transistor_t", "transistor_n"},
        {"power_mode", "Power mode", "power_p", "power_pplus"},
        {"knob_reverse", "Reverse volume knob", "off", "on"},
        {"gain_lock", "Gain lock", "no", "yes"},
        {"volume_lock", "Volume lock", "no", "yes"},
        {"dsd_digital_filter", "DSD digital filter", "iir_47k", "iir_50k", "iir_60k", "iir_70k"},
        {"dsd_filter", "DSD filter level", "dsd_low", "dsd_middle", "dsd_high"},
        {"dsd_bit", "DSD output", "dsd64", "dsd128", "dsd256", "dsd512"},
        {"mqa", "MQA", "on", "off"},
        {"usb_dac", "R4 as USB DAC", "off", "on", "nocharge"},
        {"charge_limit", "Charge limit (%)", "100", "90", "80", "70", "60", "50"},
        {"cpu_mode", "CPU mode", "schedutil", "performance", "powersave"},
    };

    /** One sentence per setting, shown under it. */
    private static final String[][] HELP = {
        {"lo_gain", "How strong the line-out signal to an external amp is."},
        {"vol_restore", "Keep the last volume, or always start at one level."},
        {"btn_wake", "Play/pause turns the screen on."},
        {"hold_level", "Which buttons the switch on top turns off."},
        {"hold_sleep", "Locking turns the screen off."},
        {"gain", "Use high for hard-to-drive headphones, low for sensitive earphones."},
        {"lo_gain", "How strong the line-out signal to an external amp is."},
        {"filter", "How the DAC rolls off the highest frequencies; the difference is subtle."},
        {"out35", "Use the 3.5 mm jack for headphones, or as a line out: fixed full volume, ends when unplugged."},
        {"out44", "Use the 4.4 mm jack for balanced headphones, or as a balanced line out."},
        {"bit_perfect", "Music reaches the DAC unchanged, with no resampling or mixing, in apps that ask for it."},
        {"out_rate", "Music is resampled to this rate. Higher adds no detail and uses more battery; lower than your "
            + "file's rate trims the highest treble. Sound pauses briefly."},
        {"balance", "Shifts the volume towards the left or right ear."},
        {"dsd_comp", "Turns up DSD files, which often play quieter than other music."},
        {"remote", "Lets the buttons on a headset cable control playback."},
        {"usb_nocharge", "Stops the R4 powering a connected USB DAC, which saves battery."},
        {"vol_steps", "How many steps the volume has; more give finer control. Takes effect after a restart."},
        {"vol_restore", "Keep the last volume, or always start at one level. Android's safe-volume cap is off."},
        {"btn_wake", "Play/pause turns the screen on. Takes effect after a restart."},
        {"led_mode", "HiBy shows charging and audio quality; Custom uses the choices below."},
        {"led_color", "What the front LED shows normally."},
        {"led_screen", "Dark while the screen is off (alerts still show)."},
        {"led_lowbat", "Red breathing while not charging."},
        {"led_notif", "Screen off: breathes for new notifications until you wake the device."},
        {"led_charge", "HiBy's red breathing while charging."},
        {"led_quality", "Colour by the track's sample rate; DSD lights the white LED."},
        {"led_beat", "Screen on: brightness smoothly follows the bass."},
        {"led_back", "The white light behind the three orange strips."},
        {"led_back_notif", "Screen off: on for new notifications until you wake the device."},
        {"led_back_charge", "Slow blink while charging, steady when full."},
        {"led_back_beat", "Screen on and music playing: lights on the strongest bass hits."},
        {"bal_class", "4.4 mm only. Class A keeps both halves of the amplifier on; Class AB uses less battery."},
        {"timbre", "Picks a transistor or tube-style flavour for the amplifier."},
        {"power_mode", "P+ gives demanding headphones more power and uses more battery."},
        {"knob_reverse", "Swaps which way the volume knob turns the volume up."},
        {"gain_lock", "Stops the gain from being changed by accident."},
        {"volume_lock", "Stops the volume from being changed by accident."},
        {"dsd_digital_filter", "Filters ultrasonic noise out of DSD playback above this point."},
        {"dsd_filter", "How strongly DSD playback is filtered."},
        {"dsd_bit", "The rate used for DSD, a high-resolution audio format."},
        {"mqa", "Unpacks MQA tracks to their higher resolution."},
        {"usb_dac", "Use the R4 as a sound card for a computer or phone."},
        {"bt_sink", "Play another device's audio through the R4 over Bluetooth."},
        {"charge_limit", "Stops charging at this level to slow battery wear."},
        {"cpu_mode", "Performance feels quicker; power save makes the battery last longer."},
    };

    /** Page title, what is on it, and its setting keys in order. */
    private static final String[][] PAGES = {
        {"Output & DAC", "Filter, balance, DSD, USB DACs", "gain", "filter", "out44", "out35", "out_rate",
            "balance", "bit_perfect", "mqa",
            "dsd_bit", "dsd_comp", "dsd_digital_filter", "dsd_filter", "lo_gain", "usb_nocharge"},
        {"Amplifier & power", "Timbre, power mode, charge limit", "bal_class", "timbre", "power_mode",
            "charge_limit"},
        {"Device & themes", "Knob, hold switch, locks, volume steps, themes", "knob_reverse", "hold_level",
            "hold_sleep", "remote", "gain_lock", "volume_lock", "vol_steps", "vol_restore",
            "vol_boot", "btn_wake", "cpu_mode"},
        {"Status lights", "Colour, alerts, music effects, back light", "led_mode", "led_color", "led_bright", "led_effect", "led_screen", "led_lowbat", "led_lowbat_level",
            "led_notif", "led_notif_color", "led_charge", "led_quality", "led_q_cd", "led_q_hires",
            "led_q_ultra", "led_beat", "led_back", "led_back_notif", "led_back_charge", "led_back_beat"},
    };
    private static final int DEVICE_PAGE = 2;

    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout screen;
    private ScrollView scroll;
    private int page = -1;
    private Bundle system;
    private Map<String, String> bridge;
    private String error;
    /** Choices just made and not yet confirmed: key to value, shown at once so a tap never looks ignored. */
    private final Map<String, String> wantedSystem = new HashMap<>(), wantedBridge = new HashMap<>();
    private String newest;   // the sequence of the request the bridge has still to answer
    /** A finger is on the palette: rebuilding the page now would take it away. */
    private boolean picking;

    private final Runnable settled = new Runnable() {
        @Override public void run() {
            if (picking) {
                main.postDelayed(this, 300);
                return;
            }
            wantedSystem.clear();
            show(error);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Hiby.load(this);
        page = getIntent().getIntExtra("page", -1);
        getWindow().getDecorView().setBackgroundColor(Hiby.LIST_BG);
        scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        screen = Hiby.column(this);
        screen.setPadding(dp(20), 0, dp(20), dp(24));
        scroll.addView(screen);
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        show(null);
        // the output list is read now and on every plug or connect; redraw when it, or the mode, changes
        watch = Route.watch(this);
        seen = signature();
        main.postDelayed(look, 500);
        if (page < 0) Buds.watch(this, () -> show(error));
    }

    @Override protected void onPause() {
        Route.unwatch(this, watch);
        Buds.unwatch();
        main.removeCallbacks(look);
        super.onPause();
    }

    private AudioDeviceCallback watch;
    private String seen;
    private final Runnable look = new Runnable() {
        @Override public void run() {
            String now = signature();
            if (newest == null && !now.equals(seen)) {
                seen = now;
                if (page < 0) Buds.refresh();   // a pair may have come or gone
                show(error);
            }
            main.postDelayed(this, 500);
        }
    };

    private String signature() {
        Map<String, String> st = Bridge.state(this);
        return st.get("outputs") + "|" + st.get("usb_dac") + "|" + st.get("bt_sink") + "|" + st.get("dac_lineout");
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** Reads the current values and rebuilds the page where the reader was. */
    private void show(String problem) {
        error = problem;
        system = Sys.get(this);
        bridge = readState();
        if (system != null) wantedSystem.forEach(system::putString);
        wantedBridge.forEach((k, v) -> {
            bridge.put(k, v);
            bridge.put("live." + k, v);
        });
        int at = scroll.getScrollY();
        screen.removeAllViews();
        if (page < 0) home();
        else settings(PAGES[page]);
        scroll.post(() -> scroll.scrollTo(0, at));
    }

    private void home() {
        Ui.title(screen, "MAGI-R4 Audio");
        String preset = Presets.inUse(this);
        Ui.add(screen, Ui.presetCard(this, preset == null ? "Custom" : preset,
                Presets.describe(HibyDsp.get(this).sound()),
                v -> presetPick()), 14);

        routeCard();
        earbudsCard();

        LinearLayout now = Hiby.row(this);
        String amp = bridge.getOrDefault("bal_class", "");
        String gain = system.getString(gainKey(), "");
        String[][] read = {{"GAIN  \u203a", gain.isEmpty() ? "-" : capital(gain)},
            {"4.4 AMP  \u203a", amp.isEmpty() ? "-" : label(amp)}};
        for (int i = 0; i < read.length; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) p.setMarginStart(dp(8));
            View tile = Ui.readout(this, read[i][0], read[i][1]);
            boolean isGain = i == 0;
            tile.setContentDescription((isGain ? "Gain " : "Amp class ") + read[i][1] + ", change");
            tile.setOnClickListener(v -> quickPick(isGain));
            now.addView(tile, p);
        }
        Ui.add(screen, now, 10);

        Ui.add(screen, Ui.link(this, "Sound tuning", "MSEB, PEQ, graphic EQ, harmonics, bass", false,
                v -> startActivity(new Intent(this, DspActivity.class))), 16);
        for (int i = 0; i < PAGES.length; i++) {
            int n = i;
            Ui.add(screen, Ui.link(this, PAGES[i][0], PAGES[i][1], false,
                    v -> startActivity(new Intent(this, AudioConsole.class).putExtra("page", n))), 10);
        }
        Ui.add(screen, note("HiBy R4 · " + prop("ro.magir4.version")), 16);
    }

    /** Source, MAGI-R4 and output in one card (pen board 23 B). */
    private void routeCard() {
        LinearLayout card = Hiby.column(this);
        card.setBackground(Ui.plate(this, Ui.face(), Hiby.ACCENT));
        card.setPadding(dp(14), dp(10), dp(14), dp(14));
        boolean dac = Route.dac(bridge), receiver = Route.receiver(bridge);
        boolean charging = getSystemService(android.os.BatteryManager.class).isCharging();
        LinearLayout head = Hiby.row(this);
        LinearLayout words = Hiby.column(this);
        words.addView(Ui.small(this, "SOURCE", Hiby.LABEL));
        words.addView(Ui.bold(this, dac ? "Computer over USB" : receiver ? "Phone over Bluetooth" : "Music on the R4",
                17, Hiby.TITLE));
        String mode = !dac ? receiver ? "BT Receiver" : "Android"
                : "nocharge".equals(bridge.get("usb_dac")) ? "DAC, no power"
                : "DAC + Power" + (charging ? "  \u00b7  charging" : "  \u00b7  not charging");
        words.addView(Hiby.text(this, mode, 12, dac && charging ? 0xFF1AC951 : Hiby.LABEL));
        head.addView(words, Hiby.weighted());
        head.addView(Ui.button(this, "Mode  >", false, v -> startActivity(new Intent(this, WorkModeActivity.class))),
                new LinearLayout.LayoutParams(dp(92), -2));
        card.addView(head);
        String chosen = wantedBridge.get("output");
        Outputs.Output o = Route.active(bridge, chosen);
        String through = "\u25bc  MAGI-R4";
        if (o != null && o.kind.equals("bluetooth")) {
            if (!o.codec.isEmpty()) through += "  \u00b7  " + o.codec.toUpperCase(java.util.Locale.ROOT);
        } else if (system != null) {
            String rate = system.getString("st_rate", "");
            if (!rate.isEmpty() && !rate.equals("0")) {
                through += "  \u00b7  " + khz(rate) + quality(system.getString("st_quality", ""));
            }
        }
        Ui.add(card, Ui.small(this, through, Hiby.ACCENT), 10);
        if (bridge.containsKey("outputs")) {
            Ui.add(card, Route.playsOn(this, bridge, chosen, out -> write("output", out.id, true)), 10);
        }
        View lineOut = Route.lineOut(this, bridge, on -> write("dac_lineout", on ? "on" : "off", true));
        if (lineOut != null) Ui.add(card, lineOut, 12);
        Ui.add(screen, card, 10);
    }

    /** A connected pair's battery and controls. Nothing when there is none we know. */
    private void earbudsCard() {
        android.os.Bundle b = Buds.state();
        if (b == null) return;
        LinearLayout card = Hiby.column(this);
        card.setBackground(Ui.plate(this, Ui.face(), Ui.edge()));
        card.setPadding(dp(14), dp(10), dp(14), dp(14));
        card.addView(Ui.small(this, "EARBUDS", Hiby.LABEL));
        card.addView(Ui.bold(this, b.getString("name", "Earbuds"), 17, Hiby.TITLE));
        Ui.add(card, Ui.small(this, level("L", b, "left") + "    " + level("R", b, "right")
                + (b.containsKey("battery_case") ? "    " + level("CASE", b, "case") : ""), Hiby.ACCENT), 6);
        String[] modes = b.getStringArray("modes");
        if (modes != null) {
            String[] labels = new String[modes.length];
            for (int i = 0; i < modes.length; i++) {
                labels[i] = modes[i].equals("anc") || modes[i].equals("noise_cancelling") ? "Cancel"
                        : modes[i].equals("transparency") ? "Aware" : capital(modes[i]);
            }
            Ui.add(card, Ui.choice(this, labels, java.util.Arrays.asList(modes).indexOf(b.getString("mode", "")),
                    i -> Buds.set("mode", modes[i])), 10);
        }
        // strength, where the pair takes it: the step for the mode it is in
        String mode = b.getString("mode", "");
        if (mode.equals("adaptive") && b.getInt("adaptive_level", -1) >= 0) {
            strength(card, "Adaptive strength", "adaptive_level", new int[] {0, 25, 50, 75, 100},
                    b.getInt("adaptive_level"));
        } else if (mode.equals("ambient")) {
            strength(card, "Ambient volume", "ambient_level", new int[] {0, 1, 2, 3, 4}, b.getInt("ambient_level", -1));
        } else if (mode.equals("anc") && b.containsKey("anc_level_max")) {
            strength(card, "Noise cancelling strength", "anc_level", new int[] {0, 1, 2}, b.getInt("anc_level", -1));
        }
        String talk = b.getString("conversation", "");
        if (!talk.isEmpty()) {
            LinearLayout line = Hiby.row(this);
            line.addView(Hiby.text(this, "Conversation awareness", 14, Hiby.TITLE), Hiby.weighted());
            Hiby.Toggle toggle = new Hiby.Toggle(this, "Conversation awareness");
            toggle.setChecked(talk.equals("1"));
            toggle.setOnClickListener(v -> Buds.set("conversation", toggle.isChecked() ? "1" : "0"));
            line.addView(toggle);
            Ui.add(card, line, 8);
        }
        Ui.add(screen, card, 10);
    }

    private static String level(String label, android.os.Bundle b, String part) {
        int n = b.getInt("battery_" + part, -1);
        if (n < 0) n = part.equals("case") ? b.getInt("battery_case_last", -1) : -1;
        return label + " " + (n < 0 ? "-" : n + "%") + ("1".equals(b.getString("charging_" + part)) ? " +" : "");
    }

    private void strength(LinearLayout card, String title, String key, int[] steps, int now) {
        Ui.add(card, Hiby.text(this, title, 13, Hiby.LABEL), 10);
        String[] labels = new String[steps.length];
        int selected = -1;
        for (int i = 0; i < steps.length; i++) {
            labels[i] = String.valueOf(steps[i]);
            if (steps[i] == now) selected = i;
        }
        Ui.add(card, Ui.choice(this, labels, selected, i -> Buds.set(key, labels[i])), 4);
    }

    /** The line-out jack has its own gain. */
    private String gainKey() {
        String out = system.getString("st_output", "");
        return out.equals("Lineout") || out.equals("BalanceLo") ? "lo_gain" : "gain";
    }

    /** Gain or amp class from the home page: the choices in a popup, with the way to the rest of the page. */
    private void quickPick(boolean gain) {
        String key = gain ? gainKey() : "bal_class";
        String[] c = gain ? find(SYSTEM, key) : find(BRIDGE, key);
        String value = gain ? system.getString(key, "") : bridge.getOrDefault(key, "");
        if (!gain) c = new String[] {c[0], c[1], "zoom_a", "zoom_ab"};
        String[] row = c;
        LinearLayout body = Hiby.column(this);
        body.addView(note(gain ? help(key) : "How the balanced jack's amplifier shares the work. The 3.5 mm jack is "
                + "not affected."));
        String[] labels = new String[row.length - 2];
        for (int i = 0; i < labels.length; i++) labels[i] = shortLabel(row[i + 2]);
        Dialog[] popup = new Dialog[1];
        boolean enabled = !value.isEmpty() && (gain ? ready() : "running".equals(bridge.get("daemon")));
        if (enabled) {
            Ui.add(body, Ui.choice(this, labels, indexOf(row, value), i -> {
                popup[0].dismiss();
                if (!row[i + 2].equals(value)) pick(row, row[i + 2], !gain);
            }), 10);
        } else Ui.add(body, note("Unavailable"), 8);
        if (!gain) {
            explain(body, "Class A", "Both halves of the amplifier stay on, so there is no handover between them. "
                    + "Warmer, more battery.");
            explain(body, "Class AB", "Each half mostly rests while the other works. Cooler, longer battery; a slight "
                    + "handover distortion, usually hard to hear.");
        }
        Outputs.Output o = Route.active(bridge, null);
        String jack = system == null ? "" : system.getString("st_output", "");
        if (o != null && !o.wired()) Ui.add(body, note("Not used while playing on " + o.label() + "."), 8);
        else if (!gain && !jack.isEmpty() && !jack.startsWith("Balance")) {
            Ui.add(body, note("Not used right now: nothing is playing through the 4.4 mm jack."), 8);
        }
        int to = gain ? 0 : 1;   // PAGES: Output & DAC, Amplifier & power
        popup[0] = Popup.show(this, gain ? row[1] : "4.4 mm amplifier class", body, null, null, PAGES[to][0],
                () -> startActivity(new Intent(this, AudioConsole.class).putExtra("page", to)));
    }

    private void explain(LinearLayout body, String name, String what) {
        Ui.add(body, Ui.bold(this, name, 13, Hiby.ACCENT), 12);
        Ui.add(body, Hiby.text(this, what, 12, Hiby.TITLE), 2);
    }

    /** Presets on the spot, each showing which of the four sections it turns on. */
    private void presetPick() {
        LinearLayout body = Hiby.column(this);
        body.addView(note("A preset sets all four sections. Lit means on."));
        String used = Presets.inUse(this);
        if (used == null) Ui.add(body, note("Your current settings aren't saved as a preset."), 4);
        Dialog[] popup = new Dialog[1];
        for (String name : Presets.names(this)) {
            boolean on = name.equals(used);
            LinearLayout plate = Hiby.column(this);
            plate.setBackground(Ui.plate(this, on ? Ui.tint() : Ui.face(), on ? Hiby.ACCENT : Ui.edge()));
            plate.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout line = Hiby.row(this);
            line.addView(Ui.bold(this, name, 15, Hiby.TITLE), Hiby.weighted());
            if (on) line.addView(Ui.small(this, "IN USE", Hiby.ACCENT));
            plate.addView(line);
            boolean[] lit = Presets.sections(this, name);
            LinearLayout chips = Hiby.row(this);
            StringBuilder said = new StringBuilder(name);
            for (int i = 0; i < Presets.SECTIONS.length; i++) {
                TextView chip = Ui.small(this, Presets.SECTIONS[i], lit[i] ? Hiby.LIST_BG : Hiby.LABEL);
                chip.setPadding(dp(8), dp(4), dp(8), dp(4));
                chip.setBackground(Ui.plate(this, lit[i] ? Hiby.ACCENT : Hiby.LIST_BG,
                        lit[i] ? Hiby.ACCENT : Ui.edge()));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
                if (i > 0) p.setMarginStart(dp(6));
                chips.addView(chip, p);
                if (lit[i]) said.append(", ").append(Presets.SECTIONS[i]);
            }
            Ui.add(plate, chips, 8);
            plate.setContentDescription(said + (on ? ", in use" : ""));
            plate.setOnClickListener(v -> {
                popup[0].dismiss();
                Presets.apply(this, name);
                show(null);
            });
            Ui.add(body, plate, 8);
        }
        popup[0] = Popup.show(this, "Preset", body, null, null, "All presets", "Save, import, rename",
                () -> startActivity(new Intent(this, PresetsActivity.class)));
    }

    /** Several bridge changes in order, shown as made at once. */
    private void sendAll(List<String[]> changes) {
        for (String[] c : changes) wantedBridge.put(c[0], c[1]);
        newest = "several";
        show(null);
        Bridge.sendAll(this, main, changes, problem -> {
            newest = null;
            wantedBridge.clear();
            show(problem);
        });
    }

    private static String khz(String hz) {
        try {
            int v = Integer.parseInt(hz);
            return v % 1000 == 0 ? v / 1000 + " kHz" : String.format(java.util.Locale.ROOT, "%.1f kHz", v / 1000f);
        } catch (NumberFormatException e) {
            return hz;
        }
    }

    /** MQA or DSD as HiBy's driver recognised it. */
    private static String quality(String q) {
        switch (q) {
            case "mqastudio": return "  \u00b7  MQA Studio";
            case "mqa": return "  \u00b7  MQA";
            case "mqb": return "  \u00b7  MQB";
            case "dsd": return "  \u00b7  DSD";
            default: return "";
        }
    }

    /** Which kind of output sound goes to; Android does not say which of the two jacks. */
    private void settings(String[] group) {
        Route.header(this, screen, null, true);
        Ui.title(screen, group[0]);
        boolean needsBridge = false, needsSystem = false;
        for (int i = 2; i < group.length; i++) {
            if (find(SYSTEM, group[i]) != null) needsSystem = true;
            else needsBridge = true;
        }
        List<String> problems = new ArrayList<>();
        if (needsSystem && !ready()) problems.add("Audio service unavailable");
        if (needsBridge && !"running".equals(bridge.get("daemon"))) {
            problems.add("Bridge not running (MAGI-R4 firmware needed)");
        }
        String said = error != null ? error : bridge.getOrDefault("error", "");
        if (!said.isEmpty()) problems.add(said);
        if (!problems.isEmpty()) Ui.add(screen, note(String.join("\n", problems)), 10);
        if (page == DEVICE_PAGE) {   // first: how the device looks should not be a scroll away
            Ui.add(screen, Ui.link(this, "Themes", Themes.name(this, Themes.current()), false,
                    v -> startActivity(new Intent(this, ThemesActivity.class))), 18);
        }
        for (int i = 2; i < group.length; i++) {
            String[] c = find(SYSTEM, group[i]);
            boolean viaBridge = c == null;
            Ui.add(screen, row(viaBridge ? find(BRIDGE, group[i]) : c, viaBridge), 18);
        }
    }

    private static String[] find(String[][] table, String key) {
        for (String[] c : table) if (c[0].equals(key)) return c;
        return null;
    }

    private boolean ready() {
        return system != null && "1".equals(system.getString("ready"));
    }

    /** One setting: a switch, a slider, buttons side by side, or a drop-down plate for long lists. */
    private View row(String[] c, boolean viaBridge) {
        String value = viaBridge ? bridge.getOrDefault(c[0], "")
                : system == null ? "" : system.getString(c[0], "");
        String live = viaBridge ? bridge.get("live." + c[0]) : null;
        boolean enabled = !value.isEmpty() && (viaBridge ? "running".equals(bridge.get("daemon")) : ready())
                && applies(c[0]);
        LinearLayout box = Hiby.column(this);
        LinearLayout head = Hiby.row(this);
        head.addView(Hiby.text(this, c[1], 15, Hiby.TITLE), Hiby.weighted());
        TextView note = Hiby.text(this, "", 13, Hiby.ACCENT);
        if (value.isEmpty()) note.setText("Unavailable");
        else if (live != null && !live.isEmpty() && !live.equals(value)) note.setText("live: " + label(live));
        head.addView(note);
        box.addView(head);
        TextView help = Hiby.text(this, help(c[0]), 12, Hiby.LABEL);
        box.addView(help);

        View control;
        if (c.length == 4 && isOn(c[2]) != isOn(c[3])) {
            String on = isOn(c[2]) ? c[2] : c[3], off = isOn(c[2]) ? c[3] : c[2];
            Hiby.Toggle toggle = new Hiby.Toggle(this, c[1]);
            toggle.setChecked(isOn(value));
            toggle.setEnabled(enabled);
            toggle.setOnClickListener(v -> write(c[0], toggle.isChecked() ? on : off, viaBridge));
            head.addView(toggle);
            control = null;
        } else if (c[0].equals("balance") || c[0].equals("dsd_comp") || c[0].equals("vol_boot")
                || c[0].equals("led_bright")) {
            // the values run from the first listed to the last, one apart
            int low = Integer.parseInt(c[2]), high = Integer.parseInt(c[c.length - 1]);
            Hiby.Slider slider = new Hiby.Slider(this, Hiby.Slider.Look.MENU, low, high, 1, false);
            slider.setContentDescription(c[1]);
            slider.setDefault(c[0].equals("balance") ? 0 : c[0].equals("vol_boot") ? 20 : c[0].equals("led_bright") ? 60 : 6);
            slider.show(number(value, low));
            slider.setEnabled(enabled);
            slider.setOnChange(x -> {
                int v = (int) Math.round(x);
                note.setText(String.valueOf(v));
                quietly(c[0], String.valueOf(v));
                return v;
            });
            if (!value.isEmpty()) note.setText(value);
            control = slider;
        } else if (c.length == 2) {
            control = colour(c, value);
        } else if (c[0].equals("charge_limit")
                || c[0].equals("out_rate")) {
            control = Ui.button(this, (value.isEmpty() ? "Unavailable" : name(c, value)) + "   ∨", false,
                    v -> choose(c, value, viaBridge));
        } else {
            String[] labels = new String[c.length - 2];
            for (int i = 0; i < labels.length; i++) labels[i] = shortLabel(c[i + 2]);
            control = Ui.choice(this, labels, value.isEmpty() ? -1 : indexOf(c, value), i -> {
                if (!c[i + 2].equals(value)) pick(c, c[i + 2], viaBridge);
            });
        }
        if (control != null) Ui.add(box, control, 6);
        if (wantedSystem.containsKey(c[0]) || wantedBridge.containsKey(c[0])) {
            // over the lit button of a choice, else over the whole control (a switch: its whole row)
            View busy = control == null ? box : control;
            boolean lit = false;
            if (busy instanceof LinearLayout && control != null && c.length > 2 && indexOf(c, value) >= 0
                    && indexOf(c, value) < ((LinearLayout) busy).getChildCount()) {
                busy = ((LinearLayout) busy).getChildAt(indexOf(c, value));
                lit = true;
            }
            busy.setForeground(new SyncStripes(this, lit));
        }
        if (!enabled) {
            box.setAlpha(0.4f);
            disable(box);
        }
        return box;
    }

    /** Whether a setting does anything with the others as they are. */
    private boolean applies(String key) {
        if (key.equals("vol_boot")) return system != null && "fixed".equals(system.getString("vol_restore"));
        if (!key.startsWith("led_") || key.equals("led_mode")) return true;
        if (system == null || !"custom".equals(system.getString("led_mode"))) return false;
        String parent = key.equals("led_lowbat_level") ? "led_lowbat" : key.equals("led_notif_color") ? "led_notif"
                : key.startsWith("led_q_") ? "led_quality" : null;
        return parent == null || "1".equals(system.getString(parent));
    }

    /** A colour's name button; the LED's own colour also has a palette and the saved colours. */
    private View colour(String[] c, String value) {
        LinearLayout box = Hiby.column(this);
        TextView pick = Ui.button(this, "", false, v -> colours(c, value));
        pick.setText(dotted(rgb(value), colourName(value) + "   \u2228"));
        box.addView(pick);
        if (!c[0].equals("led_color")) return box;

        ColourPad pad = new ColourPad(this, rgb(value));
        pad.setEnabled(applies(c[0]));
        Ui.add(box, pad, 10);
        String[] chosen = {value};
        TextView save = Ui.button(this, saveLabel(value), false, v -> {
            SavedColours.add(this, chosen[0]);
            show(null);
        });
        save.setEnabled(SavedColours.find(this, value) < 0 && SavedColours.find(this, "") >= 0);
        pad.setOnPick(hex -> {
            chosen[0] = hex;
            pick.setText(dotted(rgb(hex), colourName(hex) + "   \u2228"));
            save.setText(saveLabel(hex));
            save.setEnabled(SavedColours.find(this, hex) < 0 && SavedColours.find(this, "") >= 0);
            quietly(c[0], hex);
        }, touching -> picking = touching);
        Ui.add(box, save, 10);
        Ui.add(box, Hiby.text(this, "SAVED COLOURS", 11, Hiby.ACCENT), 12);
        Ui.add(box, savedRow(true, hex -> write(c[0], hex, false)), 6);
        Ui.add(box, Hiby.text(this, "Tap to use it. Hold to remove it.", 12, Hiby.LABEL), 4);
        return box;
    }

    /** The saved slots side by side; empty ones show a plus and do nothing. */
    private LinearLayout savedRow(boolean empties, Consumer<String> use) {
        LinearLayout line = Hiby.row(this);
        String[] saved = SavedColours.all(this);
        for (int i = 0; i < saved.length; i++) {
            if (saved[i].isEmpty() && !empties) continue;
            int slot = i;
            TextView t = Ui.button(this, saved[i].isEmpty() ? "+" : "", false, v -> {
                if (!saved[slot].isEmpty()) use.accept(saved[slot]);
            });
            if (!saved[i].isEmpty()) {
                t.setText(dotted(rgb(saved[i]), ""));
                t.setContentDescription("Saved colour " + (i + 1));
                t.setOnLongClickListener(v -> {
                    if (!empties) return false;
                    SavedColours.remove(this, slot);
                    show(null);
                    return true;
                });
            }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Hiby.dp(this, 48), 1);
            if (line.getChildCount() > 0) p.setMarginStart(Hiby.dp(this, 6));
            line.addView(t, p);
        }
        // in the pop-up only the filled slots show: keep them the same size as on the page
        for (int i = line.getChildCount(); i < saved.length; i++) {
            line.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }
        return line;
    }

    private String colourName(String hex) {
        int at = java.util.Arrays.asList(COLOURS).indexOf(hex.toLowerCase(java.util.Locale.ROOT));
        if (at >= 0) return COLOUR_NAMES[at];
        int slot = SavedColours.find(this, hex);
        return slot >= 0 ? "Saved " + (slot + 1) : "Custom";
    }

    private String saveLabel(String hex) {
        if (SavedColours.find(this, hex) >= 0) return "Saved";
        return SavedColours.find(this, "") >= 0 ? "Save this colour" : "All six saved: hold one to remove it";
    }

    /** The colour list: saved colours first, then each name beside a dot of its colour. */
    private void colours(String[] c, String value) {
        LinearLayout body = Hiby.column(this);
        Dialog[] popup = new Dialog[1];
        boolean any = false;
        for (String s : SavedColours.all(this)) any |= !s.isEmpty();
        if (any) {
            Ui.add(body, Hiby.text(this, "SAVED", 11, Hiby.ACCENT), 0);
            Ui.add(body, savedRow(false, hex -> {
                popup[0].dismiss();
                write(c[0], hex, false);
            }), 6);
        }
        for (int i = 0; i < COLOUR_NAMES.length; i++) {
            String hex = COLOURS[i];
            TextView t = Ui.button(this, "", hex.equalsIgnoreCase(value), v -> {
                popup[0].dismiss();
                write(c[0], hex, false);
            });
            t.setText(dotted(rgb(hex), COLOUR_NAMES[i]));
            Ui.add(body, t, 8);
        }
        popup[0] = Popup.show(this, c[1], body, null, null, null, null);
    }

    /** "(dot) label", the dot outlined so that it shows on a lit button too. */
    private CharSequence dotted(int colour, String label) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xFF000000 | colour);
        dot.setStroke(Hiby.dp(this, 1), Hiby.TITLE);
        dot.setBounds(0, 0, Hiby.dp(this, 16), Hiby.dp(this, 16));
        SpannableString s = new SpannableString("o  " + label);
        s.setSpan(new ImageSpan(dot, ImageSpan.ALIGN_CENTER), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    private static int rgb(String hex) {
        try {
            return Integer.parseInt(hex, 16);
        } catch (NumberFormatException e) {
            return 0x00A0FF;
        }
    }

    private static double number(String s, double otherwise) {
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    /** Writes to the base ROM without rebuilding the page, which would drop the slider under the finger. */
    private void quietly(String key, String value) {
        system.putString(key, value);
        // only the value the finger settles on is sent: the base ROM's script writes each one back after applying
        // it, so a quick run of values can leave an older one in force
        main.removeCallbacksAndMessages(key);
        main.postDelayed(() -> send(key, value), key, 350);
    }

    private void send(String key, String value) {
        if (!Sys.set(this, key, value)) Log.w(TAG, "Not accepted: " + key + "=" + value);
    }

    private static void disable(View v) {
        v.setEnabled(false);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) disable(g.getChildAt(i));
        }
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** What fits on a button in a row of them. */
    private static String shortLabel(String v) {
        switch (v) {
            case "bal_po": case "headphone": return "Headphone";
            case "fast_rolloff": return "Fast";
            case "slow_rolloff": return "Slow";
            case "minimum_phase": return "Min phase";
            case "nocharge": return "No power";
            case "hiby": return "On";
            case "custom": return "Custom";
            case "chevrons": return "Chevrons";
            case "segments": return "Segments";
            case "octagon": return "Octagon";
            case "normal": return "Normal";
            case "large": return "Large";
            case "xl": return "Extra large";
            case "media": return "Media";
            case "volume": return "+ Volume";
            case "all": return "+ Power";
            case "dsd64": case "dsd128": case "dsd256": case "dsd512": return v.substring(3);
            case "schedutil": return "Normal";
            default: return capital(label(v).replace("IIR ", ""));
        }
    }

    private static boolean isOn(String v) {
        return v.equals("1") || v.equals("on") || v.equals("yes");
    }

    /** @returns the position of {@code value} in the setting's list, or of the nearest number in it. */
    private static int indexOf(String[] c, String value) {
        int best = 0;
        double distance = Double.MAX_VALUE;
        for (int i = 2; i < c.length; i++) {
            if (c[i].equals(value)) return i - 2;
            try {
                double d = Math.abs(Double.parseDouble(c[i]) - Double.parseDouble(value));
                if (d < distance) {
                    distance = d;
                    best = i - 2;
                }
            } catch (NumberFormatException ignored) {
                // unavailable or non-numeric value: stay at the start
            }
        }
        return best;
    }

    private static String label(String v) {
        switch (v) {
            case "0": case "off": case "no": return "Off";
            case "1": case "on": case "yes": return "On";
            case "last": return "Keep last";
            case "fixed": return "Fixed level";
            case "bal_po": return "Balanced headphone";
            case "bal_lo": case "lineout": return "Line out";
            case "zoom_a": return "Class A";
            case "zoom_ab": return "Class AB";
            case "transistor_t": return "Transistor";
            case "transistor_n": return "Tube";
            case "power_p": return "P";
            case "power_pplus": return "P+";
            case "magi": return "MAGI";
            case "rail": return "Cage rail";
            case "hazard": return "Hazard spine";
            case "band": return "Command band";
            case "iir_47k": case "iir_50k": case "iir_60k": case "iir_70k": return "IIR " + v.substring(4).toUpperCase();
            case "dsd_low": case "dsd_middle": case "dsd_high": return v.substring(4);
            case "dsd64": case "dsd128": case "dsd256": case "dsd512": return v.toUpperCase();
            default: return v.replace('_', ' ');
        }
    }

    /** A value's name in the setting's own terms. */
    private static String name(String[] c, String value) {
        return label(value);
    }

    private void choose(String[] c, String current, boolean viaBridge) {
        String[] labels = new String[c.length - 2];
        int checked = -1;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = name(c, c[i + 2]);
            if (c[i + 2].equals(current)) checked = i;
        }
        Popup.list(this, c[1], labels, checked, i -> pick(c, c[i + 2], viaBridge));
    }

    /** Writes a chosen value, asking first where it can do harm. */
    private void pick(String[] c, String v, boolean viaBridge) {
        if (v.equals("lineout") || v.equals("bal_lo")) {
            Popup.show(this, "Switch to line out?", Hiby.text(this, v.equals("lineout")
                    ? "The 3.5 mm output will play at fixed full volume and the volume keys won't change it. Use it only "
                    + "with an amplifier or powered speakers, never with headphones or earphones.\n\nIt switches back to "
                    + "headphone when you unplug the cable or restart the player."
                    : "Line out can run at fixed full volume. Disconnect headphones first.", 14, Hiby.LABEL),
                    "Enable", () -> write(c[0], v, viaBridge), null, null);
        } else if (c[0].equals("usb_dac") && !v.equals("off")) {
            Route.confirmDac(this, v, this::sendAll);
        } else write(c[0], v, viaBridge);
    }

    private void write(String key, String value, boolean bridge) {
        if (!bridge) {
            wantedSystem.put(key, value);
            show(null);
            if (!Sys.set(this, key, value)) {
                wantedSystem.remove(key);
                show("Setting was not accepted");
                return;
            }
            // the service can report the old value for a moment: keep the choice on screen until it has caught up
            main.removeCallbacks(settled);
            main.postDelayed(settled, 900);
            return;
        }
        try {
            newest = Bridge.request(this, key, value);
        } catch (java.io.IOException e) {
            Log.w(TAG, "Could not send request", e);
            show("Could not send request");
            return;
        }
        if (!value.equals("refresh")) {
            wantedBridge.put(key, value);
            show(null);
        }
        waitForAck(newest, 0);
    }

    /** Polls the bridge state file for our request sequence; gives up after ~15 s (the bridge reads back every key, which is slow under emulation). */
    private void waitForAck(String want, int tries) {
        main.postDelayed(() -> {
            if (!want.equals(newest)) return;   // a later request replaced this one
            boolean answered = want.equals(readState().get("ack"));
            if (!answered && tries < 60) {
                waitForAck(want, tries + 1);
                return;
            }
            newest = null;
            wantedBridge.clear();   // from here on the screen shows what the bridge says
            show(answered ? null : "Bridge did not answer");
        }, 250);
    }

    private Map<String, String> readState() {
        return Bridge.state(this);
    }

    private static String help(String key) {
        for (String[] h : HELP) if (h[0].equals(key)) return h[1];
        return "";
    }

    private TextView note(String s) {
        return Hiby.text(this, s, 13, Hiby.LABEL);
    }

    private static String prop(String name) {
        try {
            Object v = Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, name);
            return v == null || v.toString().isEmpty() ? "?" : v.toString();
        } catch (ReflectiveOperationException e) {
            return "?";
        }
    }

    private int dp(float v) {
        return Hiby.dp(this, v);
    }
}
