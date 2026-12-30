package org.magir4.audio;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * Applies {@link DspState} to HiBy's vendor audio HAL and keeps it across reboots.
 *
 * @remarks The HAL is reached through the public {@link AudioManager#setParameters} API, exactly like stock
 * Settings. Every command sent is also kept in a small journal so the test harness can check what the app asked
 * for even where the HAL ignores it (the VM's AOSP HAL).
 */
public final class HibyDsp {
    private static final String TAG = "Magir4Dsp";
    private static final String PREFS = "dsp";
    private static final int JOURNAL = 128;   // a full apply is about 70 commands
    private static final Deque<String> journal = new ArrayDeque<>();
    private static HibyDsp instance;

    private final Context ctx;
    private final AudioManager audio;
    private final SharedPreferences prefs;
    private final DspState state = new DspState();

    private HibyDsp(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        audio = this.ctx.getSystemService(AudioManager.class);
        prefs = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        state.load(prefs.getAll());
    }

    /** @returns the process-wide instance, loading saved values on first use. */
    public static synchronized HibyDsp get(Context ctx) {
        if (instance == null) instance = new HibyDsp(ctx);
        return instance;
    }

    /** @returns a copy of the current settings. */
    public synchronized Map<String, String> values() {
        return state.asMap();
    }

    /**
     * Stores and applies one setting.
     *
     * @param key   a {@link DspState} key
     * @param value new value (clamped to stock ranges)
     * @returns the normalised stored value
     * @throws IllegalArgumentException for an unknown key or bad value
     */
    public synchronized String set(String key, String value) {
        List<String> cmds = state.set(key, value);
        save();
        // Items of a disabled block are stored only; enabling the block sends them all.
        if (key.startsWith("mseb.") && !key.equals("mseb.enable") && !"1".equals(state.get("mseb.enable"))) cmds.clear();
        if (key.startsWith("peq.") && !key.equals("peq.enable") && !"1".equals(state.get("peq.enable"))) cmds.clear();
        if (key.equals("mseb.enable") || key.equals("peq.enable")) cmds = blockCommands(key);
        send(cmds);
        return state.get(key);
    }

    /** @returns what a preset would save of the current settings. */
    public synchronized Map<String, String> sound() {
        return state.sound();
    }

    /** Puts a whole preset on at once. */
    public synchronized void load(Map<String, String> preset) {
        state.load(preset);
        save();
        applyAll();
    }

    /** Imports a typed MSEB list; see {@link DspState#importMsebList}. */
    public synchronized List<String> importMsebList(String text) {
        List<String> warn = state.importMsebList(text);
        save();
        applyAll();
        return warn;
    }

    /** Re-sends every setting (boot, HAL restart, or harness request). */
    public synchronized void applyAll() {
        send(state.allCommands());
    }

    /**
     * Imports an AutoEQ profile into the PEQ and applies it.
     *
     * @returns warnings from {@link DspState#importAutoEq}
     */
    public synchronized List<String> importAutoEq(String text) {
        List<String> warn = state.importAutoEq(text);
        save();
        send(blockCommands("peq.enable"));
        return warn;
    }

    /**
     * Imports stock HiBy OS JSON ({@code mseb_data_in_setting_save} / {@code peq_data_in_setting_save}).
     *
     * @param mseb stock MSEB JSON object (key → int), or null
     * @param peq  stock PEQ JSON ({@code {preamp, bands:[{freq,q,gain,filter,enable}]}}), or null
     * @throws JSONException when either value is not stock-shaped JSON
     */
    public synchronized void importStock(String mseb, String peq) throws JSONException {
        if (mseb != null && !mseb.isEmpty()) {
            JSONObject o = new JSONObject(mseb);
            for (String k : DspState.MSEB_ITEMS) if (o.has(k)) state.set("mseb." + k, o.get(k).toString());
        }
        if (peq != null && !peq.isEmpty()) {
            JSONObject o = new JSONObject(peq);
            if (o.has("preamp")) state.set("peq.preamp", o.get("preamp").toString());
            JSONArray bands = o.optJSONArray("bands");
            for (int i = 0; bands != null && i < Math.min(bands.length(), DspState.PEQ_BANDS); i++) {
                JSONObject b = bands.getJSONObject(i);
                for (String f : new String[] {"freq", "q", "gain", "filter"}) {
                    if (b.has(f)) state.set("peq." + i + "." + f, b.get(f).toString());
                }
                if (b.has("enable")) state.set("peq." + i + ".enable", b.getBoolean("enable") ? "1" : "0");
            }
        }
        save();
        applyAll();
    }

    /** @returns stock-format JSON for MSEB, so settings can move back to stock or HiBy Music. */
    public synchronized String exportStockMseb() throws JSONException {
        JSONObject o = new JSONObject();
        for (String k : DspState.MSEB_ITEMS) o.put(k, Integer.parseInt(state.get("mseb." + k)));
        return o.toString();
    }

    /** @returns stock-format PEQ JSON. */
    public synchronized String exportStockPeq() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("preamp", Double.parseDouble(state.get("peq.preamp")));
        o.put("name", "MAGI-R4");
        JSONArray bands = new JSONArray();
        for (int i = 0; i < DspState.PEQ_BANDS; i++) {
            JSONObject b = new JSONObject();
            b.put("freq", Integer.parseInt(state.get("peq." + i + ".freq")));
            b.put("q", Double.parseDouble(state.get("peq." + i + ".q")));
            b.put("gain", Double.parseDouble(state.get("peq." + i + ".gain")));
            b.put("filter", Integer.parseInt(state.get("peq." + i + ".filter")));
            b.put("enable", "1".equals(state.get("peq." + i + ".enable")));
            bands.put(b);
        }
        o.put("bands", bands);
        return o.toString();
    }

    /**
     * Asks the HAL whether it speaks HiBy DSP at all.
     *
     * @returns the raw {@code HIBY_DSP_GET|error} answer; empty when the HAL ignores HiBy commands (AOSP HAL)
     */
    public String probe() {
        String r = audio.getParameters("HIBY_DSP_GET|error");
        return r == null ? "" : r;
    }

    /** @returns the most recent commands sent to the HAL, oldest first. */
    public static List<String> journal() {
        synchronized (journal) {
            return new ArrayList<>(journal);
        }
    }

    /** Empties the journal so a harness check sees only the commands its own action caused. */
    public static void clearJournal() {
        synchronized (journal) {
            journal.clear();
        }
    }

    /** Sends a raw command (harness/RE use only; not persisted). */
    public void raw(String kv) {
        send(java.util.Collections.singletonList(kv));
    }

    private List<String> blockCommands(String enableKey) {
        List<String> all = state.allCommands();
        String prefix = enableKey.startsWith("mseb") ? "HIBY_DSP_SET=enable_mseb" : "HIBY_DSP_SET=enable_peq";
        String items = enableKey.startsWith("mseb") ? "HIBY_DSP_SET=mseb_item" : "HIBY_DSP_SET=peq_";
        List<String> out = new ArrayList<>();
        for (String c : all) if (c.startsWith(prefix) || c.startsWith(items)) out.add(c);
        return out;
    }

    private void send(List<String> cmds) {
        for (String c : cmds) {
            audio.setParameters(c);
            Log.d(TAG, c);
            synchronized (journal) {
                journal.addLast(c);
                while (journal.size() > JOURNAL) journal.removeFirst();
            }
        }
    }

    private void save() {
        SharedPreferences.Editor e = prefs.edit().clear();
        for (Map.Entry<String, String> v : state.asMap().entrySet()) e.putString(v.getKey(), v.getValue());
        e.apply();
    }
}
