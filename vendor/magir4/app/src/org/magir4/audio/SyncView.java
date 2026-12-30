package org.magir4.audio;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * The sync notifier: a card over the screen with two waves closing in while a change is applied. It takes every touch
 * until the change is in, so a second one can't be started on top of it.
 */
final class SyncView extends View {
    /** Where the sync has got to. Kept by the screen, so it carries on if the screen is rebuilt. */
    static final class State {
        private float ratio, held;
        private boolean done, failed;

        void finish(boolean ok) {
            done = ok;
            failed = !ok;
        }
    }

    private static final int PURPLE = 0xFF8B5CF6, ORANGE = 0xFFFF7300, YELLOW = 0xFFFFD21F;
    private static final int GREEN = 0xFF1AC951, RED = 0xFFE8112D;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final State state;
    private final Runnable closed;
    private float phase;
    private long last;

    SyncView(Context c, State state, Runnable closed) {
        super(c);
        this.state = state;
        this.closed = closed;
        setClickable(true);
        setContentDescription("Applying changes");
    }

    @Override protected void onDraw(Canvas canvas) {
        if (state == null) return;
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 16 : Math.min(48, now - last);
        last = now;
        // creeps towards the answer, runs home once it is in
        if (!state.failed) {
            state.ratio = state.done ? Math.min(1, state.ratio + dt / 900)
                    : state.ratio + (0.9f - state.ratio) * dt / 3000;
        }
        if (state.failed || state.ratio >= 1) state.held += dt;
        if (state.held >= 1000) {
            post(closed);
            return;
        }
        if (ValueAnimator.areAnimatorsEnabled()) phase += dt * 0.005f;

        canvas.drawColor(0xCC000000);
        float s = getWidth() / 375f;
        canvas.scale(s, s);
        canvas.translate(0, getHeight() / s / 2 - 90);
        boolean synced = !state.failed && state.ratio >= 1;
        int colour = state.failed ? RED : synced ? GREEN : colour(state.ratio);
        fill(canvas, 20, 0, 355, 180, Color.blend(Hiby.SCREEN_BG, Hiby.ACCENT, 0.45f));
        fill(canvas, 21, 1, 354, 179, Color.blend(Hiby.SCREEN_BG, Hiby.BAR, 0.3f));
        text(canvas, "APPLYING CHANGES", 34, 24, 12, Hiby.ACCENT);
        if (synced) {
            wave(canvas, 0, Color.blend(Hiby.SCREEN_BG, GREEN, 0.35f), 16);
            wave(canvas, 0, GREEN, 5.5f);
        } else {
            wave(canvas, state.failed ? 2.6f : (1 - state.ratio) * 2.6f, PURPLE, 3.5f);
            wave(canvas, 0, colour, 3.5f);
        }
        String number = state.failed ? "--" : (synced ? 100 : Math.round(9 + 88 * state.ratio)) + "%";
        text(canvas, number, 34, 162, 21, colour);
        text(canvas, state.failed ? "SYNC FAILED" : synced ? "SYNCHRONIZED" : "SYNC RATIO", 100, 161, 11, colour);
        postInvalidateOnAnimation();
    }

    private void fill(Canvas canvas, float l, float t, float r, float b, int colour) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        path.rewind();
        path.moveTo(l + 12, t);
        path.lineTo(r, t);
        path.lineTo(r, b - 12);
        path.lineTo(r - 12, b);
        path.lineTo(l, b);
        path.lineTo(l, t + 12);
        path.close();
        canvas.drawPath(path, paint);
    }

    private void text(Canvas canvas, String value, float x, float y, float size, int colour) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(size);
        paint.setColor(colour);
        canvas.drawText(value, x, y, paint);
    }

    private void wave(Canvas canvas, float offset, int colour, float width) {
        path.rewind();
        for (int x = 32; x <= 344; x += 4) {
            double edge = Math.sin(Math.PI * (x - 32) / 312);
            float y = 88 + (float) (42 * edge * Math.sin(x / 27.0 + offset - phase));
            if (x == 32) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(colour);
        canvas.drawPath(path, paint);
    }

    /** Red, orange, yellow, green as the two waves close in. */
    private static int colour(float ratio) {
        if (ratio < 0.4f) return Color.blend(RED, ORANGE, ratio / 0.4f);
        if (ratio < 0.7f) return Color.blend(ORANGE, YELLOW, (ratio - 0.4f) / 0.3f);
        return Color.blend(YELLOW, GREEN, (ratio - 0.7f) / 0.3f);
    }
}
