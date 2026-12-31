package org.magir4.audio;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * "MAGI-R4 Themes": how the device looks, each choice shown before or as it is made. A theme goes on at once; the
 * top bar's style, battery and height are drawn in the preview first and go on with Apply.
 */
public final class ThemesActivity extends Activity {
    private static final List<String> EVANGELION = Arrays.asList("magi-amber", "unit-01", "unit-00", "unit-02");
    private static final List<String> STOCK = Arrays.asList("hiby", Themes.ANDROID);
    private static final String[][] BAR_SIZES = {{"normal", "Normal"}, {"large", "Large"}, {"xl", "Extra large"}};
    private static final String[][] TOP_BARS = {{"magi", "MAGI"}, {"rail", "Cage rail"}};
    private static final String[][] MORE_BARS = {{"hazard", "Hazard spine"}, {"band", "Command band"}};
    private static final String[][] GAUGES = {{"segments", "Segments"}, {"chevrons", "Chevrons"}, {"octagon", "Octagon"}};
    private static final String[][] LOCKS = {
        {LockService.OFF, "Android default", "No MAGI-R4 lock screen"},
        {LockView.MAGI, "MAGI consensus", "Slide: three computers vote you in"},
        {LockView.SYNC, "Sync ratio", "Slide: two waves lock into one"},
        {LockView.FIELD, "A.T. field", "Push up: the barrier shatters"},
        {LockView.CAGE, "Cage bulkhead", "Slide: locks release, doors part"},
        {LockView.DECK, "M4RT33 tape deck", "Drag: clamps pull back, deck ejects"}};
    private static final int ICONS = 1, TOP_BAR = 2, LOCK = 3;
    private static final String[] TABS = {"Theme", "Icons", "Top bar", "Lock"};

    private static final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private static final Map<String, Bitmap> thumbnails = new HashMap<>();
    // static: a theme change recreates this screen
    private static final Map<String, String> queued = new HashMap<>();   // top bar choices not applied yet
    private static int tab;
    private static String[] pendingIcons;   // frame, pack and theme colours ("on" or "") being applied
    private static String askedFor;         // the pack Lawnchair's sheet is asking about
    private static Map<String, ?> before;   // the choice to go back to if it is turned down
    private static boolean drawing;

    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout screen, head, foot;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Hiby.load(this);
        getWindow().getDecorView().setBackgroundColor(Hiby.LIST_BG);
        ScrollView scroll = new ScrollView(this);
        scroll.setId(android.R.id.list);   // keeps the scroll position across the colour change
        screen = Hiby.column(this);
        screen.setPadding(0, 0, 0, dp(24));
        scroll.addView(screen);
        head = Hiby.column(this);   // the preview and the tabs stay put while the choices scroll
        LinearLayout all = Hiby.column(this);
        all.setFitsSystemWindows(true);
        all.addView(head);
        all.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        foot = Hiby.row(this);   // Cancel and Apply, held at the bottom while changes are queued
        all.addView(foot);
        setContentView(all);
    }

    private final Runnable answer = this::checkAnswer;

    @Override protected void onPause() {
        main.removeCallbacks(answer);
        super.onPause();
    }

    /** Lawnchair's sheet says nothing when it closes: its report of the selected pack does. */
    private void checkAnswer() {
        if (askedFor == null) return;
        if (!askedFor.equals(IconPacks.selected(this))) {
            IconPacks.restore(this, before);
            Toast.makeText(this, "Not applied: your icons are as they were", Toast.LENGTH_LONG).show();
        }
        IconPacks.asking = false;
        askedFor = null;
        before = null;
        pendingIcons = null;
        show();
    }

    @Override protected void onResume() {
        super.onResume();
        if (askedFor != null) main.postDelayed(answer, 1500);
        show();
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (isFinishing()) {
            queued.clear();
        }
        super.onDestroy();
    }

    private void show() {
        screen.removeAllViews();
        head.removeAllViews();
        String current = Themes.current();
        LinearLayout top = Hiby.column(this);
        top.setPadding(dp(16), dp(8), dp(16), 0);
        Route.header(this, top, null, true);
        head.addView(top);
        hero(current);
        LinearLayout tabs = Hiby.column(this);
        tabs.setPadding(dp(16), dp(8), dp(16), dp(8));
        tabs.addView(Ui.choice(this, TABS, tab, i -> {
            tab = i;
            ((ScrollView) screen.getParent()).scrollTo(0, 0);
            show();
        }));
        head.addView(tabs);
        if (tab == ICONS) {
            note("For the home screen and app list. Tap a style; the first time, Lawnchair asks you to confirm it.");
            iconStyles();
        } else if (tab == LOCK) {
            note("A PIN or pattern, if you have one, is still asked for after the gesture.");
            String chosen = Device.get("lock", LockService.OFF);
            for (String[] lock : LOCKS) {
                if (lock[0].equals(LockView.DECK) && !Deck.available(this)) continue;
                screen.addView(lockCard(lock, lock[0].equals(chosen)));
            }
        } else if (tab == TOP_BAR) {
            note("The top bar, its battery and its height. Choose, check the preview, then Apply.");
            header("Style");
            chips("topbar", "magi", TOP_BARS);
            chips("topbar", "magi", MORE_BARS);
            header("Battery");
            chips("battery", "chevrons", GAUGES);
            header("Height");
            chips("barsize", "normal", BAR_SIZES);
        } else {
            note("Quick settings, system controls and MAGI-R4 wear the chosen theme.");
            switchRow("Match theme and wallpaper", "Picking one sets the other", "match_wallpaper");
            switchRow("Keep M4RT33 in step", "M4RT33 wears this theme too", "theme_sync");
            section("Evangelion", EVANGELION, current);
            section("HiBy and Android", STOCK, current);
            List<String> rest = new ArrayList<>(Themes.ids(this));
            rest.removeAll(EVANGELION);
            rest.removeAll(STOCK);
            section("More from M4RT33", rest, current);
            wallpapers();
        }
        footer();
    }

    /** What the choices look like together; on the Lock screen tab, the chosen lock screen. */
    private void hero(String current) {
        String lock = Device.get("lock", LockService.OFF);
        View view;
        if (tab == LOCK && !LockService.OFF.equals(lock)) {
            view = new LockView(this, lock, null);
        } else {
            String[] icons = icons();
            HeroPreview hero = new HeroPreview(this, current, setting("topbar", "magi"),
                    setting("battery", "chevrons"), setting("barsize", "normal"), icons[0], icons[1],
                    !icons[2].isEmpty());
            if (Themes.hasWallpaper(this, current)) thumbnail(current, hero::setWallpaper);
            view = hero;
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(176));
        p.setMargins(dp(16), dp(8), dp(16), 0);
        head.addView(view, p);
    }

    /** A property as last picked here, or as it is. */
    private static String setting(String key, String fallback) {
        String picked = queued.get(key);
        return picked != null ? picked : Device.get(key, fallback);
    }

    /** One row of choices for a top bar property. */
    private void chips(String key, String fallback, String[][] choices) {
        String[] labels = new String[choices.length];
        int selected = -1;
        for (int i = 0; i < choices.length; i++) {
            labels[i] = choices[i][1];
            if (choices[i][0].equals(setting(key, fallback))) selected = i;
        }
        LinearLayout line = Hiby.column(this);
        line.setPadding(dp(16), dp(4), dp(16), dp(4));
        line.addView(Ui.choice(this, labels, selected, i -> {
            if (choices[i][0].equals(Device.get(key, fallback))) queued.remove(key);
            else queued.put(key, choices[i][0]);
            show();
        }));
        screen.addView(line);
    }

    private void footer() {
        foot.removeAllViews();
        foot.setPadding(0, 0, 0, 0);
        if (queued.isEmpty() && !drawing) return;
        if (drawing) {
            foot.setPadding(dp(16), dp(8), dp(16), dp(10));
            foot.addView(Ui.button(this, "Drawing icons\u2026", false, v -> { }), Hiby.weighted());
            return;
        }
        foot.setPadding(dp(16), dp(8), dp(16), dp(10));
        for (boolean apply : new boolean[] {false, true}) {
            TextView button = Ui.button(this, apply ? "Apply" : "Cancel", apply, v -> {
                if (apply) {
                    for (Map.Entry<String, String> e : queued.entrySet()) {
                        // Sys knows the bar's height by the Android 14 name
                        Sys.set(this, e.getKey().equals("barsize") ? "bar_size" : e.getKey(), e.getValue());
                    }
                }
                queued.clear();
                show();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.setMargins(dp(4), 0, dp(4), 0);
            foot.addView(button, p);
        }
    }

    /** The chosen frame, pack and theme colours. */
    private String[] icons() {
        return pendingIcons != null ? pendingIcons
                : new String[] {IconPacks.choice(this), IconPacks.pack(this), IconPacks.tinted(this) ? "on" : ""};
    }

    private void iconStyles() {
        String style = icons()[0], pack = icons()[1];
        boolean tint = !icons()[2].isEmpty();
        toggleRow("Theme colours", "Icons are redrawn in the theme's colours", tint,
                on -> queueIcons(style, pack, on));
        header("Frame");
        for (String[] s : IconPacks.STYLES) {
            iconRow(s[1], s[1] + " frame", s[0].equals(style), s[0], getPackageName(),
                    () -> queueIcons(s[0], pack, tint));
        }
        header("Icons");
        iconRow("Each app's own", "Each app's own icons", pack.isEmpty(), IconPacks.STOCK, getPackageName(),
                () -> queueIcons(style, "", tint));
        Map<String, String> packs = IconPacks.installed(this);
        for (Map.Entry<String, String> p : packs.entrySet()) {
            iconRow(p.getValue(), p.getValue() + " icons", p.getKey().equals(pack), IconPacks.STOCK, p.getKey(),
                    () -> queueIcons(style, p.getKey(), tint));
        }
        if (packs.isEmpty()) note("Icon packs you install appear here.");
    }

    /** A choice with {@code from}'s app icon, framed as {@code frame}, to show it. */
    private void iconRow(String name, String spoken, boolean on, String frame, String from,
            Runnable pick) {
        LinearLayout line = Hiby.row(this);
        line.setPadding(dp(16), dp(6), dp(16), dp(6));
        line.addView(new Hiby.Radio(this, on), new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView label = Hiby.text(this, name, 18, Hiby.TITLE);
        label.setPadding(dp(12), 0, dp(8), 0);
        line.addView(label, Hiby.weighted());
        ImageView sample = new ImageView(this);
        try {
            android.graphics.drawable.Drawable own = getPackageManager().getApplicationIcon(from);
            boolean tint = !icons()[2].isEmpty();
            if (IconPacks.ours(frame, tint)) {
                String plate = IconPacks.generated(frame) ? frame : "none";
                Bitmap art = IconPacks.art(own, plate, false);
                if (tint) art = IconPacks.recolour(this, art, plate, IconPacks.glyph(own, plate));
                Bitmap b = Bitmap.createBitmap(dp(48), dp(48), Bitmap.Config.ARGB_8888);
                IconPacks.draw(this, new Canvas(b), art, plate, 0, 0, dp(48));
                sample.setImageBitmap(b);
            } else {
                sample.setImageDrawable(own);
            }
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            Log.w("Magir4Icons", "no icon for " + from, e);
        }
        line.addView(sample, new LinearLayout.LayoutParams(dp(48), dp(48)));
        line.setContentDescription(spoken + (on ? ", selected" : ""));
        line.setOnClickListener(v -> pick.run());
        screen.addView(line);
    }

    /** Applied at once: the only confirmation is Lawnchair's own, the first time. */
    private void queueIcons(String style, String pack, boolean tint) {
        if (drawing || askedFor != null) return;
        if (style.equals(IconPacks.choice(this)) && pack.equals(IconPacks.pack(this))
                && tint == IconPacks.tinted(this)) {
            return;
        }
        pendingIcons = new String[] {style, pack, tint ? "on" : ""};
        Map<String, ?> was = IconPacks.snapshot(this);
        Context app = getApplicationContext();
        drawing = true;
        IconPacks.asking = true;
        show();
        new Thread(() -> {
            String use = null, problem = null;
            try {
                use = IconPacks.apply(app, style, pack, tint);
            } catch (IOException | RuntimeException e) {
                Log.w("Magir4Icons", "could not apply the icons", e);
                problem = "Could not apply those icons";
            }
            String ask = use, failed = problem;
            main.post(() -> {
                drawing = false;
                if (failed != null) Toast.makeText(app, failed, Toast.LENGTH_LONG).show();
                if (ask != null && !isDestroyed()) {
                    askedFor = ask;
                    before = was;
                    startActivity(IconPacks.useInLauncher(ask));
                } else {
                    if (ask != null) IconPacks.restore(app, was);
                    IconPacks.asking = false;
                    pendingIcons = null;
                }
                if (!isDestroyed()) show();
            });
        }).start();
    }

    private void toggleRow(String title, String summary, boolean on, Consumer<Boolean> change) {
        LinearLayout line = Hiby.row(this);
        line.setPadding(dp(24), dp(12), dp(24), 0);
        LinearLayout words = Hiby.column(this);
        words.addView(Hiby.text(this, title, 17, Hiby.TITLE));
        words.addView(Hiby.text(this, summary, 13, Hiby.LABEL));
        line.addView(words, Hiby.weighted());
        Hiby.Toggle toggle = new Hiby.Toggle(this, title);
        toggle.setChecked(on);
        toggle.setOnClickListener(v -> change.accept(toggle.isChecked()));
        line.addView(toggle);
        screen.addView(line);
    }

    private void apply(String id) {
        Sys.set(this, "theme", id);   // and its wallpaper, if the two are matched
        main.postDelayed(this::show, 300);   // the colour change usually recreates this screen itself
    }

    private void pickWallpaper(String id) {
        if (Themes.matchWallpaper() && !id.equals(Themes.current())) {
            apply(id);
            return;
        }
        Context app = getApplicationContext();
        new Thread(() -> {
            try {
                Themes.setWallpaper(app, id);
            } catch (IOException | RuntimeException e) {
                Log.w("Magir4Wallpaper", "Could not set wallpaper " + id, e);
            }
        }).start();
    }

    private void switchRow(String title, String summary, String key) {
        LinearLayout line = Hiby.row(this);
        line.setPadding(dp(24), dp(12), dp(24), 0);
        LinearLayout words = Hiby.column(this);
        words.addView(Hiby.text(this, title, 17, Hiby.TITLE));
        words.addView(Hiby.text(this, summary, 13, Hiby.LABEL));
        line.addView(words, Hiby.weighted());
        Hiby.Toggle toggle = new Hiby.Toggle(this, title);
        toggle.setChecked(!"0".equals(Device.get(key, "1")));
        toggle.setOnClickListener(v -> Device.set(this, key, toggle.isChecked() ? "1" : "0"));
        line.addView(toggle);
        screen.addView(line);
    }

    private View lockCard(String[] lock, boolean selected) {
        String id = lock[0];
        LinearLayout line = Hiby.row(this);
        line.setPadding(dp(16), dp(8), dp(16), dp(8));
        line.addView(new Hiby.Radio(this, selected), new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout words = Hiby.column(this);
        words.setPadding(dp(12), 0, dp(8), 0);
        words.addView(Hiby.text(this, lock[1], 18, Hiby.TITLE));
        words.addView(Hiby.text(this, lock[2], 14, Hiby.LABEL));
        if (!LockService.OFF.equals(id)) {
            TextView tryIt = Hiby.pill(this, "Try it",
                    v -> startActivity(new Intent(this, LockActivity.class).putExtra(LockActivity.PREVIEW, id)));
            tryIt.setContentDescription("Try " + lock[1]);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.topMargin = dp(8);
            words.addView(tryIt, p);
        }
        line.addView(words, Hiby.weighted());
        if (!LockService.OFF.equals(id)) {
            line.addView(new LockView(this, id, null), new LinearLayout.LayoutParams(dp(81), dp(144)));
        }
        line.setContentDescription(lock[1] + (selected ? ", selected" : ""));
        line.setOnClickListener(v -> {
            Sys.set(this, "lock", id);
            show();
        });
        return line;
    }

    private void wallpapers() {
        header("Wallpapers");
        LinearLayout line = null;
        int n = 0;
        for (String id : Themes.ids(this)) {
            if (!Themes.hasWallpaper(this, id)) continue;
            if (n++ % 3 == 0) {
                line = Hiby.row(this);
                line.setPadding(dp(16), dp(6), dp(16), dp(6));
                screen.addView(line);
            }
            ImageView image = new ImageView(this);
            thumbnail(id, image::setImageBitmap);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setPadding(dp(4), 0, dp(4), 0);
            image.setContentDescription(Themes.name(this, id) + " wallpaper");
            image.setOnClickListener(v -> pickWallpaper(id));
            line.addView(image, new LinearLayout.LayoutParams(0, dp(190), 1));
        }
        // keep the last row's pictures the same width as the others
        for (; line != null && n % 3 != 0; n++) line.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
    }

    /** Hands over the theme's small wallpaper, decoding it off the main thread the first time. */
    private void thumbnail(String id, java.util.function.Consumer<Bitmap> then) {
        Bitmap known = thumbnails.get(id);
        if (known != null) {
            then.accept(known);
            return;
        }
        Context app = getApplicationContext();
        decoder.execute(() -> {
            try (InputStream in = Themes.wallpaper(app, id)) {
                if (in == null) return;
                BitmapFactory.Options small = new BitmapFactory.Options();
                small.inSampleSize = 2;
                Bitmap b = BitmapFactory.decodeStream(in, null, small);
                main.post(() -> {
                    thumbnails.put(id, b);
                    then.accept(b);
                });
            } catch (IOException e) {
                Log.w("Magir4Audio", "Unreadable wallpaper " + id, e);
            }
        });
    }

    private TextView note(String s) {
        TextView t = Hiby.text(this, s, 14, Hiby.LABEL);
        t.setPadding(dp(24), 0, dp(24), dp(4));
        screen.addView(t);
        return t;
    }

    private void header(String label) {
        TextView h = Hiby.text(this, label, 14, Hiby.SECTION);
        h.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        h.setPadding(dp(24), dp(24), dp(24), dp(4));
        screen.addView(h);
    }

    private void section(String label, List<String> ids, String current) {
        header(label);
        for (String id : ids) {
            if (!Themes.ANDROID.equals(id) && Themes.all(this).optJSONObject(id) == null) continue;
            View card = card(id, id.equals(current));
            screen.addView(card);
        }
    }

    private View card(String id, boolean selected) {
        LinearLayout line = Hiby.row(this);
        line.setPadding(dp(16), dp(8), dp(16), dp(8));
        line.addView(new Hiby.Radio(this, selected), new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView name = Hiby.text(this, Themes.name(this, id), 18, Hiby.TITLE);
        name.setPadding(dp(12), 0, dp(8), 0);
        line.addView(name, Hiby.weighted());
        line.addView(new Preview(this, Themes.all(this).optJSONObject(id)), new LinearLayout.LayoutParams(dp(128), dp(72)));
        line.setContentDescription(Themes.name(this, id) + (selected ? ", selected" : ""));
        line.setOnClickListener(v -> apply(id));   // tapping the theme that is on puts its wallpaper back
        return line;
    }

    private int dp(float v) {
        return Hiby.dp(this, v);
    }

    /** A miniature of the quick-settings panel in a theme's colours; plain Android when {@code theme} is null. */
    private static final class Preview extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int background, surface, accent, foreground;
        private final boolean android;

        Preview(Context c, JSONObject theme) {
            super(c);
            android = theme == null;
            JSONObject colors = android ? null : theme.optJSONObject("colors");
            background = android ? 0xFF121318 : Color.parse(colors.optString("background", "#000000"));
            surface = android ? 0xFF2F3036 : Color.parse(colors.optString("surface", "#202020"));
            accent = android ? 0xFFDAE2FF : Color.parse(colors.optString("primary", "#ff7300"));
            foreground = android ? 0xFFE3E2E9 : Color.parse(colors.optString("foreground", "#ffffff"));
        }

        @Override protected void onDraw(Canvas canvas) {
            float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight();
            paint.setColor(background);
            canvas.drawRect(0, 0, w, h, paint);
            float gap = 5 * d, bar = 12 * d, tileW = (w - 3 * gap) / 2, tileH = (h - bar - 4 * gap) / 2;
            paint.setColor(surface);
            chamfer(canvas, gap, gap, w - gap, gap + bar, 5 * d);
            paint.setColor(accent);
            chamfer(canvas, gap, gap, w * 0.62f, gap + bar, 5 * d);
            for (int i = 0; i < 4; i++) {
                float x = gap + (i % 2) * (tileW + gap), y = bar + 2 * gap + (i / 2) * (tileH + gap);
                paint.setColor(i == 0 || i == 3 ? accent : surface);
                chamfer(canvas, x, y, x + tileW, y + tileH, 7 * d);
                paint.setColor(i == 0 || i == 3 ? background : foreground);
                canvas.drawRect(x + 10 * d, y + tileH / 2 - d, x + tileW * 0.7f, y + tileH / 2 + d, paint);
            }
        }

        private void chamfer(Canvas canvas, float l, float t, float r, float b, float cut) {
            Path p = new Path();
            if (android) {
                p.addRoundRect(l, t, r, b, cut, cut, Path.Direction.CW);
            } else {
                p.moveTo(l + cut, t);
                p.lineTo(r - cut, t);
                p.lineTo(r, t + cut);
                p.lineTo(r, b - cut);
                p.lineTo(r - cut, b);
                p.lineTo(l + cut, b);
                p.lineTo(l, b - cut);
                p.lineTo(l, t + cut);
                p.close();
            }
            canvas.drawPath(p, paint);
        }
    }
}
