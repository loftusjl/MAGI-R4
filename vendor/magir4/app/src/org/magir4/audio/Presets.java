package org.magir4.audio;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Named sound setups: MSEB, PEQ, harmonics and bass boost. "Flat" is built in and cannot be changed.
 */
final class Presets {
    static final String FLAT = "Flat";

    private Presets() {
    }

    /** Starting points that come with the player: the gain of the ten bands, 31 Hz to 16 kHz, in dB. */
    private static final String[][] BUILT_IN = {
        {"Rock", "4 3 2 0 -1 -1 1 2 3 3"},
        {"Pop", "3 3 2 0 0 2 3 2 1 1"},
        {"R&B", "4 5 4 2 -1 -1 1 2 2 1"},
        {"Classical", "3 2 1 0 0 0 -1 -1 2 3"},
    };

    static boolean builtIn(String name) {
        if (FLAT.equals(name)) return true;
        for (String[] p : BUILT_IN) if (p[0].equals(name)) return true;
        return false;
    }

    /** A parametric EQ with these gains, lowered beforehand by the largest boost so that nothing clips. */
    private static Map<String, String> curve(String gains) {
        DspState s = new DspState();
        String[] g = gains.split(" ");
        int top = 0;
        s.set("peq.enable", "1");
        for (int i = 0; i < g.length; i++) {
            top = Math.max(top, Integer.parseInt(g[i]));
            s.set("peq." + i + ".gain", g[i]);
            s.set("peq." + i + ".enable", "1");
        }
        s.set("peq.preamp", String.valueOf(-top));
        return s.sound();
    }

    private static SharedPreferences store(Context c) {
        return c.getSharedPreferences("presets", Context.MODE_PRIVATE);
    }

    /** @returns the saved names, {@link #FLAT} first. */
    static List<String> names(Context c) {
        List<String> names = new ArrayList<>(store(c).getAll().keySet());
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        for (int i = BUILT_IN.length - 1; i >= 0; i--) names.add(0, BUILT_IN[i][0]);
        names.add(0, FLAT);
        return names;
    }

    static boolean exists(Context c, String name) {
        for (String[] p : BUILT_IN) if (p[0].equalsIgnoreCase(name)) return true;
        return FLAT.equalsIgnoreCase(name) || store(c).contains(name);
    }

    private static Map<String, String> get(Context c, String name) {
        if (FLAT.equals(name)) return new DspState().sound();
        for (String[] p : BUILT_IN) if (p[0].equals(name)) return curve(p[1]);
        Map<String, String> out = new LinkedHashMap<>();
        try {
            JSONObject o = new JSONObject(store(c).getString(name, "{}"));
            for (Iterator<String> i = o.keys(); i.hasNext(); ) {
                String k = i.next();
                out.put(k, o.getString(k));
            }
        } catch (JSONException e) {
            android.util.Log.w("Magir4Audio", "Unreadable preset " + name, e);
        }
        return out;
    }

    static void save(Context c, String name) {
        store(c).edit().putString(name, new JSONObject(HibyDsp.get(c).sound()).toString()).apply();
    }

    static void apply(Context c, String name) {
        Map<String, String> preset = get(c, name);
        if (!preset.isEmpty()) HibyDsp.get(c).load(preset);
    }

    static void rename(Context c, String from, String to) {
        SharedPreferences s = store(c);
        String body = s.getString(from, null);
        if (body != null) s.edit().remove(from).putString(to, body).apply();
    }

    static void delete(Context c, String name) {
        store(c).edit().remove(name).apply();
    }

    /** @returns the preset whose settings are on now, or null when they have been changed by hand. */
    static String inUse(Context c) {
        Map<String, String> now = HibyDsp.get(c).sound();
        for (String name : names(c)) {
            if (audible(get(c, name)).equals(audible(now))) return name;
        }
        return null;
    }

    /** Settings behind a switched-off MSEB or PEQ make no difference, so they are not compared. */
    private static Map<String, String> audible(Map<String, String> m) {
        Map<String, String> out = new LinkedHashMap<>(m);
        if (!"1".equals(m.get("mseb.enable"))) out.keySet().removeIf(k -> k.startsWith("mseb.mseb_"));
        if (!"1".equals(m.get("peq.enable"))) out.keySet().removeIf(k -> k.startsWith("peq.") && !k.equals("peq.enable"));
        return out;
    }

    static final String[] SECTIONS = {"MSEB", "PEQ", "HARMONICS", "BASS"};

    /** Which of {@link #SECTIONS} a preset turns on. */
    static boolean[] sections(Context c, String name) {
        Map<String, String> m = get(c, name);
        return new boolean[] {"1".equals(m.get("mseb.enable")), "1".equals(m.get("peq.enable")),
            !"0".equals(m.getOrDefault("harmonic", "0")), !"0".equals(m.getOrDefault("bass_boost", "0"))};
    }

    /** @returns what a preset uses, such as "MSEB" or "PEQ, 3 bands". */
    static String kind(Context c, String name) {
        return describe(get(c, name));
    }

    static String describe(Map<String, String> m) {
        List<String> parts = new ArrayList<>();
        if ("1".equals(m.get("mseb.enable"))) parts.add("MSEB");
        if ("1".equals(m.get("peq.enable"))) {
            int bands = 0;
            for (int i = 0; i < DspState.PEQ_BANDS; i++) if ("1".equals(m.get("peq." + i + ".enable"))) bands++;
            parts.add("PEQ, " + bands + " bands");
        }
        return parts.isEmpty() ? "MSEB and PEQ off" : String.join("  +  ", parts);
    }
}
