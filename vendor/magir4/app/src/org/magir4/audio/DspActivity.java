package org.magir4.audio;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * HiBy sound controls, laid out like stock's MSEB and PEQ screens: MSEB, 10-band PEQ (with AutoEQ import),
 * harmonics, bass boost and per-output digital volume.
 *
 * @remarks All values go through {@link HibyDsp}, which persists them and sends HiBy's HAL commands.
 */
public final class DspActivity extends Activity {
    private static final int[] MSEB_RANGES = {20, 40, 100};
    private static final String[] MSEB_RANGE_NAMES = {"Fine-tuning(±20)", "Middling(±40)", "Excessive(±100)"};
    /** One sentence per MSEB slider, in the same order. */
    private static final String[] MSEB_HELP = {
        "The overall tone, from bright to warm.", "How deep and strong the bass reaches.",
        "Whether bass hits feel quick or weighty.", "How lean or full each note sounds.",
        "Moves vocals back into the mix or pushes them forward.", "The sparkle at the top of higher voices.",
        "Softens or sharpens \"s\" sounds in their lower range.", "Softens or sharpens \"s\" sounds in their higher range.",
        "How snappy drum hits and plucks feel.", "The sense of space in the very highest frequencies.",
    };

    private HibyDsp dsp;
    private LinearLayout screen;
    private int msebRange, band, tabScroll, tab;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Hiby.load(this);
        dsp = HibyDsp.get(this);
        msebRange = getSharedPreferences("ui", MODE_PRIVATE).getInt("mseb_range", 100);
        LinearLayout root = Hiby.column(this);
        ScrollView scroll = new ScrollView(this);
        screen = Hiby.column(this);
        screen.setPadding(dp(20), 0, dp(20), dp(24));
        scroll.addView(screen);
        root.addView(scroll);
        root.setFitsSystemWindows(true);
        setContentView(root);
    }

    /** A preset may have been put on while this screen was behind. */
    @Override protected void onResume() {
        super.onResume();
        build();
    }

    private void build() {
        screen.removeAllViews();
        Map<String, String> v = dsp.values();
        Route.header(this, screen, null, true);
        Ui.title(screen, "Sound tuning");
        if (dsp.probe().isEmpty()) {
            Ui.add(screen, Hiby.text(this, "HiBy DSP not detected: this audio HAL ignores the settings below.", 13,
                    0xFFFF6B6B), 8);
        }
        String preset = Presets.inUse(this);
        Ui.add(screen, Ui.presetCard(this, preset == null ? "Custom" : preset, Presets.describe(dsp.sound()),
                x -> startActivity(new Intent(this, PresetsActivity.class))), 12);
        Ui.add(screen, Ui.choice(this, new String[] {"MSEB", "PEQ", "Graphic", "Extras"}, tab, n -> {
            tab = n;
            build();
        }), 12);
        if (tab == 0) buildMseb(v);
        else if (tab == 1) buildPeq(v);
        else if (tab == 2) buildGraphic();
        else buildExtras(v);
        TextView hint = Hiby.text(this, "Double-tap a slider to reset it", 12, Hiby.LABEL);
        hint.setGravity(Gravity.CENTER);
        Ui.add(screen, hint, 20);
    }

    /** The base ROM's equaliser, apart from HiBy's DSP, so presets do not hold it. */
    private void buildGraphic() {
        header("10-band equaliser");
        help("Drag the points to shape the sound. It stacks with PEQ, so use one or the other, and not with "
                + "LineageOS AudioFX.");
        int[] eq = GraphicEq.load(this);
        if (eq == null) {
            help("Unavailable: the audio service did not answer.");
            return;
        }
        Runnable save = () -> {
            if (!GraphicEq.save(this, eq)) Toast.makeText(this, "Could not save the equalizer", Toast.LENGTH_SHORT).show();
        };
        onOff("Use equalizer", null, eq[GraphicEq.ON] != 0, on -> {
            eq[GraphicEq.ON] = on ? 1 : 0;
            save.run();
            build();
        });
        TextView preset = Ui.button(this, "Preset: " + GraphicEq.PRESET_NAMES[eq[GraphicEq.PRESET]] + "   ∨", false,
                x -> Popup.list(this, "Preset", GraphicEq.PRESET_NAMES, eq[GraphicEq.PRESET], i -> {
                    GraphicEq.usePreset(eq, i);
                    save.run();
                    build();
                }));
        TextView preamp = Hiby.text(this, "", 13, Hiby.ACCENT);
        Hiby.Slider level = new Hiby.Slider(this, Hiby.Slider.Look.MENU, -GraphicEq.MAX_DB, 0, 1, false);
        Runnable showPreamp = () -> {
            preamp.setText("Preamp " + GraphicEq.preamp(eq) + " dB" + (eq[GraphicEq.AUTO] != 0 ? " (automatic)" : ""));
            level.show(GraphicEq.preamp(eq));
        };
        Ui.add(screen, new GraphicEq.Graph(this, eq, () -> {
            preset.setText("Preset: Custom   ∨");
            showPreamp.run();
            save.run();
        }), 12);
        Ui.add(screen, preset, 8);
        onOff("Automatic preamp", "Lowers the level by the largest boost, so boosting never clips",
                eq[GraphicEq.AUTO] != 0, on -> {
                    eq[GraphicEq.AUTO] = on ? 1 : 0;
                    save.run();
                    build();
                });
        Ui.add(screen, preamp, 12);
        level.setContentDescription("Preamp");
        level.setEnabled(eq[GraphicEq.AUTO] == 0);
        level.setAlpha(eq[GraphicEq.AUTO] == 0 ? 1f : 0.4f);
        level.setOnChange(x -> {
            eq[GraphicEq.PRE] = (int) Math.round(x);
            preamp.setText("Preamp " + eq[GraphicEq.PRE] + " dB");
            save.run();
            return eq[GraphicEq.PRE];
        });
        screen.addView(level);
        showPreamp.run();
    }

    private void onOff(String title, String summary, boolean on, java.util.function.Consumer<Boolean> change) {
        LinearLayout line = Hiby.row(this);
        line.setMinimumHeight(dp(52));
        LinearLayout words = Hiby.column(this);
        words.addView(Hiby.text(this, title, 15, Hiby.TITLE));
        if (summary != null) words.addView(Hiby.text(this, summary, 12, Hiby.LABEL));
        line.addView(words, Hiby.weighted());
        Hiby.Toggle toggle = new Hiby.Toggle(this, title);
        toggle.setChecked(on);
        toggle.setOnClickListener(v -> change.accept(toggle.isChecked()));
        line.addView(toggle);
        Ui.add(screen, line, 8);
    }

    private void buildExtras(Map<String, String> v) {
        header("Harmonics & bass");
        help("Harmonics adds extra overtones for a warmer, richer sound.");
        value("harmonic", v, x -> "Harmonics:" + Math.round(x), 0, DspState.HARMONIC_MAX, 1, false, null);
        switchRow("Bass boost", "Adds low-end weight (experimental on R4).", "bass_boost", v);

        header("Digital volume");
        help("Sets the volume in software before the sound leaves that output.");
        switchRow("USB output digital volume", null, "digivol.usb", v);
        switchRow("S/PDIF digital volume", null, "digivol.spdif", v);
        switchRow("Line-out digital volume", null, "digivol.lineout", v);
    }

    private void buildMseb(Map<String, String> v) {
        section("MSEB", "mseb.enable", v);
        help("Shapes the sound with sliders described in everyday words.");
        for (int i = 0; i < DspState.MSEB_ITEMS.length; i++) {
            String key = "mseb." + DspState.MSEB_ITEMS[i], name = DspState.MSEB_LABELS[i];
            LinearLayout words = Hiby.row(this);
            words.setPadding(0, dp(14), 0, 0);
            words.addView(Hiby.text(this, name, 15, Hiby.TITLE), Hiby.weighted());
            TextView number = Ui.small(this, v.get(key), Hiby.ACCENT);
            number.setTextSize(14);
            words.addView(number);
            screen.addView(words);
            help(MSEB_HELP[i]);

            Hiby.Slider slider = new Hiby.Slider(this, Hiby.Slider.Look.MSEB, -msebRange, msebRange, 1, false);
            slider.setContentDescription(name);
            slider.setDefault(0);
            slider.show(Double.parseDouble(v.get(key)));
            slider.setOnChange(x -> {
                String stored = dsp.set(key, String.valueOf(Math.round(x)));
                number.setText(stored);
                return Double.parseDouble(stored);
            });
            screen.addView(slider);
        }
        int current = msebRange == 20 ? 0 : msebRange == 40 ? 1 : 2;
        LinearLayout range = Hiby.row(this);
        range.setMinimumHeight(dp(48));
        range.addView(Hiby.text(this, "Slider range", 14, Hiby.LABEL), Hiby.weighted());
        range.addView(Hiby.text(this, MSEB_RANGE_NAMES[current] + "  ∨", 14, Hiby.VALUE));
        range.setOnClickListener(x -> Popup.list(this, "Slider range", MSEB_RANGE_NAMES, current, i -> {
            msebRange = MSEB_RANGES[i];
            getSharedPreferences("ui", MODE_PRIVATE).edit().putInt("mseb_range", msebRange).apply();
            build();
        }));
        screen.addView(range);
        buttons(Hiby.pill(this, "Reset MSEB", x -> Hiby.confirm(this, "Reset", "Reset to default", () -> {
            for (String k : DspState.MSEB_ITEMS) dsp.set("mseb." + k, "0");
            build();
        })));
    }

    private void buildPeq(Map<String, String> v) {
        section("Parametric EQ", "peq.enable", v);
        help("Boosts or cuts exact frequencies, for tuning to a particular pair of headphones.");
        value("peq.preamp", v, x -> String.format(Locale.ROOT, "Pre Amp:%.2fdB", x), -12, 2, 0.1, false,
                "Pre Amp:-12.00~2.00");
        bandTabs(v);

        String p = "peq." + band + ".";
        value(p + "freq", v, x -> "Frequency:" + Math.round(x) + "Hz", 30, 20000, 1, true, "Frequency:30~20000");
        value(p + "q", v, x -> String.format(Locale.ROOT, "Q:%.2f", x), 0.2, 20, 0.1, false, "Q:0.20~20.00");
        value(p + "gain", v, x -> String.format(Locale.ROOT, "Gain:%.2fdB", x), -9, 9, 0.1, false,
                "Gain:-9.00~9.00");

        int type = Integer.parseInt(v.get(p + "filter"));
        LinearLayout types = Hiby.row(this);
        types.setMinimumHeight(dp(56));
        types.addView(Hiby.text(this, "Type:", 15, Hiby.VALUE), Hiby.weighted());
        types.addView(Hiby.text(this, DspState.PEQ_FILTERS[type] + "  ∇", 15, Hiby.VALUE));
        types.setOnClickListener(x -> Popup.list(this, "Type", DspState.PEQ_FILTERS, type, i -> {
            dsp.set(p + "filter", String.valueOf(i));
            build();
        }));
        screen.addView(types);
        switchRow("Enable:", null, p + "enable", v);

        buttons(Hiby.pill(this, "Import AutoEQ", x -> autoEq()),
                Hiby.pill(this, "Reset PEQ", x -> Hiby.confirm(this, "Reset", "Reset to default", this::resetPeq)));
    }

    private void bandTabs(Map<String, String> v) {
        HorizontalScrollView tabs = new HorizontalScrollView(this);
        tabs.setHorizontalScrollBarEnabled(false);
        tabs.setPadding(0, dp(8), 0, dp(8));
        LinearLayout strip = Hiby.row(this);
        for (int i = 0; i < DspState.PEQ_BANDS; i++) {
            int n = i;
            boolean on = "1".equals(v.get("peq." + i + ".enable"));
            FrameLayout tab = new FrameLayout(this);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(i == band ? Hiby.SELECTED : Hiby.SCREEN_BG);
            bg.setStroke(i == band ? 0 : 1, Hiby.OFF_KNOB);
            tab.setBackground(bg);
            TextView name = Hiby.text(this, "Band" + i, 15, Hiby.VALUE);
            name.setGravity(Gravity.CENTER);
            tab.addView(name, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            if (on) {
                TextView dot = Hiby.text(this, "●", 8, 0xFF00E000);
                tab.addView(dot, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
            }
            tab.setContentDescription("Band" + i + (on ? ", on" : ", off"));
            tab.setSelected(i == band);
            tab.setOnClickListener(x -> {
                band = n;
                tabScroll = tabs.getScrollX();
                build();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(66), dp(42));
            lp.setMarginEnd(dp(4));
            strip.addView(tab, lp);
        }
        tabs.addView(strip);
        screen.addView(tabs);
        tabs.post(() -> tabs.scrollTo(tabScroll, 0));
    }

    private void resetPeq() {
        dsp.set("peq.preamp", "0");
        for (int i = 0; i < DspState.PEQ_BANDS; i++) {
            dsp.set("peq." + i + ".gain", "0");
            dsp.set("peq." + i + ".q", "0.7");
            dsp.set("peq." + i + ".filter", "1");
            dsp.set("peq." + i + ".freq", String.valueOf(DspState.PEQ_DEFAULT_FREQ[i]));
            dsp.set("peq." + i + ".enable", "0");
        }
        build();
    }

    private void autoEq() {
        EditText in = Popup.field(this, InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setMinLines(6);
        in.setHint("Preamp: -6.1 dB\nFilter 1: ON PK Fc 105 Hz Gain -2.3 dB Q 0.70\n…");
        Popup.show(this, "Paste AutoEQ profile", in, "Import", () -> {
            try {
                List<String> warn = dsp.importAutoEq(in.getText().toString());
                toast(warn.isEmpty() ? "Imported" : "Imported with changes:\n" + String.join("\n", warn));
            } catch (IllegalArgumentException e) {
                toast(e.getMessage());
            }
            build();
        }, null, null);
    }

    /**
     * A value label over a PEQ-style slider.
     *
     * @param prompt title of the exact-value dialog opened by tapping the label, or null for none
     */
    private void value(String key, Map<String, String> v, Function<Double, String> format, double min, double max,
            double step, boolean logarithmic, String prompt) {
        TextView label = Hiby.text(this, format.apply(Double.parseDouble(v.get(key))), 15, Hiby.VALUE);
        label.setPadding(0, dp(12), 0, dp(4));
        screen.addView(label);
        Hiby.Slider slider = new Hiby.Slider(this, Hiby.Slider.Look.PEQ, min, max, step, logarithmic);
        slider.setContentDescription(format.apply(Double.parseDouble(v.get(key))));
        slider.show(Double.parseDouble(v.get(key)));
        slider.setDefault(Double.parseDouble(new DspState().get(key)));
        slider.setOnChange(x -> {
            double stored = Double.parseDouble(dsp.set(key, step >= 1 ? String.valueOf(Math.round(x))
                    : String.format(Locale.ROOT, "%.1f", x)));
            label.setText(format.apply(stored));
            slider.setContentDescription(label.getText());
            return stored;
        });
        screen.addView(slider);
        if (prompt != null) label.setOnClickListener(x -> ask(key, prompt));
    }

    private void ask(String key, String title) {
        EditText in = Popup.field(this, 0);
        in.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                | InputType.TYPE_NUMBER_FLAG_SIGNED);
        in.setText(dsp.values().get(key));
        in.selectAll();
        Popup.show(this, title, in, "Confirm", () -> {
            try {
                dsp.set(key, in.getText().toString());
            } catch (IllegalArgumentException e) {
                toast("Not a number");
            }
            build();
        }, null, null);
    }

    private void section(String title, String key, Map<String, String> v) {
        LinearLayout head = Hiby.row(this);
        head.setPadding(0, dp(24), 0, dp(4));
        head.addView(Hiby.text(this, title, 20, Hiby.TITLE), Hiby.weighted());
        head.addView(toggle(title, key, v));
        screen.addView(head);
    }

    private void switchRow(String title, String subtext, String key, Map<String, String> v) {
        LinearLayout line = Hiby.row(this);
        line.setMinimumHeight(dp(64));
        LinearLayout words = Hiby.column(this);
        words.addView(Hiby.text(this, title, 16, Hiby.TITLE));
        if (subtext != null) words.addView(Hiby.text(this, subtext, 14, Hiby.ACCENT));
        line.addView(words, Hiby.weighted());
        line.addView(toggle(title, key, v));
        screen.addView(line);
    }

    private Hiby.Toggle toggle(String description, String key, Map<String, String> v) {
        Hiby.Toggle t = new Hiby.Toggle(this, description);
        t.setChecked("1".equals(v.get(key)));
        t.setOnCheckedChangeListener((b, c) -> {
            dsp.set(key, c ? "1" : "0");
            // the band tabs show which bands are on
            if (key.startsWith("peq.") && !key.equals("peq.enable")) build();
        });
        return t;
    }

    private void buttons(View... views) {
        LinearLayout line = Hiby.row(this);
        line.setGravity(Gravity.CENTER);
        line.setPadding(0, dp(16), 0, 0);
        for (View b : views) {
            LinearLayout.LayoutParams lp = Hiby.weighted();
            lp.setMargins(dp(6), 0, dp(6), 0);
            line.addView(b, lp);
        }
        screen.addView(line);
    }

    private void header(String s) {
        TextView t = Hiby.text(this, s, 20, Hiby.TITLE);
        t.setPadding(0, dp(28), 0, dp(4));
        screen.addView(t);
    }

    private void help(String s) {
        TextView t = Hiby.text(this, s, 13, Hiby.LABEL);
        t.setPadding(0, dp(2), 0, dp(4));
        screen.addView(t);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private int dp(float v) {
        return Hiby.dp(this, v);
    }
}
