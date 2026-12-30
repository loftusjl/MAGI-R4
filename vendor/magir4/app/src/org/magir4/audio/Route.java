package org.magir4.audio;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The sound's path, source (work mode) to MAGI-R4 to output, shown and changed the same way on every audio screen
 * (pen boards 23 and 24).
 */
final class Route {
    private static final int WARN = 0xFFFFC400;

    private Route() {
    }

    // ----- what the state says -----

    static List<Outputs.Output> outputs(Map<String, String> st) {
        return Outputs.parse(st.getOrDefault("outputs", ""));
    }

    /** The output in use: the one just chosen if there is one, else what the list says; null if neither. */
    static Outputs.Output active(Map<String, String> st, String chosen) {
        for (Outputs.Output o : outputs(st)) {
            if (chosen == null ? o.active : o.id.equals(chosen)) return o;
        }
        return null;
    }

    static boolean dac(Map<String, String> st) {
        return !"off".equals(st.getOrDefault("usb_dac", "off"));
    }

    static boolean receiver(Map<String, String> st) {
        return !dac(st) && "1".equals(st.get("bt_sink"));
    }

    /** "DAC+PWR → 3.5 mm". */
    static String summary(Map<String, String> st) {
        String[] modes = {"ANDROID", "DAC+PWR", "DAC", "BT IN"};
        String s = modes[WorkModeActivity.mode(st)];
        Outputs.Output o = active(st, null);
        if (o == null) return s;
        String to = o.label();
        return s + " → " + (to.length() > 14 ? to.substring(0, 13) + "…" : to);
    }

    /** Asks the bridge to read the output list again, unless a change is still on its way. */
    static void refresh(Context c) {
        if (!Bridge.state(c).containsKey("outputs") || Bridge.pending(c)) return;
        try {
            Bridge.request(c, "output", "refresh");
        } catch (IOException ignored) {
            // the list stays as it was until the next change
        }
    }

    /** Reads the list now and whenever something is plugged in or connects; unregister it when the screen goes. */
    static AudioDeviceCallback watch(Context c) {
        Handler main = new Handler(Looper.getMainLooper());
        Runnable read = () -> refresh(c);
        AudioDeviceCallback callback = new AudioDeviceCallback() {
            @Override public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
                soon();
            }

            @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
                soon();
            }

            /** The base ROM service needs a moment to see the change too; one read for a burst of changes. */
            private void soon() {
                main.removeCallbacks(read);
                main.postDelayed(read, 500);
            }
        };
        c.getSystemService(AudioManager.class).registerAudioDeviceCallback(callback, main);
        return callback;
    }

    static void unwatch(Context c, AudioDeviceCallback callback) {
        if (callback != null) c.getSystemService(AudioManager.class).unregisterAudioDeviceCallback(callback);
    }

    // ----- the header of every screen but home -----

    /** "‹ MAGI-R4 Audio", then where you are or (with {@code chip}) the route chip that opens Work mode. */
    static void header(Activity a, LinearLayout screen, String here, boolean chip) {
        LinearLayout line = Hiby.row(a);
        line.setMinimumHeight(Hiby.dp(a, 44));
        TextView back = Ui.bold(a, "‹ MAGI-R4 Audio", 15, Hiby.ACCENT);
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setMinHeight(Hiby.dp(a, 44));
        back.setContentDescription("Back to MAGI-R4 Audio");
        back.setOnClickListener(v -> a.startActivity(new Intent(a, AudioConsole.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)));
        line.addView(back);
        TextView where = Hiby.text(a, here == null ? "" : "  /  " + here, 13, Hiby.LABEL);
        line.addView(where, Hiby.weighted());
        if (chip) line.addView(new RouteChip(a));
        Ui.add(screen, line, 8);
    }

    // ----- the outputs -----

    /**
     * "PLAYS ON": wired and Bluetooth always have a button, with the warnings that belong to the choice.
     *
     * @param chosen the output just picked and not yet confirmed, or null
     * @param pick   gets a connected output that was tapped
     */
    static LinearLayout playsOn(Context c, Map<String, String> st, String chosen, Consumer<Outputs.Output> pick) {
        LinearLayout box = Hiby.column(c);
        box.addView(Ui.small(c, "PLAYS ON", Hiby.LABEL));
        boolean receiver = receiver(st);
        Outputs.Output active = active(st, chosen);
        List<Outputs.Output> slots = Outputs.slots(outputs(st));
        String[] labels = new String[slots.size()];
        int selected = -1;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = slots.get(i).label();
            if (active != null && slots.get(i).id.equals(active.id)) selected = i;
        }
        LinearLayout row = Ui.choice(c, labels, selected, i -> {
            Outputs.Output o = slots.get(i);
            if (receiver && !o.wired()) toast(c, "Bluetooth is receiving from your phone. Use wired headphones.");
            else if (o.connected()) pick.accept(o);
            else if (o.wired()) toast(c, "Plug headphones into 3.5 mm or 4.4 mm");
            else c.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        });
        for (int i = 0; i < labels.length; i++) {
            Outputs.Output o = slots.get(i);
            if (o.connected() && !(receiver && !o.wired())) continue;
            row.getChildAt(i).setAlpha(0.45f);
            row.getChildAt(i).setContentDescription(labels[i] + (o.connected() ? ", not available" : ", not connected"));
        }
        if (chosen != null && selected >= 0) row.getChildAt(selected).setForeground(new SyncStripes(c, true));
        Ui.add(box, row, 4);
        if (receiver) warn(c, box, "Bluetooth is receiving from your phone. Use wired headphones.");
        else if (dac(st) && active != null && active.kind.equals("bluetooth")) {
            warn(c, box, "Bluetooth adds delay to computer audio");
        }
        return box;
    }

    private static void warn(Context c, LinearLayout box, String text) {
        TextView t = Hiby.text(c, text, 12, WARN);
        t.setBackgroundColor(Hiby.LIST_BG);   // the work mode rail runs behind it
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.topMargin = Hiby.dp(c, 4);
        box.addView(t, p);
    }

    private static void toast(Context c, String text) {
        Toast.makeText(c, text, Toast.LENGTH_SHORT).show();
    }

    // ----- line out when DAC starts -----

    /** The switch, or null when the bridge is too old to have it. */
    static LinearLayout lineOut(Activity c, Map<String, String> st, Consumer<Boolean> change) {
        String value = st.get("dac_lineout");
        return value == null ? null : lineOutRow(c, "on".equals(value), change);
    }

    private static LinearLayout lineOutRow(Activity c, boolean on, Consumer<Boolean> change) {
        LinearLayout box = Hiby.column(c);
        LinearLayout head = Hiby.row(c);
        head.addView(Ui.bold(c, "Line out when DAC starts", 14, Hiby.TITLE), Hiby.weighted());
        Hiby.Toggle toggle = new Hiby.Toggle(c, "Line out when DAC starts");
        toggle.setChecked(on);
        toggle.setOnClickListener(v -> {
            if (!toggle.isChecked()) {
                change.accept(false);
                return;
            }
            // the first time, say what it does before it can reach anyone's ears
            android.content.SharedPreferences seen = c.getSharedPreferences("route", Context.MODE_PRIVATE);
            if (seen.getBoolean("lineout_explained", false)) {
                change.accept(true);
                return;
            }
            toggle.setChecked(false);
            Popup.show(c, "Line out at full volume?", Hiby.text(c, "DAC mode will play on the cable at fixed full "
                    + "volume, and the volume keys won't change it. Use it only with an amplifier or powered "
                    + "speakers, never with headphones or earphones.", 14, Hiby.LABEL), "Turn on", () -> {
                        seen.edit().putBoolean("lineout_explained", true).apply();
                        toggle.setChecked(true);
                        change.accept(true);
                    }, null, null);
        });
        head.addView(toggle);
        head.setOnClickListener(v -> toggle.performClick());   // the words work too
        box.addView(head);
        box.addView(Hiby.text(c, on ? "Full volume signal: unplug headphones. Put back when DAC mode ends."
                : "Optional. Off: the jack stays as you set it.", 12, on ? WARN : Hiby.LABEL));
        return box;
    }

    // ----- starting DAC mode -----

    /**
     * Confirms DAC mode. With a cable and Bluetooth both connected it asks which plays, cable first.
     *
     * @param dacValue the bridge's usb_dac value to start, "on" or "nocharge"
     * @param start    gets the changes to send, in order
     */
    static void confirmDac(Activity a, String dacValue, Consumer<List<String[]>> start) {
        Map<String, String> st = Bridge.state(a);
        Outputs.Output wired = null, bluetooth = null;
        for (Outputs.Output o : outputs(st)) {
            if (o.wired() && wired == null) wired = o;
            if (o.kind.equals("bluetooth") && bluetooth == null) bluetooth = o;
        }
        String had = st.get("dac_lineout");
        boolean[] lineOut = {"on".equals(had)}, cable = {true};
        LinearLayout body = Hiby.column(a);
        body.setPadding(Hiby.dp(a, 22), Hiby.dp(a, 6), Hiby.dp(a, 22), 0);
        Outputs.Output w = wired, b = bluetooth;
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            body.removeAllViews();
            body.addView(Hiby.text(a, "USB file transfer and USB debugging stop until DAC mode is turned off "
                    + "(wireless debugging keeps working).", 13, Hiby.LABEL));
            if (w != null && b != null) {
                Ui.add(body, Ui.small(a, "PLAY THE COMPUTER THROUGH", Hiby.ACCENT), 14);
                Ui.add(body, Ui.button(a, w.label(), cable[0], v -> {
                    cable[0] = true;
                    draw[0].run();
                }), 6);
                Ui.add(body, Ui.button(a, b.name, !cable[0], v -> {
                    cable[0] = false;
                    lineOut[0] = false;   // line out is a cable
                    draw[0].run();
                }), 6);
                if (!cable[0]) warn(a, body, "Bluetooth adds delay to computer audio");
            }
            if (had != null) {
                Ui.add(body, lineOutRow(a, lineOut[0], on -> {
                    lineOut[0] = on;
                    if (on) cable[0] = true;
                    draw[0].run();
                }), 14);
            }
        };
        draw[0].run();
        Popup.show(a, "Use the R4 as a USB DAC?", body, "Start DAC mode", () -> {
            List<String[]> changes = new ArrayList<>();
            if (had != null && lineOut[0] != "on".equals(had)) {
                changes.add(new String[] {"dac_lineout", lineOut[0] ? "on" : "off"});
            }
            changes.add(new String[] {"usb_dac", dacValue});
            if (w != null && b != null) changes.add(new String[] {"output", cable[0] ? w.id : b.id});
            start.accept(changes);
        }, null, null);
    }
}
