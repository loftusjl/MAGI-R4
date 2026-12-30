package org.magir4.audio;

import android.app.WallpaperManager;
import android.content.Context;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The theme catalogue (assets/themes.json, in M4RT33's shape, under the ids SystemUI knows), which theme is on
 * ({@code android} means plain Android) and each theme's wallpaper.
 */
final class Themes {
    static final String ANDROID = "android";

    private Themes() {
    }

    static String current() {
        return Device.get("theme", ANDROID);
    }

    /** Whether picking a theme also sets its wallpaper, and the other way round (on by default). */
    static boolean matchWallpaper() {
        return !"0".equals(Device.get("match_wallpaper", "1"));
    }

    private static JSONObject all;

    static synchronized JSONObject all(Context c) {
        if (all != null) return all;   // asked for many times per screen
        try (InputStream in = c.getAssets().open("themes.json")) {
            return all = new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            throw new IllegalStateException("themes.json missing from the APK", e);
        }
    }

    static List<String> ids(Context c) {
        List<String> out = new ArrayList<>();
        for (Iterator<String> i = all(c).keys(); i.hasNext(); ) out.add(i.next());
        return out;
    }

    static String name(Context c, String id) {
        if (ANDROID.equals(id)) return "Android default";
        JSONObject t = all(c).optJSONObject(id);
        return t == null ? id : t.optString("name", id);
    }

    /** A theme's colour by its themes.json name, or {@code otherwise} for Android or a theme without it. */
    static int colour(Context c, String id, String name, int otherwise) {
        JSONObject t = all(c).optJSONObject(id);
        JSONObject colors = t == null ? null : t.optJSONObject("colors");
        String hex = colors == null ? "" : colors.optString(name, "");
        return hex.isEmpty() ? otherwise : Color.parse(hex);
    }

    private static int picture(Context c, String id) {
        return c.getResources().getIdentifier("wp_" + id.replace('-', '_'), "drawable", c.getPackageName());
    }

    static boolean hasWallpaper(Context c, String id) {
        return picture(c, id) != 0;
    }

    /** The theme's picture (res/drawable-nodpi/wp_*), or null when it has none. */
    static InputStream wallpaper(Context c, String id) {
        int res = picture(c, id);
        return res == 0 ? null : c.getResources().openRawResource(res);
    }

    /** Puts the theme's picture on the home and lock screens. Slow: call off the main thread. */
    static void setWallpaper(Context c, String id) throws IOException {
        try (InputStream in = wallpaper(c, id)) {
            if (in == null) return;
            WallpaperManager.getInstance(c).setStream(in, null, true,
                    WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
        }
    }
}
