package org.magir4.audio;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every HiBy HAL DSP setting MAGI-R4 drives, and the exact {@code HIBY_DSP_SET} strings that apply it.
 *
 * @remarks Pure Java (no Android classes) so the wire format is unit-tested on the host. Formats and ranges match
 * stock HiBy OS 1.80 (see docs/hiby-stack-migration.md). State is a flat {@code key=value} map:
 * {@code mseb.enable}, {@code mseb.<item>}, {@code peq.enable}, {@code peq.preamp}, {@code peq.<0-9>.<field>},
 * {@code harmonic}, {@code bass_boost}, {@code digivol.<usb|spdif|lineout>}.
 *
 * @example
 * <pre>
 * DspState s = new DspState();
 * List&lt;String&gt; cmds = s.set("mseb.mseb_bass0", "25"); // [HIBY_DSP_SET=mseb_item|Amseb_bass0|F25]
 * </pre>
 */
public final class DspState {
    public static final String[] MSEB_ITEMS = {"mseb_master_temp", "mseb_bass0", "mseb_bass1", "mseb_thickness",
        "mseb_vocal", "mseb_female", "mseb_male_vocal", "mseb_female_vocal", "mseb_instruments", "mseb_air"};
    public static final String[] MSEB_LABELS = {"Overall temperature", "Bass extension", "Bass texture",
        "Note thickness", "Voice", "Female overtones", "Sibilance LF", "Sibilance HF", "Impulse response",
        "Air"};
    public static final int MSEB_MAX = 100;
    public static final int PEQ_BANDS = 10;
    public static final int[] PEQ_DEFAULT_FREQ = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    public static final String[] PEQ_FILTERS = {"Low Shelf", "Peaking", "High Shelf"};
    public static final String[] DIGIVOL = {"usb", "spdif", "lineout"};
    public static final int HARMONIC_MAX = 255;

    private final Map<String, String> values = new LinkedHashMap<>();

    public DspState() {
        values.put("mseb.enable", "0");
        for (String k : MSEB_ITEMS) values.put("mseb." + k, "0");
        values.put("peq.enable", "0");
        values.put("peq.preamp", "0.0");
        for (int i = 0; i < PEQ_BANDS; i++) {
            values.put("peq." + i + ".enable", "0");
            values.put("peq." + i + ".filter", "1");
            values.put("peq." + i + ".freq", String.valueOf(PEQ_DEFAULT_FREQ[i]));
            values.put("peq." + i + ".q", "0.7");
            values.put("peq." + i + ".gain", "0.0");
        }
        values.put("harmonic", "0");
        values.put("bass_boost", "0");
        for (String o : DIGIVOL) values.put("digivol." + o, "0");
    }

    /** @returns a copy of every key and its current value, in apply order. */
    public Map<String, String> asMap() {
        return new LinkedHashMap<>(values);
    }

    /** @returns the stored value of {@code key}, or null for an unknown key. */
    public String get(String key) {
        return values.get(key);
    }

    /**
     * Loads saved values, silently skipping unknown keys and invalid values.
     *
     * @param saved a map previously produced by {@link #asMap()}
     */
    public void load(Map<String, ?> saved) {
        for (Map.Entry<String, ?> e : saved.entrySet()) {
            if (e.getValue() == null || !values.containsKey(e.getKey())) continue;
            try {
                set(e.getKey(), e.getValue().toString());
            } catch (IllegalArgumentException ignored) {
                // stale or hand-edited value: keep the default
            }
        }
    }

    /**
     * Validates, normalises and stores one setting.
     *
     * @param key   a state key (see class remarks)
     * @param value the new value; numbers are clamped to stock ranges
     * @returns the HAL commands that apply this one change
     * @throws IllegalArgumentException for an unknown key or a non-numeric value
     */
    public List<String> set(String key, String value) {
        if (!values.containsKey(key)) throw new IllegalArgumentException("unknown key " + key);
        String v = normalise(key, value.trim());
        values.put(key, v);
        return commandsFor(key);
    }

    /** @returns every command needed to put the HAL into this state, in the same order stock uses at boot. */
    public List<String> allCommands() {
        List<String> out = new ArrayList<>();
        for (String o : DIGIVOL) out.addAll(commandsFor("digivol." + o));
        out.addAll(commandsFor("harmonic"));
        out.addAll(commandsFor("bass_boost"));
        out.addAll(commandsFor("mseb.enable"));
        if (on("mseb.enable")) for (String k : MSEB_ITEMS) out.addAll(commandsFor("mseb." + k));
        out.addAll(commandsFor("peq.enable"));
        if (on("peq.enable")) {
            out.addAll(commandsFor("peq.preamp"));
            for (int i = 0; i < PEQ_BANDS; i++) {
                for (String f : new String[] {"freq", "q", "gain", "filter", "enable"}) {
                    out.addAll(commandsFor("peq." + i + "." + f));
                }
            }
        }
        return out;
    }

    /**
     * Replaces the PEQ with an AutoEQ / Equalizer APO "ParametricEQ.txt" profile and enables it.
     *
     * @remarks Uses the first {@link #PEQ_BANDS} {@code ON} filters ({@code PK}, {@code LSC}/{@code LS},
     * {@code HSC}/{@code HS}); unused bands are disabled. Values outside the HAL's ranges are clamped, so check the
     * returned warnings.
     * @param text profile text, e.g. {@code "Preamp: -6.1 dB\nFilter 1: ON PK Fc 105 Hz Gain -2.3 dB Q 0.70"}
     * @returns human-readable warnings (clamped values, ignored lines); empty when imported exactly
     * @throws IllegalArgumentException when the text contains no usable filter
     */
    public List<String> importAutoEq(String text) {
        List<String> warn = new ArrayList<>();
        java.util.regex.Pattern filter = java.util.regex.Pattern.compile(
            "(?i)^\\s*Filter\\s*\\d*\\s*:\\s*ON\\s+(PK|PEQ|LSC|LS|HSC|HS)\\s+Fc\\s+([-\\d.]+)\\s*Hz"
                + "\\s+Gain\\s+([-\\d.]+)\\s*dB(?:\\s+Q\\s+([-\\d.]+))?");
        java.util.regex.Pattern preamp = java.util.regex.Pattern.compile("(?i)^\\s*Preamp\\s*:\\s*([-\\d.]+)\\s*dB");
        List<String[]> bands = new ArrayList<>();
        String pre = "0";
        for (String line : text.split("\\r?\\n")) {
            java.util.regex.Matcher m = preamp.matcher(line);
            if (m.find()) { pre = m.group(1); continue; }
            m = filter.matcher(line);
            if (m.find()) {
                String t = m.group(1).toUpperCase(Locale.ROOT);
                String type = t.startsWith("L") ? "0" : t.startsWith("H") ? "2" : "1";
                bands.add(new String[] {type, m.group(2), m.group(3), m.group(4) == null ? "0.71" : m.group(4)});
            } else if (line.trim().toLowerCase(Locale.ROOT).startsWith("filter")) {
                warn.add("Ignored: " + line.trim());
            }
        }
        if (bands.isEmpty()) throw new IllegalArgumentException("no 'Filter N: ON PK Fc … Hz Gain … dB Q …' lines");
        if (bands.size() > PEQ_BANDS) warn.add("Only the first " + PEQ_BANDS + " of " + bands.size() + " filters fit");
        setChecked("peq.preamp", pre, warn);
        for (int i = 0; i < PEQ_BANDS; i++) {
            if (i < bands.size()) {
                String[] b = bands.get(i);
                values.put("peq." + i + ".filter", b[0]);
                setChecked("peq." + i + ".freq", b[1], warn);
                setChecked("peq." + i + ".gain", b[2], warn);
                setChecked("peq." + i + ".q", b[3], warn);
                values.put("peq." + i + ".enable", "1");
            } else {
                values.put("peq." + i + ".enable", "0");
                values.put("peq." + i + ".gain", "0.0");
            }
        }
        values.put("peq.enable", "1");
        return warn;
    }

    /** Spellings of each MSEB slider accepted in a typed list, in {@link #MSEB_ITEMS} order. */
    private static final String[][] MSEB_NAMES = {
        {"temperature", "overall temperature"}, {"bass extension"}, {"bass texture"}, {"thickness", "note thickness"},
        {"voice", "vocal"}, {"female overtones"}, {"sibilance lf"}, {"sibilance hf"}, {"impulse response"}, {"air"},
    };

    /**
     * Replaces MSEB with a typed list such as {@code "Temperature 28\nBass extension: 25"} and enables it.
     *
     * @remarks Names are the slider labels (any case) or the {@code mseb_*} keys; sliders the list leaves out go to 0.
     * @returns human-readable warnings (clamped values); empty when imported exactly
     * @throws IllegalArgumentException when no line names a slider
     */
    public List<String> importMsebList(String text) {
        java.util.regex.Pattern line = java.util.regex.Pattern.compile(
                "^\\s*([A-Za-z0-9_ ]+?)\\s*[:=]?\\s+([+-]?\\d+)\\s*$");
        String[] found = new String[MSEB_ITEMS.length];
        int count = 0;
        for (String row : text.split("\\r?\\n")) {
            java.util.regex.Matcher m = line.matcher(row);
            if (!m.find()) continue;
            String name = m.group(1).toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            for (int i = 0; i < MSEB_ITEMS.length; i++) {
                if (name.equals(MSEB_ITEMS[i]) || java.util.Arrays.asList(MSEB_NAMES[i]).contains(name)) {
                    found[i] = m.group(2);
                    count++;
                }
            }
        }
        if (count == 0) throw new IllegalArgumentException("no MSEB values found");
        List<String> warn = new ArrayList<>();
        for (int i = 0; i < MSEB_ITEMS.length; i++) {
            setChecked("mseb." + MSEB_ITEMS[i], found[i] == null ? "0" : found[i].replace("+", ""), warn);
        }
        values.put("mseb.enable", "1");
        return warn;
    }

    /** @returns the settings a preset holds: everything except the per-output digital volume switches. */
    public Map<String, String> sound() {
        Map<String, String> out = asMap();
        out.keySet().removeIf(k -> k.startsWith("digivol."));
        return out;
    }

    private void setChecked(String key, String raw, List<String> warn) {
        set(key, raw);
        if (Math.abs(Double.parseDouble(values.get(key)) - Double.parseDouble(raw)) > 0.006) {
            warn.add(key + " " + raw + " clamped to " + values.get(key));
        }
    }

    private boolean on(String key) {
        return "1".equals(values.get(key));
    }

    private List<String> commandsFor(String key) {
        List<String> out = new ArrayList<>();
        String v = values.get(key);
        if (key.equals("mseb.enable")) {
            out.add("HIBY_DSP_SET=enable_mseb|I" + v);
        } else if (key.startsWith("mseb.")) {
            out.add("HIBY_DSP_SET=mseb_item|A" + key.substring(5) + "|F" + v);
        } else if (key.equals("peq.enable")) {
            out.add("HIBY_DSP_SET=enable_peq|I" + v);
        } else if (key.equals("peq.preamp")) {
            out.add("HIBY_DSP_SET=peq_preamp|Apreamp|F" + v);
        } else if (key.startsWith("peq.")) {
            String[] p = key.split("\\.");
            boolean integer = p[2].equals("filter") || p[2].equals("enable");
            out.add("HIBY_DSP_SET=peq_item" + p[1] + "|A" + p[2] + "|" + (integer ? "I" : "F") + v);
        } else if (key.equals("harmonic")) {
            out.add("HIBY_DSP_SET=output_proxy_harmonic_level|I" + v);
        } else if (key.equals("bass_boost")) {
            out.add("HIBY_DSP_SET=output_proxy_bass_boost|I" + v);
        } else if (key.startsWith("digivol.")) {
            out.add("HIBY_DSP_SET=output_proxy_" + key.substring(8) + "_digivol_en|I" + v);
        }
        return out;
    }

    private static String normalise(String key, String v) {
        if (key.endsWith("enable") || key.equals("bass_boost") || key.startsWith("digivol.")) {
            return bool(v) ? "1" : "0";
        }
        if (key.equals("harmonic")) return String.valueOf(clampInt(v, 0, HARMONIC_MAX));
        if (key.startsWith("mseb.")) return String.valueOf(clampInt(v, -MSEB_MAX, MSEB_MAX));
        if (key.equals("peq.preamp")) return num(clamp(v, -12, 2));
        if (key.endsWith(".filter")) return String.valueOf(clampInt(v, 0, 2));
        if (key.endsWith(".freq")) return String.valueOf(clampInt(v, 30, 20000));
        if (key.endsWith(".q")) return num(clamp(v, 0.2, 20));
        if (key.endsWith(".gain")) return num(clamp(v, -9, 9));
        throw new IllegalArgumentException("no rule for " + key);
    }

    private static boolean bool(String v) {
        switch (v.toLowerCase(Locale.ROOT)) {
            case "1": case "on": case "true": case "yes": return true;
            case "0": case "off": case "false": case "no": return false;
            default: throw new IllegalArgumentException("not a switch value: " + v);
        }
    }

    private static int clampInt(String v, int lo, int hi) {
        return (int) Math.round(clamp(v, lo, hi));
    }

    private static double clamp(String v, double lo, double hi) {
        double d;
        try {
            d = Double.parseDouble(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("not a number: " + v);
        }
        if (Double.isNaN(d)) throw new IllegalArgumentException("not a number: " + v);
        return Math.max(lo, Math.min(hi, d));
    }

    /** Two decimals, no trailing zeros beyond one (stock sends Java float text such as {@code -3.5}). */
    private static String num(double d) {
        String s = String.format(Locale.ROOT, "%.2f", d);
        return s.endsWith("0") ? s.substring(0, s.length() - 1) : s;
    }
}
