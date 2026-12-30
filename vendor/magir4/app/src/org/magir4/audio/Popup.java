package org.magir4.audio;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.IntConsumer;

/**
 * The app's popup (pen board 25): an accent-edged plate in the theme's colours with an X at the top right. The X, a tap
 * outside and Back all close it without changing anything.
 */
final class Popup {
    private Popup() {
    }

    /**
     * @param body   what goes under the title
     * @param action the lit button's label, or null for none
     * @param link   a row to the full page ("All output settings"), or null
     */
    static Dialog show(Activity a, String title, View body, String action, Runnable onAction, String link,
            Runnable onLink) {
        return show(a, title, body, action, onAction, link, "Open the full page", onLink);
    }

    static Dialog show(Activity a, String title, View body, String action, Runnable onAction, String link,
            String linkNote, Runnable onLink) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Hiby.column(a);
        box.setBackground(Ui.plate(a, Ui.face(), Hiby.ACCENT));
        int pad = Hiby.dp(a, 18);
        box.setPadding(pad, pad - Hiby.dp(a, 6), pad, pad);
        LinearLayout head = Hiby.row(a);
        head.addView(Ui.bold(a, title, 19, Hiby.TITLE), Hiby.weighted());
        head.addView(close(a, d), new LinearLayout.LayoutParams(Hiby.dp(a, 40), Hiby.dp(a, 40)));
        box.addView(head);
        Ui.add(box, body, 10);
        if (link != null) {
            Ui.add(box, Ui.link(a, link, linkNote, false, v -> {
                d.dismiss();
                onLink.run();
            }), 14);
        }
        if (action != null) {
            Ui.add(box, Ui.button(a, action, true, v -> {
                d.dismiss();
                onAction.run();
            }), 16);
        }
        ScrollView scroll = new ScrollView(a);
        scroll.addView(box);
        d.setContentView(scroll);
        d.setCanceledOnTouchOutside(true);
        d.show();
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(Math.round(a.getResources().getDisplayMetrics().widthPixels * 0.92f), -2);
        return d;
    }

    /** One choice out of a list: a plate button each, the current one lit. */
    static Dialog list(Activity a, String title, CharSequence[] labels, int checked, IntConsumer pick) {
        LinearLayout body = Hiby.column(a);
        Dialog[] popup = new Dialog[1];
        for (int i = 0; i < labels.length; i++) {
            int n = i;
            TextView button = Ui.button(a, "", i == checked, v -> {
                popup[0].dismiss();
                pick.accept(n);
            });
            button.setText(labels[i]);
            Ui.add(body, button, i == 0 ? 0 : 8);
        }
        popup[0] = show(a, title, body, null, null, null, null);
        return popup[0];
    }

    /** A text field in the theme's colours, for the popups that ask for text. */
    static EditText field(Activity a, int inputType) {
        EditText in = new EditText(a);
        in.setInputType(InputType.TYPE_CLASS_TEXT | inputType);
        in.setTextColor(Hiby.TITLE);
        in.setHintTextColor(Hiby.LABEL);
        in.setTextSize(15);
        return in;
    }

    private static View close(Activity a, Dialog d) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStrokeWidth(Hiby.dp(a, 2));
        p.setColor(Hiby.ACCENT);
        View x = new View(a) {
            @Override protected void onDraw(Canvas c) {
                float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Hiby.dp(a, 6);
                c.drawLine(cx - r, cy - r, cx + r, cy + r, p);
                c.drawLine(cx + r, cy - r, cx - r, cy + r, p);
            }
        };
        x.setBackground(Ui.plate(a, Ui.face(), Hiby.ACCENT));
        x.setContentDescription("Close");
        x.setOnClickListener(v -> d.dismiss());
        return x;
    }
}
