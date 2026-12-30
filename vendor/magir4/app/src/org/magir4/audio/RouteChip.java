package org.magir4.audio;

import android.content.Context;
import android.content.Intent;
import android.media.AudioDeviceCallback;
import android.view.Gravity;
import android.widget.TextView;

/** "DAC+PWR → 3.5 mm ›" at the top of a screen: where the sound goes, and the way to Work mode. */
final class RouteChip extends TextView {
    private AudioDeviceCallback watch;
    private final Runnable look = this::look;

    RouteChip(Context c) {
        super(c);
        setTextSize(11);
        setTextColor(Hiby.TITLE);
        setTypeface(android.graphics.Typeface.MONOSPACE);
        setGravity(Gravity.CENTER);
        setMinHeight(Hiby.dp(c, 36));
        setPadding(Hiby.dp(c, 10), 0, Hiby.dp(c, 10), 0);
        setBackground(Ui.plate(c, Ui.tint(), Hiby.ACCENT));
        setOnClickListener(v -> c.startActivity(new Intent(c, WorkModeActivity.class)));
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        watch = Route.watch(getContext());
        look();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(look);
        Route.unwatch(getContext(), watch);
        super.onDetachedFromWindow();
    }

    /** The mode and output can change from the tiles, a cable or another screen. */
    private void look() {
        String now = Route.summary(Bridge.state(getContext())) + "  ›";
        if (!now.contentEquals(getText())) {
            setText(now);
            setContentDescription("Sound path " + now + " open Work mode");
        }
        postDelayed(look, 1000);
    }
}
