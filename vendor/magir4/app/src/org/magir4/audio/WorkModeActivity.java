package org.magir4.audio;

import android.app.Activity;
import android.media.AudioDeviceCallback;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Stock's "Working mode" list: Android, USB DAC (charging or not) or Bluetooth receiver, applied through {@link Bridge}.
 */
public final class WorkModeActivity extends Activity {
    static final String[] MODES = {"Android Mode", "USB DAC (with power)", "USB DAC (no power)",
        "BT Receiver"};
    private static final String[] HELP = {"The R4 works as a normal player.",
        "A sound card for a computer or phone, charging from it as you listen.",
        "A sound card that draws no charge, to spare a phone's battery.",
        "Plays another device's audio over Bluetooth."};
    /** The bridge's usb_dac value for each mode. */
    private static final String[] DAC = {"off", "on", "nocharge", "off"};
    private static final int BLUETOOTH = 3;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WorkModeView diagram;
    private TextView note;
    private boolean busy;
    private ScrollView scroll;
    private LinearLayout options;
    private AudioDeviceCallback watch;
    private String chosen, seen;   // the output just picked; what the screen was last built from
    private final Runnable look = new Runnable() {
        @Override public void run() {
            redraw();
            main.postDelayed(this, 500);
        }
    };

    static int mode(Map<String, String> st) {
        String dac = st.getOrDefault("usb_dac", "off");
        if (!"off".equals(dac)) return "nocharge".equals(dac) ? 2 : 1;
        return "1".equals(st.get("bt_sink")) ? BLUETOOTH : 0;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Hiby.load(this);
        getWindow().getDecorView().setBackgroundColor(Hiby.LIST_BG);
        scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        LinearLayout screen = Hiby.column(this);
        LinearLayout top = Hiby.column(this);
        top.setPadding(dp(24), 0, dp(16), 0);
        Route.header(this, top, "Work mode", false);
        screen.addView(top);
        TextView title = Hiby.text(this, "Work mode", 30, Hiby.TITLE);
        title.setPadding(dp(24), dp(12), dp(24), dp(2));
        screen.addView(title);
        note = Hiby.text(this, "", 14, Hiby.LABEL);
        note.setPadding(dp(24), 0, dp(24), dp(4));
        note.setMinLines(2);
        screen.addView(note);
        diagram = new WorkModeView(this, this::choose);
        screen.addView(diagram);
        options = Hiby.column(this);
        options.setPadding(dp(22), dp(4), dp(22), dp(24));
        screen.addView(options);
        scroll.addView(screen);
        setContentView(scroll);
    }

    /** The tile or a notification may have changed the mode while this screen was away. */
    @Override protected void onResume() {
        super.onResume();
        if (!busy) show(null);
        watch = Route.watch(this);
        main.post(look);
    }

    @Override protected void onPause() {
        Route.unwatch(this, watch);
        main.removeCallbacks(look);
        super.onPause();
    }

    /** The output list, the mode and the switch can change under this screen. */
    private void redraw() {
        Map<String, String> st = Bridge.state(this);
        String now = st.get("outputs") + "|" + st.get("usb_dac") + "|" + st.get("bt_sink") + "|"
                + st.get("dac_lineout") + "|" + chosen + "|" + remote();
        if (now.equals(seen)) return;
        seen = now;
        diagram.setPlaysOn(!st.containsKey("outputs") ? null : Route.playsOn(this, st, chosen, o -> {
            if (busy || chosen != null) return;
            chosen = o.id;
            send("output", o.id);
        }));
        options.removeAllViews();
        View lineOut = Route.lineOut(this, st, on -> send("dac_lineout", on ? "on" : "off"));
        if (lineOut != null) options.addView(lineOut);
        String remote = remote();
        if (!remote.isEmpty()) {
            LinearLayout row = Hiby.row(this);
            row.addView(Hiby.text(this, "Headset remote buttons", 15, Hiby.TITLE), Hiby.weighted());
            Hiby.Toggle toggle = new Hiby.Toggle(this, "Headset remote buttons");
            toggle.setChecked("1".equals(remote));
            toggle.setOnClickListener(v -> setRemote(toggle.isChecked() ? "1" : "0"));
            row.addView(toggle);
            Ui.add(options, row, 18);
            Ui.add(options, Hiby.text(this, "Lets the buttons on a headset cable control playback.", 12, Hiby.LABEL), 0);
        }
    }

    private String remote() {
        return Sys.get(this).getString("remote", "");
    }

    private void setRemote(String value) {
        diagram.sync();
        boolean accepted = Sys.set(this, "remote", value);
        main.postDelayed(() -> {
            if (accepted) diagram.synced();
            else diagram.syncFailed();
            seen = null;
            redraw();
        }, 300);
    }

    /** One change that is not a mode switch. */
    private void send(String key, String value) {
        diagram.sync();
        redraw();
        List<String[]> one = new ArrayList<>();
        one.add(new String[] {key, value});
        Bridge.sendAll(this, main, one, problem -> {
            chosen = null;
            seen = null;
            redraw();
            if (problem == null) diagram.synced();
            else {
                diagram.syncFailed();
                note.setText(problem);
            }
        });
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void show(String problem) {
        busy = false;
        Map<String, String> st = Bridge.state(this);
        boolean up = "running".equals(st.get("daemon"));
        int current = mode(st);
        note.setText(problem != null ? problem : up ? HELP[current] : "Bridge not running (MAGI-R4 firmware needed)");
        diagram.show(current, up);
    }

    private void fail(String problem) {
        busy = false;
        note.setText(problem);
        diagram.fail();
    }

    private void choose(int mode) {
        if (busy) return;
        Map<String, String> st = Bridge.state(this);
        List<String[]> changes = new ArrayList<>();
        // leave the old mode first, also when only the charging differs
        if (!"off".equals(st.getOrDefault("usb_dac", "off"))) changes.add(new String[] {"usb_dac", "off"});
        if (mode != BLUETOOTH && "1".equals(st.get("bt_sink"))) changes.add(new String[] {"bt_sink", "0"});
        if (mode == BLUETOOTH) changes.add(new String[] {"bt_sink", "1"});
        if ("off".equals(DAC[mode])) {
            apply(changes, 0, mode);
            return;
        }
        Route.confirmDac(this, DAC[mode], extra -> {
            changes.addAll(extra);
            apply(changes, 0, mode);
        });
    }

    /** Sends the changes one after another: the bridge reads only the newest request. */
    private void apply(List<String[]> changes, int at, int mode) {
        if (at == 0) scroll.smoothScrollTo(0, 0);   // the lower modes are tapped with the wave half off screen
        if (at >= changes.size()) {
            busy = false;
            if (mode(Bridge.state(this)) != mode) {
                fail("The R4 did not change mode");
                return;
            }
            note.setText(HELP[mode]);
            diagram.connected();
            return;
        }
        busy = true;
        note.setText("Connecting…");
        diagram.connect(mode, (float) at / changes.size());
        try {
            String seq = Bridge.request(this, changes.get(at)[0], changes.get(at)[1]);
            waitFor(seq, 0, () -> apply(changes, at + 1, mode));
        } catch (IOException e) {
            Log.w("Magir4Audio", "Could not send request", e);
            fail("Could not send request");
        }
    }

    private void waitFor(String seq, int tries, Runnable next) {
        main.postDelayed(() -> {
            Map<String, String> st = Bridge.state(this);
            if (seq.equals(st.get("ack"))) {
                String error = st.getOrDefault("error", "");
                if (error.isEmpty()) next.run();
                else fail(error);
            } else if (tries < 60) waitFor(seq, tries + 1, next);
            else fail("Bridge did not answer");
        }, 250);
    }

    private int dp(float v) {
        return Hiby.dp(this, v);
    }
}
