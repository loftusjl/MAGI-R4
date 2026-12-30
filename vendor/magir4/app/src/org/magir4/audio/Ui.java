package org.magir4.audio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;

/**
 * The pieces of pen board 17: chamfered plates, page titles, the preset card, choice buttons and section rows.
 */
final class Ui {
    private Ui() {
    }

    /** A plate with its top-left and bottom-right corners cut. */
    static Drawable plate(Context c, int face, int edge) {
        float cut = Hiby.dp(c, 9), line = Hiby.dp(c, 1);
        return new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path path = new Path();

            @Override public void draw(Canvas canvas) {
                float w = getBounds().width(), h = getBounds().height(), in = line / 2;
                path.rewind();
                path.moveTo(cut, in);
                path.lineTo(w - in, in);
                path.lineTo(w - in, h - cut);
                path.lineTo(w - cut, h - in);
                path.lineTo(in, h - in);
                path.lineTo(in, cut);
                path.close();
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(face);
                canvas.drawPath(path, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(line);
                paint.setColor(edge);
                canvas.drawPath(path, paint);
            }

            @Override public void setAlpha(int alpha) {
                paint.setAlpha(alpha);
            }

            @Override public void setColorFilter(ColorFilter filter) {
                paint.setColorFilter(filter);
            }

            @Override public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    static int face() {
        return Color.blend(Hiby.LIST_BG, Hiby.TITLE, 0.06f);
    }

    static int edge() {
        return Color.blend(Hiby.LIST_BG, Hiby.TITLE, 0.14f);
    }

    /** The accent washed into the background, for the selected or current thing. */
    static int tint() {
        return Color.blend(Hiby.LIST_BG, Hiby.ACCENT, 0.13f);
    }

    static TextView small(Context c, String s, int colour) {
        TextView t = Hiby.text(c, s, 11, colour);
        t.setTypeface(Typeface.MONOSPACE);
        return t;
    }

    static TextView bold(Context c, String s, float sp, int colour) {
        TextView t = Hiby.text(c, s, sp, colour);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    /** A page's title over its accent rule. */
    static void title(LinearLayout screen, String title) {
        Context c = screen.getContext();
        TextView t = bold(c, title, 28, Hiby.TITLE);
        t.setPadding(0, Hiby.dp(c, 20), 0, Hiby.dp(c, 8));
        screen.addView(t);
        View rule = new View(c);
        rule.setBackgroundColor(Color.blend(Hiby.LIST_BG, Hiby.ACCENT, 0.5f));
        screen.addView(rule, new LinearLayout.LayoutParams(-1, Hiby.dp(c, 1)));
    }

    /** Adds {@code view} with a gap above it. */
    static void add(LinearLayout screen, View view, int gapDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Hiby.dp(screen.getContext(), gapDp);
        screen.addView(view, p);
    }

    private static LinearLayout plateRow(Context c, int face, int edge) {
        LinearLayout line = Hiby.row(c);
        line.setBackground(plate(c, face, edge));
        line.setPadding(Hiby.dp(c, 14), Hiby.dp(c, 10), Hiby.dp(c, 14), Hiby.dp(c, 10));
        line.setMinimumHeight(Hiby.dp(c, 56));
        return line;
    }

    /** "PRESET / name / kind / Change >", as on the home and sound tuning pages. */
    static View presetCard(Context c, String name, String kind, View.OnClickListener open) {
        LinearLayout line = plateRow(c, tint(), Hiby.ACCENT);
        LinearLayout words = Hiby.column(c);
        words.addView(small(c, "PRESET", Hiby.ACCENT));
        words.addView(bold(c, name, 17, Hiby.TITLE));
        line.addView(words, Hiby.weighted());
        TextView k = small(c, kind, Hiby.LABEL);
        k.setPadding(0, 0, Hiby.dp(c, 14), 0);
        line.addView(k);
        line.addView(Hiby.text(c, "Change  >", 14, Hiby.ACCENT));
        line.setContentDescription("Preset " + name + ", change");
        line.setOnClickListener(open);
        return line;
    }

    /** A row that opens something: title, what is in it, and an arrow. */
    static View link(Context c, String title, String summary, boolean current, View.OnClickListener open) {
        LinearLayout line = plateRow(c, current ? tint() : face(), current ? Hiby.ACCENT : edge());
        LinearLayout words = Hiby.column(c);
        words.addView(bold(c, title, 17, Hiby.TITLE));
        words.addView(Hiby.text(c, summary, 13, Hiby.LABEL));
        line.addView(words, Hiby.weighted());
        line.addView(Hiby.text(c, ">", 18, Hiby.ACCENT));
        line.setOnClickListener(open);
        return line;
    }

    /** One of the small read-outs under the preset on the home page. */
    static View readout(Context c, String label, String value) {
        LinearLayout box = Hiby.column(c);
        box.setBackground(plate(c, face(), edge()));
        box.setPadding(Hiby.dp(c, 10), Hiby.dp(c, 8), Hiby.dp(c, 8), Hiby.dp(c, 8));
        box.addView(small(c, label, Hiby.LABEL));
        TextView v = bold(c, value, 15, Hiby.TITLE);
        v.setSingleLine();
        box.addView(v);
        return box;
    }

    /** A button plate; filled with the accent when {@code on}. */
    static TextView button(Context c, String label, boolean on, View.OnClickListener click) {
        TextView t = bold(c, label, 14, on ? Hiby.LIST_BG : Hiby.TITLE);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Hiby.dp(c, 44));
        t.setPadding(Hiby.dp(c, 4), Hiby.dp(c, 6), Hiby.dp(c, 4), Hiby.dp(c, 6));
        t.setBackground(plate(c, on ? Hiby.ACCENT : face(), on ? Hiby.ACCENT : edge()));
        t.setOnClickListener(click);
        return t;
    }

    /** Buttons side by side, one of them lit. */
    static LinearLayout choice(Context c, String[] labels, int selected, IntConsumer pick) {
        LinearLayout line = Hiby.row(c);
        for (int i = 0; i < labels.length; i++) {
            int n = i;
            TextView b = button(c, labels[i], i == selected, v -> pick.accept(n));
            b.setContentDescription(labels[i] + (i == selected ? ", selected" : ""));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) p.setMarginStart(Hiby.dp(c, 6));
            line.addView(b, p);
        }
        return line;
    }
}
