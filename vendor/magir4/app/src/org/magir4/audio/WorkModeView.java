package org.magir4.audio;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;

import java.util.function.IntConsumer;

/**
 * The Working mode diagram: a scope showing the signal, the chain it runs through, and the four modes on a rail. A
 * switch fills the rail from the R4 to the new mode as the bridge confirms each step, and drains it in red if that
 * fails. The traces move while audio is playing. While a change is applied the scope shows two waves out of phase that
 * slide into step (pen board 26), like the Sync ratio lock screen.
 *
 * @remarks Drawn in a 375 x 506 design space scaled to the view's width. It only animates while something is moving;
 * otherwise it looks for playback and charging changes twice a second. With Android's animations off it jumps.
 */
final class WorkModeView extends FrameLayout {
    private static final float W = 375, H = 602, CHAIN_Y = 252, TURN_Y = 392, ROW_Y = 426, ROW_STEP = 50;
    private static final float PLAYS_ON_Y = 294;   // "Plays on" sits in the chain, under the output
    private static final String[] NAMES = {"ANDROID", "DAC + POWER", "DAC, NO POWER", "BT RECEIVER"};
    private static final String[] SOURCE = {"MUSIC ON THE R4", "USB  -  COMPUTER OR PHONE",
        "USB  -  COMPUTER OR PHONE", "BLUETOOTH  -  PHONE"};
    private static final int CHARGE = 0xFF1AC951, FAIL = 0xFFE8112D;
    private static final float FILL_PER_MS = 1f / 900;
    private static final float SYNC_MS = 900, SYNCED_HOLD_MS = 1000, FAILED_HOLD_MS = 1400;
    private static final float APART = 2.6f;   // how far out of phase the two waves start, in radians
    private static final int SYNC_PURPLE = 0xFF8B5CF6, SYNC_ORANGE = 0xFFFF7300, SYNC_YELLOW = 0xFFFFD21F;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), part = new Path();
    private final Path[] bus = new Path[4];
    private final PathMeasure measure = new PathMeasure();
    private final View[] hits = new View[4];
    private final Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final AudioManager audio;
    private final BatteryManager battery;
    private final Runnable look = this::look;

    private int current, target = -1;
    private float fill, goal, phase, swell;
    private boolean failed, up = true, playing, charging;
    private boolean syncing, syncFailed;
    private float ratio, ratioGoal, held;
    private View playsOn;
    private long last;

    WorkModeView(Context c, IntConsumer onPick) {
        super(c);
        audio = c.getSystemService(AudioManager.class);
        battery = c.getSystemService(BatteryManager.class);
        setWillNotDraw(false);
        for (int i = 0; i < 4; i++) {
            int n = i;
            Path p = new Path();
            p.moveTo(188, CHAIN_Y + 15);
            p.lineTo(188, TURN_Y);
            p.lineTo(36, TURN_Y);
            p.lineTo(36, row(i));
            p.lineTo(64, row(i));
            bus[i] = p;
            View hit = new View(c);
            hit.setOnClickListener(v -> onPick.accept(n));
            hits[i] = hit;
            addView(hit);
        }
    }

    private static float row(int i) {
        return ROW_Y + i * ROW_STEP;
    }

    /** The output buttons, drawn over the rail between the chain and the modes. */
    void setPlaysOn(View view) {
        if (playsOn != null) removeView(playsOn);
        playsOn = view;
        if (view != null) addView(view);
    }

    /** The mode the R4 is in, and whether the bridge is there to change it. */
    void show(int mode, boolean bridge) {
        current = mode;
        up = bridge;
        target = -1;
        failed = false;
        fill = goal = 0;
        for (int i = 0; i < 4; i++) {
            hits[i].setEnabled(bridge && i != mode);
            hits[i].setContentDescription(NAMES[i] + (i == mode ? ", selected" : ""));
        }
        invalidate();
    }

    /** A change was asked for: split the wave in two until it is confirmed. */
    void sync() {
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        syncing = true;
        syncFailed = false;
        ratio = held = 0;
        ratioGoal = 0.6f;
        invalidate();
    }

    /** The change is in: bring the waves the rest of the way together. */
    void synced() {
        ratioGoal = 1;
        invalidate();
    }

    void syncFailed() {
        if (!syncing) return;
        syncFailed = true;
        held = 0;
        invalidate();
    }

    /** Starts filling the bus to {@code mode}; {@code progress} is the share of the switch already confirmed. */
    void connect(int mode, float progress) {
        if (target != mode || failed) {
            fill = 0;
            sync();
        }
        target = mode;
        failed = false;
        // creep most of the way to the next confirmation, never past it
        goal = Math.min(0.92f, progress + 0.6f);
        ratioGoal = goal;
        for (View hit : hits) hit.setEnabled(false);
        kick();
    }

    /** The switch is confirmed: finish the bar, then light the node. */
    void connected() {
        goal = 1;
        synced();
        kick();
    }

    /** The switch failed: turn the bar red and drain it. */
    void fail() {
        failed = true;
        goal = 0;
        syncFailed();
        for (int i = 0; i < 4; i++) hits[i].setEnabled(up && i != current);
        kick();
    }

    private void kick() {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            fill = goal;
            settle();
        }
        invalidate();
    }

    private void settle() {
        if (target < 0) return;
        if (!failed && goal >= 1 && fill >= 1) show(target, up);
        else if (failed && fill <= 0) show(current, up);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        look();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(look);
        super.onDetachedFromWindow();
    }

    private void look() {
        boolean p = audio.isMusicActive(), c = battery.isCharging();
        if (p != playing || c != charging) {
            playing = p;
            charging = c;
            invalidate();
        }
        postDelayed(look, 500);
    }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        float s = width / W;
        for (int i = 0; i < 4; i++) {
            LayoutParams lp = new LayoutParams(Math.round(343 * s), Math.round(ROW_STEP * s));
            lp.leftMargin = Math.round(12 * s);
            lp.topMargin = Math.round((row(i) - ROW_STEP / 2) * s);
            hits[i].setLayoutParams(lp);
        }
        if (playsOn != null) {
            LayoutParams lp = new LayoutParams(Math.round(335 * s), LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Math.round(20 * s);
            lp.topMargin = Math.round(PLAYS_ON_Y * s);
            playsOn.setLayoutParams(lp);
        }
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.round(H * s), MeasureSpec.EXACTLY));
    }

    @Override protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 16 : Math.min(48, now - last);
        last = now;
        boolean motion = ValueAnimator.areAnimatorsEnabled();
        if (fill != goal) {
            // ease towards a waiting point; run at full speed once the answer is in
            float step = goal >= 1 || failed ? dt * FILL_PER_MS : (goal - fill) * dt / 900;
            fill = goal > fill ? Math.min(goal, fill + step) : Math.max(goal, fill - step);
        }
        if (syncing) advanceSync(dt);
        float wanted = playing || syncing ? 1 : 0.14f;   // idle keeps a quiet ripple on the scope
        swell = motion ? swell + (wanted - swell) * Math.min(1, dt / 220) : wanted;
        if (motion && swell > 0.16f) phase += dt * 0.005f;
        float s = getWidth() / W;
        canvas.save();
        canvas.scale(s, s);
        drawDiagram(canvas);
        canvas.restore();
        settle();
        boolean moving = fill != goal || syncing || motion && (playing || Math.abs(swell - wanted) > 0.005f);
        if (moving) postInvalidateOnAnimation();
        else last = 0;
    }

    /** Never faster than {@link #SYNC_MS} end to end, so a change that is done at once can still be seen. */
    private void advanceSync(float dt) {
        if (syncFailed) {
            held += dt;
            if (held >= FAILED_HOLD_MS) syncing = false;
        } else if (ratio < ratioGoal) {
            float step = ratioGoal >= 1 ? dt / SYNC_MS : (ratioGoal - ratio) * dt / SYNC_MS;
            ratio = Math.min(ratioGoal, ratio + step);
        } else if (ratio >= 1) {
            held += dt;
            if (held >= SYNCED_HOLD_MS) syncing = false;
        }
    }

    /** Red, orange, yellow, green as the two waves close in. */
    private int syncColour() {
        if (syncFailed) return FAIL;
        if (ratio >= 1) return CHARGE;
        if (ratio < 0.4f) return Color.blend(FAIL, SYNC_ORANGE, ratio / 0.4f);
        if (ratio < 0.7f) return Color.blend(SYNC_ORANGE, SYNC_YELLOW, (ratio - 0.4f) / 0.3f);
        return Color.blend(SYNC_YELLOW, CHARGE, (ratio - 0.7f) / 0.3f);
    }

    private void drawDiagram(Canvas canvas) {
        int shown = target >= 0 && !failed ? target : current;
        scope(canvas, shown);
        // the chain: source, R4, output, joined centre to centre
        line(canvas, 188, 202, 188, CHAIN_Y, Hiby.ACCENT, 4);
        line(canvas, 64, CHAIN_Y, 311, CHAIN_Y, Hiby.ACCENT, 4);
        port(canvas, 64, "SOURCE", 64);
        port(canvas, 188, "MAGI-R4", 224);   // clear of the rail below it
        port(canvas, 311, "OUTPUT", 311);
        // power from the source to the R4: green only while the battery really is charging in DAC mode
        if (current == 1 || current == 2) {
            int c = charging ? CHARGE : Hiby.OFF_KNOB;
            line(canvas, 64, CHAIN_Y - 15, 64, 222, c, 3);
            line(canvas, 64, 222, 170, 222, c, 3);
            line(canvas, 170, 222, 180, CHAIN_Y - 13, c, 3);
            text(canvas, charging ? "CHARGING THE R4" : "NOT CHARGING", 74, 216, 10, c, mono);
        }
        text(canvas, "MODE", 196, TURN_Y - 6, 11, Hiby.LABEL, mono);
        // the rail from the R4 to each mode
        for (int i = 0; i < 4; i++) stroke(canvas, bus[i], Hiby.OFF_LINE, 4);
        // while switching, only the new path is lit, so the bar filling it is easy to follow
        if (target < 0 || failed) stroke(canvas, bus[current], Hiby.ACCENT, 5);
        if (target >= 0 && fill > 0) {
            measure.setPath(bus[target], false);
            part.rewind();
            measure.getSegment(0, measure.getLength() * fill, part, true);
            stroke(canvas, part, failed ? FAIL : Hiby.ACCENT, 5);
        }
        for (int i = 0; i < 4; i++) {
            boolean on = i == current && (target < 0 || failed), coming = i == target && !failed;
            float y = row(i), alpha = up ? 1 : 0.4f;
            int edge = on || coming ? Hiby.ACCENT : i == target ? FAIL : Hiby.OFF_LINE;
            int face = on ? Hiby.ACCENT : Color.blend(Hiby.SCREEN_BG, Hiby.TITLE, 0.07f);
            plate(canvas, 64, y - 21, 291, 42, face, Color.blend(Hiby.SCREEN_BG, edge, alpha));
            text(canvas, "0" + (i + 1) + "  " + NAMES[i], 80, y + 5, 13,
                    on ? Hiby.SCREEN_BG : Color.blend(Hiby.SCREEN_BG, Hiby.TITLE, alpha), medium);
            octagon(canvas, 36, y, 7, on || coming && fill >= 1 ? Hiby.ACCENT : Hiby.OFF_KNOB);
        }
    }

    private void scope(Canvas canvas, int shown) {
        plate(canvas, 20, 2, 335, 200, Color.blend(Hiby.SCREEN_BG, Hiby.BAR, 0.3f),
                Color.blend(Hiby.SCREEN_BG, Hiby.ACCENT, 0.45f));
        int grid = Color.blend(Hiby.SCREEN_BG, Hiby.TITLE, 0.09f);
        for (int x = 62; x < 350; x += 42) line(canvas, x, 38, x, 190, grid, 1);
        for (int y = 40; y < 195; y += 36) line(canvas, 32, y, 343, y, grid, 1);
        text(canvas, SOURCE[shown], 34, 24, 12, Hiby.ACCENT, mono);
        if (!syncing) {
            for (int k = -3; k <= 3; k++) {
                wave(canvas, 114 + k * 5, k * 0.22f, k == 0 ? Hiby.ACCENT
                        : Color.blend(Hiby.SCREEN_BG, Hiby.ACCENT, 0.55f - 0.1f * Math.abs(k)), k == 0 ? 3.5f : 1.2f);
            }
            text(canvas, playing ? "LIVE" : "IDLE", 312, 24, 12, playing ? CHARGE : Hiby.LABEL, mono);
            return;
        }
        int colour = syncColour();
        boolean done = !syncFailed && ratio >= 1;
        if (done) {
            wave(canvas, 114, 0, Color.blend(Hiby.SCREEN_BG, CHARGE, 0.35f), 16);
            wave(canvas, 114, 0, CHARGE, 5.5f);
        } else {
            wave(canvas, 114, syncFailed ? APART : (1 - ratio) * APART, SYNC_PURPLE, 3.5f);
            wave(canvas, 114, 0, colour, 3.5f);
        }
        String state = syncFailed ? "FAILED" : done ? "SYNCED" : "SYNCING";
        text(canvas, state, 343 - 7.2f * state.length(), 24, 12, colour, mono);
        String number = syncFailed ? "--" : (done ? 100 : Math.round(9 + 88 * ratio)) + "%";
        if (number.length() == 2 && !syncFailed) number = "0" + number;
        text(canvas, number, 34, 192, 21, colour, medium);
        text(canvas, syncFailed ? "SYNC FAILED" : done ? "SYNCHRONIZED" : "SYNC RATIO", 100, 191, 11, colour, mono);
    }

    private void wave(Canvas canvas, float middle, float offset, int colour, float width) {
        path.rewind();
        for (int x = 32; x <= 344; x += 4) {
            double edge = Math.sin(Math.PI * (x - 32) / 312);
            float y = middle + (float) (50 * swell * edge * Math.sin(x / 27.0 + offset - phase));
            if (x == 32) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        stroke(canvas, path, colour, width);
    }

    private void port(Canvas canvas, float x, String name, float nameX) {
        octagon(canvas, x, CHAIN_Y, 15, Hiby.ACCENT);
        octagon(canvas, x, CHAIN_Y, 12, Hiby.SCREEN_BG);
        octagon(canvas, x, CHAIN_Y, 5, Hiby.ACCENT);
        centred(canvas, name, nameX, CHAIN_Y + 30, 11, Hiby.TITLE, mono);
    }

    private void stroke(Canvas canvas, Path p, int colour, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setStrokeJoin(Paint.Join.MITER);
        paint.setColor(colour);
        canvas.drawPath(p, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void line(Canvas canvas, float x0, float y0, float x1, float y1, int colour, float width) {
        paint.setColor(colour);
        paint.setStrokeWidth(width);
        paint.setStrokeCap(Paint.Cap.SQUARE);
        canvas.drawLine(x0, y0, x1, y1, paint);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }

    private void octagon(Canvas canvas, float x, float y, float r, int colour) {
        float c = r * 0.586f;
        path.rewind();
        path.moveTo(x - r + c, y - r);
        path.lineTo(x + r - c, y - r);
        path.lineTo(x + r, y - r + c);
        path.lineTo(x + r, y + r - c);
        path.lineTo(x + r - c, y + r);
        path.lineTo(x - r + c, y + r);
        path.lineTo(x - r, y + r - c);
        path.lineTo(x - r, y - r + c);
        path.close();
        paint.setColor(colour);
        canvas.drawPath(path, paint);
    }

    private void plate(Canvas canvas, float x, float y, float w, float h, int face, int edge) {
        for (int inset = 0; inset < 2; inset++) {
            float l = x + inset, t = y + inset, r = x + w - inset, b = y + h - inset, c = 10;
            path.rewind();
            path.moveTo(l + c, t);
            path.lineTo(r, t);
            path.lineTo(r, b - c);
            path.lineTo(r - c, b);
            path.lineTo(l, b);
            path.lineTo(l, t + c);
            path.close();
            paint.setColor(inset == 0 ? edge : face);
            canvas.drawPath(path, paint);
        }
    }

    private void text(Canvas canvas, String s, float x, float y, float size, int colour, Typeface face) {
        paint.setTypeface(face);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(colour);
        canvas.drawText(s, x, y, paint);
    }

    private void centred(Canvas canvas, String s, float x, float y, float size, int colour, Typeface face) {
        paint.setTypeface(face);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(colour);
        canvas.drawText(s, x, y, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }
}
