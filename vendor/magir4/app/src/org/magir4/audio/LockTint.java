package org.magir4.audio;

import android.content.Context;
import android.graphics.Bitmap;

/**
 * The lock screens in the theme's colours. Their orange, amber and yellow move to the theme's accent, and their
 * grey page, panels and text take the theme's. Greens, reds and purple keep their meaning.
 */
final class LockTint {
    private static final float AMBER_HUE = 39, AMBER_SATURATION = 0.87f;
    private static int accent;   // 0: no theme, everything as drawn
    private static final float[] to = new float[3];
    private static int page, text, muted;

    private LockTint() {
    }

    /** Reads the theme on now. @return whether it differs from the last one read */
    static boolean load(Context c) {
        int now = Themes.colour(c, Themes.current(), "primary", 0);
        if (now == accent) return false;
        accent = now;
        if (now != 0) {
            android.graphics.Color.colorToHSV(now, to);
            page = Themes.colour(c, Themes.current(), "background", 0xFF141417);
            text = Themes.colour(c, Themes.current(), "foreground", 0xFFF4F4F6);
            muted = Themes.colour(c, Themes.current(), "foreground-muted", 0xFF8A8A90);
        }
        return true;
    }

    /** The clamps' light: the theme's hue at full strength, amber without a theme. */
    static int glow() {
        return accent == 0 ? 0xFFFF9D00 : android.graphics.Color.HSVToColor(new float[] {to[0], 1, 1});
    }

    static boolean themed() {
        return accent != 0;
    }

    /** A colour of the painted lock screens. */
    static int of(int colour) {
        if (accent == 0) return colour;
        switch (colour) {   // LockView's greys
            case 0xFF141417: case 0xFF0F1013: return page;
            case 0xFF232327: return Color.blend(page, accent, 0.08f);
            case 0xFF26262B: return Color.blend(page, accent, 0.12f);
            case 0xFF3A3A3C: return Color.blend(page, accent, 0.26f);
            case 0xFFF4F4F6: return text;
            case 0xFF8A8A90: return muted;
            default: return hue(colour);
        }
    }

    private static int hue(int colour) {
        int r = colour >> 16 & 255, g = colour >> 8 & 255, b = colour & 255;
        int delta = r - Math.min(g, b);
        // red is the strongest and green beats blue: hues 0 to 60 degrees
        if (r < g || g < b || delta * 100 < r * 15) return colour;
        float hue = 60f * (g - b) / delta;
        if (hue < 10) return colour;   // the reds stay
        float h = (to[0] + (hue - AMBER_HUE) / 2 + 360) % 360;
        float s = (float) delta / r * Math.min(1, to[1] / AMBER_SATURATION);
        float v = r / 255f * (0.5f + to[2] / 2);
        return colour & 0xFF000000 | rgb(h / 60, s, v);
    }

    /** A copy of the art in the theme's colours. */
    static Bitmap of(Bitmap art) {
        if (accent == 0) return art;
        int w = art.getWidth(), h = art.getHeight();
        int[] px = new int[w * h];
        art.getPixels(px, 0, w, 0, 0, w, h);
        int was = 0, is = hue(0);   // art has long runs of one colour
        for (int i = 0; i < px.length; i++) {
            if (px[i] != was) {
                was = px[i];
                is = hue(was);
            }
            px[i] = is;
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }

    private static int rgb(float sector, float s, float v) {
        int i = (int) sector;
        float f = sector - i;
        int top = Math.round(v * 255), low = Math.round(v * (1 - s) * 255),
                down = Math.round(v * (1 - s * f) * 255), up = Math.round(v * (1 - s * (1 - f)) * 255);
        switch (i) {
            case 0: return top << 16 | up << 8 | low;
            case 1: return down << 16 | top << 8 | low;
            case 2: return low << 16 | top << 8 | up;
            case 3: return low << 16 | down << 8 | top;
            case 4: return up << 16 | low << 8 | top;
            default: return top << 16 | low << 8 | down;
        }
    }
}
