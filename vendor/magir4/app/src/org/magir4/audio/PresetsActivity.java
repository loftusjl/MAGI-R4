package org.magir4.audio;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;

/**
 * Saved sound presets: tap one to use it, and import from a file, pasted text or a HiBy settings export.
 *
 * @remarks Three texts are understood: an MSEB list ("Temperature 28"), an AutoEQ / Equalizer APO ParametricEQ
 * profile, and stock HiBy OS JSON (an MSEB or PEQ object, or a settings export holding
 * {@code mseb_data_in_setting_save} / {@code peq_data_in_setting_save}).
 */
public final class PresetsActivity extends Activity {
    private static final int PICK_FILE = 1;
    private LinearLayout screen;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Hiby.load(this);
        getWindow().getDecorView().setBackgroundColor(Hiby.LIST_BG);
        ScrollView scroll = new ScrollView(this);
        screen = Hiby.column(this);
        int pad = Hiby.dp(this, 20);
        screen.setPadding(pad, 0, pad, pad);
        scroll.addView(screen);
        scroll.setFitsSystemWindows(true);
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        show();
    }

    private void show() {
        screen.removeAllViews();
        Route.header(this, screen, null, true);
        Ui.title(screen, "Presets");
        LinearLayout top = Hiby.row(this);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -2, 1);
        half.setMarginEnd(Hiby.dp(this, 8));
        top.addView(Ui.button(this, "Save current", true, v -> saveCurrent()), half);
        top.addView(Ui.button(this, "Import...", false, v -> chooseImport()), Hiby.weighted());
        Ui.add(screen, top, 14);

        section("SAVED");
        String used = Presets.inUse(this);
        for (String name : Presets.names(this)) Ui.add(screen, card(name, name.equals(used)), 8);

        section("IMPORT FROM");
        Ui.add(screen, Ui.link(this, "A file on the R4", "MSEB list (.txt) or AutoEQ ParametricEQ.txt", false,
                v -> pickFile()), 8);
        Ui.add(screen, Ui.link(this, "Pasted text", "An AutoEQ profile or a list of MSEB values", false,
                v -> paste()), 8);
        Ui.add(screen, Ui.link(this, "HiBy settings export", "Its MSEB / PEQ JSON", false, v -> pickFile()), 8);
    }

    private void section(String label) {
        Ui.add(screen, Ui.small(this, label, Hiby.ACCENT), 22);
    }

    private View card(String name, boolean used) {
        LinearLayout line = Hiby.row(this);
        line.setBackground(Ui.plate(this, used ? Ui.tint() : Ui.face(), used ? Hiby.ACCENT : Ui.edge()));
        line.setPadding(Hiby.dp(this, 14), Hiby.dp(this, 8), Hiby.dp(this, 4), Hiby.dp(this, 8));
        LinearLayout words = Hiby.column(this);
        words.addView(Ui.bold(this, name, 17, Hiby.TITLE));
        words.addView(Hiby.text(this, Presets.kind(this, name) + (used ? "  -  in use" : ""), 13, Hiby.LABEL));
        line.addView(words, Hiby.weighted());
        if (!Presets.builtIn(name)) {
            TextView more = Hiby.text(this, "⋯", 22, Hiby.LABEL);
            more.setContentDescription("Options for " + name);
            more.setGravity(android.view.Gravity.CENTER);
            more.setOnClickListener(v -> options(name));
            line.addView(more, new LinearLayout.LayoutParams(Hiby.dp(this, 48), Hiby.dp(this, 48)));
        }
        line.setMinimumHeight(Hiby.dp(this, 64));
        line.setContentDescription(name + (used ? ", in use" : ""));
        line.setOnClickListener(v -> {
            Presets.apply(this, name);
            show();
        });
        return line;
    }

    private void options(String name) {
        String[] what = {"Replace with current settings", "Rename", "Delete"};
        Popup.list(this, name, what, -1, i -> {
            if (i == 0) {
                Presets.save(this, name);
                show();
            } else if (i == 1) {
                ask("Rename", name, to -> {
                    Presets.rename(this, name, to);
                    show();
                });
            } else {
                Hiby.confirm(this, "Delete", "Delete \"" + name + "\"?", () -> {
                    Presets.delete(this, name);
                    show();
                });
            }
        });
    }

    /** Asks for a preset name; one that is taken gets a number, so nothing is overwritten unasked. */
    private void ask(String title, String suggestion, Consumer<String> then) {
        EditText in = Popup.field(this, InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        in.setText(suggestion);
        in.selectAll();
        Popup.show(this, title, in, "Confirm", () -> {
            String wanted = in.getText().toString().trim();
            if (wanted.isEmpty() || wanted.equals(suggestion) && title.equals("Rename")) return;
            String name = wanted;
            for (int n = 2; Presets.exists(this, name); n++) name = wanted + " " + n;
            then.accept(name);
        }, null, null);
    }

    private void saveCurrent() {
        ask("Save current as", "My preset", name -> {
            Presets.save(this, name);
            show();
        });
    }

    private void chooseImport() {
        Popup.list(this, "Import from", new String[] {"A file on the R4", "Pasted text"}, -1, i -> {
            if (i == 0) pickFile();
            else paste();
        });
    }

    private void pickFile() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*"), PICK_FILE);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_FILE || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            // a preset is a few kilobytes; anything far bigger is the wrong file
            byte[] body = in.readNBytes(1 << 20);
            String name = uri.getLastPathSegment().replaceAll(".*[/:]", "").replaceAll("\\.[A-Za-z]+$", "");
            take(new String(body, StandardCharsets.UTF_8), name);
        } catch (IOException | RuntimeException e) {
            Log.w("Magir4Audio", "Could not read " + uri, e);
            toast("Could not read that file");
        }
    }

    private void paste() {
        EditText in = Popup.field(this, InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        in.setMinLines(6);
        in.setMaxLines(12);
        in.setHint("Temperature 28\nBass extension 25\n…\nor\nPreamp: -6.1 dB\nFilter 1: ON PK Fc 105 Hz …");
        Popup.show(this, "Paste a preset", in, "Import", () -> take(in.getText().toString(), "Imported"), null, null);
    }

    /** Puts an imported text on, then offers to save it under a name. */
    private void take(String text, String suggestion) {
        HibyDsp dsp = HibyDsp.get(this);
        java.util.Map<String, String> before = dsp.sound();
        try {
            // what the import does not mention starts flat, so a preset sounds the same whatever was on before
            dsp.load(new DspState().sound());
            List<String> warn = read(dsp, text.trim());
            if (!warn.isEmpty()) toast("Imported with changes:\n" + String.join("\n", warn));
        } catch (IllegalArgumentException | JSONException e) {
            dsp.load(before);
            toast("Nothing to import: " + e.getMessage());
            show();
            return;
        }
        show();
        ask("Save preset as", suggestion, name -> {
            Presets.save(this, name);
            show();
        });
    }

    private static List<String> read(HibyDsp dsp, String text) throws JSONException {
        if (text.startsWith("{")) {
            JSONObject o = new JSONObject(text);
            String mseb = o.optString("mseb_data_in_setting_save", o.has("mseb_master_temp") ? text : "");
            String peq = o.optString("peq_data_in_setting_save", o.has("bands") ? text : "");
            if (mseb.isEmpty() && peq.isEmpty()) throw new IllegalArgumentException("no MSEB or PEQ in that JSON");
            dsp.importStock(mseb, peq);
            if (!mseb.isEmpty()) dsp.set("mseb.enable", "1");
            if (!peq.isEmpty()) dsp.set("peq.enable", "1");
            return List.of();
        }
        if (text.matches("(?is).*filter\\s*\\d*\\s*:.*")) return dsp.importAutoEq(text);
        return dsp.importMsebList(text);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }
}
