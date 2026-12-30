package org.magir4.audio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;

import java.util.Arrays;

/**
 * The base ROM's 10-band equaliser (once Settings &gt; HiBy audio &gt; Equalizer): its stored form and its graph.
 *
 * @remarks Kept by the base ROM service as 14 integers: on, automatic preamp, preamp (dB, 0 or less), preset and the
 * ten band gains. The service applies a change at once.
 */
final class GraphicEq {
    static final int ON = 0, AUTO = 1, PRE = 2, PRESET = 3, BAND = 4, LENGTH = 14, BANDS = 10, MAX_DB = 12;
    static final String[] PRESET_NAMES = {"Flat", "Bass", "Treble", "Vocal", "Rock", "Pop", "Jazz", "Classical",
        "Custom"};
    static final int CUSTOM = 8;
    private static final int[][] PRESETS = {
        {0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, {6, 5, 4, 2, 0, 0, 0, 0, 0, 0}, {0, 0, 0, 0, 0, 1, 2, 4, 5, 6},
        {-2, -2, -1, 1, 3, 4, 3, 1, 0, -1}, {4, 3, 2, 0, -1, -1, 1, 2, 3, 4}, {-1, 0, 2, 3, 4, 3, 1, 0, -1, -1},
        {3, 2, 1, 2, -1, -1, 0, 1, 2, 3}, {4, 3, 2, 1, -1, -1, 0, 2, 3, 4},
    };
    private static final Uri PROVIDER = Uri.parse("content://com.andre.hibyr4.settings");

    private GraphicEq() {
    }

    /** @returns the stored settings, or null when the base ROM service is not there. */
    static int[] load(Context c) {
        try {
            Bundle r = c.getContentResolver().call(PROVIDER, "eq_get", null, null);
            if (r == null) return null;
            int[] a = new int[LENGTH];
            a[AUTO] = 1;
            String[] p = r.getString("eq", "").split(",");
            for (int i = 0; i < LENGTH && i < p.length; i++) {
                if (!p[i].trim().isEmpty()) a[i] = Integer.parseInt(p[i].trim());
            }
            return a;
        } catch (RuntimeException e) {
            Log.w("Magir4Audio", "Graphic equaliser unavailable", e);
            return null;
        }
    }

    static boolean save(Context c, int[] a) {
        String all = Arrays.toString(a).replaceAll("[\\[\\] ]", "");
        try {
            Bundle extras = new Bundle();
            extras.putString("eq", all);
            Bundle r = c.getContentResolver().call(PROVIDER, "eq_set", null, extras);
            return r != null && r.getBoolean("ok");
        } catch (RuntimeException e) {
            Log.w("Magir4Audio", "Could not save the graphic equaliser", e);
            return false;
        }
    }

    static void usePreset(int[] a, int preset) {
        a[PRESET] = preset;
        if (preset < PRESETS.length) System.arraycopy(PRESETS[preset], 0, a, BAND, BANDS);
    }

    /** The preamp in force: the stored one, or minus the largest boost when automatic. */
    static int preamp(int[] a) {
        if (a[AUTO] == 0) return Math.max(-MAX_DB, Math.min(0, a[PRE]));
        int max = 0;
        for (int i = 0; i < BANDS; i++) max = Math.max(max, a[BAND + i]);
        return -max;
    }

    /** Ten faders; {@code changed} runs after each step a finger makes. */
    static final class Graph extends View {
        private static final String[] LABELS = {"31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"};
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] a;
        private final Runnable changed;
        private int band = -1;

        Graph(Context c, int[] settings, Runnable changed) {
            super(c);
            a = settings;
            this.changed = changed;
            setMinimumHeight(Hiby.dp(c, 220));
            setContentDescription("Ten band equaliser");
        }

        private float zero() {
            return (getHeight() - Hiby.dp(getContext(), 18)) / 2f;
        }

        private float perDb() {
            return (zero() - Hiby.dp(getContext(), 10)) / MAX_DB;
        }

        @Override protected void onDraw(Canvas canvas) {
            float d = getResources().getDisplayMetrics().density, column = getWidth() / (float) BANDS;
            paint.setColor(Hiby.OFF_LINE);
            canvas.drawRect(0, zero(), getWidth(), zero() + d, paint);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(10 * d);
            for (int i = 0; i < BANDS; i++) {
                float x = column * (i + 0.5f), y = zero() - a[BAND + i] * perDb();
                paint.setColor(Hiby.OFF_LINE);
                canvas.drawRect(x - 1.5f * d, zero() - MAX_DB * perDb(), x + 1.5f * d, zero() + MAX_DB * perDb(), paint);
                paint.setColor(a[ON] != 0 ? Hiby.ACCENT : Hiby.OFF_KNOB);
                canvas.drawRect(x - 1.5f * d, Math.min(y, zero()), x + 1.5f * d, Math.max(y, zero()), paint);
                canvas.drawRect(x - 11 * d, y - 7 * d, x + 11 * d, y + 7 * d, paint);
                paint.setColor(Hiby.LABEL);
                canvas.drawText(LABELS[i], x, getHeight() - 4 * d, paint);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!isEnabled()) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                band = Math.max(0, Math.min(BANDS - 1, (int) (e.getX() * BANDS / getWidth())));
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            int db = Math.max(-MAX_DB, Math.min(MAX_DB, Math.round((zero() - e.getY()) / perDb())));
            if (band >= 0 && e.getActionMasked() != MotionEvent.ACTION_CANCEL && db != a[BAND + band]) {
                a[BAND + band] = db;
                a[PRESET] = CUSTOM;
                invalidate();
                changed.run();
            }
            return true;
        }
    }
}
