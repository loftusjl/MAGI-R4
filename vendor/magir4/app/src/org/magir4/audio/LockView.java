package org.magir4.audio;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.Date;
import java.util.Locale;

/**
 * The MAGI-R4 lock screens (pen page "Lock screen concepts": L1, L2, L4, L5). A drag moves the progress from 0 to 1
 * and the drawing follows it; letting go at the end unlocks, letting go earlier winds it back.
 *
 * @remarks Drawn in a 375 x 667 design space fitted to the view. Without an unlock action it is a still thumbnail.
 */
final class LockView extends View {
    static final String MAGI = "magi", SYNC = "sync", FIELD = "field", CAGE = "cage", DECK = "deck";
    private static final float W = 375, H = 667, UNLOCK = 0.97f, TRACK_Y = 576, PUSH = 170;
    // Fixed colours, not the theme's: red, amber and green say where the unlock stands, whatever theme is on.
    private static final int OR = 0xFFFF7300, YE = 0xFFFFD21A;
    private static final int BG = 0xFF141417, SF = 0xFF232327, LN = 0xFF3A3A3C, RD = 0xFFE8112D, RDD = 0xFF4A0A14,
            GR = 0xFF1AC951, GRD = 0xFF0B3A1C, PU = 0xFF8A5CFF, TX = 0xFFF4F4F6, MU = 0xFF8A8A90;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final String style;
    private final Runnable onUnlock;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            invalidate();   // the clock and battery
            postDelayed(this, 1000);
        }
    };

    private final Deck deck;
    private float p, open, phase, downX, downY, eject;
    private boolean dragging;
    private final Runnable again = this::invalidate;
    private boolean onReel;   // the finger is on one of the tape deck's reels
    private long last;
    private ValueAnimator back;

    LockView(Context c, String style, Runnable onUnlock) {
        super(c);
        this.style = style;
        this.onUnlock = onUnlock;
        deck = style.equals(DECK) ? new Deck(c) : null;
        if (onUnlock == null) p = 0.6f;
        setContentDescription("Lock screen. " + hint(false));
    }

    /** Back to the locked state, for the next time the screen comes on. */
    void reset() {
        if (back != null) back.cancel();
        dragging = false;
        p = open = eject = 0;
        invalidate();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (onUnlock != null) post(tick);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        removeCallbacks(again);
        if (deck != null) deck.cancel();
        onReel = false;
        super.onDetachedFromWindow();
    }

    private float scale() {
        return Math.min(getWidth() / W, getHeight() / H);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (onUnlock == null) return false;
        float s = scale(), x = (e.getX() - (getWidth() - W * s) / 2) / s, y = (e.getY() - (getHeight() - H * s) / 2) / s;
        boolean up = style.equals(FIELD);
        if (eject > 0) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                // the drag starts on the track, or in the lower half for the upward push, so a brush does nothing
                if (up ? y < 360 : y < TRACK_Y - 24) {
                    if (deck == null || !deck.press(x, y, this::invalidate)) return false;
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    onReel = true;
                    downX = x;
                    downY = y;
                    return true;
                }
                if (back != null) back.cancel();
                dragging = true;
                downX = x;
                downY = y;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (onReel && Math.hypot(x - downX, y - downY) > 40) {
                    onReel = false;
                    deck.cancel();
                }
                if (onReel) return true;
                if (!dragging) return false;
                float was = p;
                p = Math.max(0, Math.min(1, up ? (downY - y) / PUSH : (x - downX) / (deck != null ? Deck.TRAVEL : 265)));
                if (was < UNLOCK && p >= UNLOCK) performHapticFeedback(HapticFeedbackConstants.CONFIRM);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                if (onReel) {
                    onReel = false;
                    deck.release();
                    invalidate();
                    return true;
                }
                if (!dragging) return false;
                dragging = false;
                if (p >= UNLOCK && deck != null) eject();
                else if (p >= UNLOCK) onUnlock.run();
                else windBack();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (onReel) {
                    onReel = false;
                    deck.cancel();
                }
                dragging = false;
                windBack();
                return true;
            default:
                return true;
        }
    }

    /** The deck leaves off the top, then the unlock goes ahead. */
    private void eject() {
        ValueAnimator out = ValueAnimator.ofFloat(0, 1);
        out.setDuration(320);
        out.setInterpolator(new android.view.animation.AccelerateInterpolator());
        out.addUpdateListener(a -> {
            eject = (float) a.getAnimatedValue();
            invalidate();
            if (eject >= 1) post(onUnlock);
        });
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        out.start();
    }

    private void windBack() {
        back = ValueAnimator.ofFloat(p, 0);
        back.setDuration(220);
        back.addUpdateListener(a -> {
            p = (float) a.getAnimatedValue();
            invalidate();
        });
        back.start();
    }

    /** TalkBack cannot drag: a double tap unlocks. */
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (onUnlock != null) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
    }

    @Override public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_CLICK && onUnlock != null) {
            onUnlock.run();
            return true;
        }
        return super.performAccessibilityAction(action, args);
    }

    private boolean done() {
        return p >= UNLOCK;
    }

    private String hint(boolean done) {
        if (done) return "RELEASE TO ENTER";
        switch (style) {
            case MAGI: return "SLIDE TO CALL THE VOTE";
            case SYNC: return "SLIDE TO SYNCHRONIZE";
            case FIELD: return "PUSH UP";
            case DECK: return "DRAG THE LATCH";
            default: return "SLIDE TO RELEASE";
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 16 : Math.min(48, now - last);
        last = now;
        if (LockTint.load(getContext())) Deck.repaint();
        boolean live = onUnlock != null, motion = live && ValueAnimator.areAnimatorsEnabled();
        float wanted = done() ? 1 : 0;
        open = motion ? (wanted > open ? Math.min(wanted, open + dt / 260) : Math.max(wanted, open - dt / 160)) : wanted;
        // the waves drift and the barrier breathes; the other two only move with the finger
        boolean idles = motion && (style.equals(SYNC) || style.equals(FIELD));
        if (idles) phase += dt * 0.0022f;

        float s = scale();
        if (deck != null) {
            // no background of its own: the wallpaper shows where the ejected deck was
            canvas.save();
            canvas.translate((getWidth() - W * s) / 2, (getHeight() - H * s) / 2);
            canvas.scale(s, s);
            deck.draw(canvas, p, eject);
            canvas.restore();
            last = 0;
            // reels while playing; the clamps' light breathes either way
            removeCallbacks(again);   // one redraw waiting, however many drew this one
            if (live && (motion || deck.playing())) postDelayed(again, deck.playing() ? 33 : 90);
            return;
        }
        canvas.drawColor(LockTint.of(BG));
        canvas.save();
        canvas.translate((getWidth() - W * s) / 2, (getHeight() - H * s) / 2);
        canvas.scale(s, s);
        head(canvas);
        switch (style) {
            case MAGI: magi(canvas); break;
            case SYNC: sync(canvas); break;
            case FIELD: field(canvas); break;
            default: cage(canvas);
        }
        if (!style.equals(FIELD)) track(canvas);
        centred(canvas, hint(done()), 187, 652, 11, done() ? GR : MU, mono);
        canvas.restore();
        if (idles || open != wanted) postInvalidateOnAnimation();
        else last = 0;
    }

    private void head(Canvas canvas) {
        Context c = getContext();
        Date now = new Date();
        text(canvas, "MAGI-R4", 20, 28, 12, state(), mono);
        int level = c.getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        boolean charging = c.getSystemService(BatteryManager.class).isCharging();
        paint.setTextAlign(Paint.Align.RIGHT);
        paint.setTypeface(mono);
        paint.setTextSize(12);
        paint.setColor(charging ? GR : MU);
        canvas.drawText((charging ? "+ " : "") + level + "%", 355, 28, paint);
        boolean day = DateFormat.is24HourFormat(c);
        String time = DateFormat.format(day ? "HH:mm" : "h:mm", now).toString();
        centred(canvas, time, 187, 108, 66, TX, medium);
        if (!day) {
            float right = 187 + paint.measureText(time) / 2;   // paint still has the clock's size
            text(canvas, DateFormat.format("a", now).toString().toLowerCase(Locale.getDefault()), right + 6, 108, 20,
                    MU, medium);
        }
        centred(canvas, DateFormat.format("EEE  d MMM", now).toString().toUpperCase(Locale.getDefault()),
                187, 138, 13, MU, mono);
    }

    /** The colour of the unlock's state. Sync ratio runs red, orange, yellow, green with the slide. */
    private int state() {
        if (done()) return GR;
        if (style.equals(MAGI)) return RD;
        if (!style.equals(SYNC)) return OR;
        // with a theme on, it rests in the theme's colour instead of starting red
        if (LockTint.themed()) return p < 0.7f ? OR : p < UNLOCK ? YE : GR;
        if (p < 0.4f) return Color.blend(RD, OR, p / 0.4f);
        if (p < 0.7f) return Color.blend(OR, YE, (p - 0.4f) / 0.3f);
        return Color.blend(YE, GR, clamp((p - 0.7f) / (UNLOCK - 0.7f)));
    }

    private void track(Canvas canvas) {
        int c = style.equals(MAGI) && !done() ? OR : state();
        fill(canvas, SF);
        canvas.drawRect(28, TRACK_Y, 347, TRACK_Y + 54, paint);
        for (int i = 0; i < 14; i++) chevron(canvas, 86 + i * 18, TRACK_Y + 15, 14, 24, i / 14f < p ? c : LN);
        float x = 28 + p * 265;
        fill(canvas, c);
        canvas.drawRect(x, TRACK_Y, x + 54, TRACK_Y + 54, paint);
        chevron(canvas, x + 16, TRACK_Y + 15, 22, 24, BG);
    }

    /** L1: three computers vote one by one as the slide passes each third. */
    private void magi(Canvas canvas) {
        float[][] n = {{187, 222, 0, 0.3f}, {96, 420, 0.3f, 0.6f}, {278, 420, 0.6f, UNLOCK}};
        String[] names = {"BALTHASAR 2", "CASPER 3", "MELCHIOR 1"};
        float cx = 187, cy = 346;
        int votes = 0;
        for (float[] m : n) {
            line(canvas, m[0], m[1], cx, cy, LN, 8);
            float part = clamp((p - m[2]) / (m[3] - m[2]));
            if (part > 0) line(canvas, m[0], m[1], m[0] + (cx - m[0]) * part, m[1] + (cy - m[1]) * part, GR, 8);
        }
        for (int i = 0; i < 3; i++) {
            boolean ok = p >= n[i][3];
            if (ok) votes++;
            ring(canvas, n[i][0], n[i][1], 72, ok ? GR : RD, 4, ok ? GRD : RDD);
            centred(canvas, names[i], n[i][0], n[i][1] - 14, 12, ok ? GR : RD, mono);
            centred(canvas, ok ? "承認" : "審議", n[i][0], n[i][1] + 20, 26, ok ? GR : TX, medium);
        }
        ring(canvas, cx, cy, 38, state(), 4, BG);
        centred(canvas, "MAGI", cx, cy + 5, 14, done() ? GR : TX, mono);
        centred(canvas, done() ? "可決  /  ACCESS GRANTED" : p > 0 ? "DELIBERATING  " + votes + " / 3" : "AWAITING OPERATOR",
                187, 532, 16, state(), mono);
    }

    /** L2: two waveforms out of phase come together as the slide goes on. */
    private void sync(Canvas canvas) {
        boolean done = done();
        fill(canvas, 0xFF0F1013);
        canvas.drawRect(20, 165, 355, 425, paint);
        for (int x = 62; x < 350; x += 42) line(canvas, x, 177, x, 413, 0xFF26262B, 1);
        for (int y = 195; y < 420; y += 40) line(canvas, 32, y, 343, y, 0xFF26262B, 1);
        float off = (1 - p) * 2.6f;
        if (done) {
            wave(canvas, 0, GRD, 18);
            wave(canvas, 0, GR, 6);
        } else {
            wave(canvas, off, PU, 4);
            wave(canvas, 0, state(), 4);
        }
        text(canvas, "PILOT", 36, 185, 11, state(), mono);
        text(canvas, "UNIT", 310, 185, 11, done ? GR : PU, mono);
        int percent = done ? 100 : Math.round(9 + 88 * p);
        centred(canvas, String.format(Locale.US, "%02d%%", percent), 187, 494, 58, state(), medium);
        centred(canvas, done ? "同調完了  /  SYNCHRONIZED" : "同調率  /  SYNC RATIO", 187, 532, 15, state(), mono);
    }

    private void wave(Canvas canvas, float offset, int colour, float width) {
        path.rewind();
        for (int x = 32; x <= 343; x += 4) {
            double edge = Math.sin(Math.PI * (x - 31) / 316);
            float y = 295 + (float) (74 * Math.sin((x - 32) / 34.0 + offset - phase) * edge);
            if (x == 32) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        stroke(canvas, colour, width);
    }

    /** L4: the barrier bends and cracks under the push, then shatters. */
    private void field(Canvas canvas) {
        boolean done = done();
        float cx = 187, cy = 348;
        if (!done) {
            float[] radius = {158, 126, 94, 62};
            for (int k = 0; k < 4; k++) {
                float grow = 1 + p * 0.1f * (3 - k) / 3 + 0.012f * (float) Math.sin(phase * 2 - k);
                int rest = k < 2 ? Color.blend(BG, OR, 0.45f) : OR;
                int pushed = k == 3 ? TX : k == 2 ? Color.blend(OR, TX, 0.4f) : OR;
                outline(canvas, cx, cy, radius[k] * grow, Color.blend(rest, pushed, p), 3 + 3 * p);
            }
            centred(canvas, "拒絶", cx, cy + 10, 28, p > 0 ? TX : OR, medium);
            float crack = clamp((p - 0.25f) / 0.7f);
            float[][] d = {{-1, -1}, {1, -0.7f}, {-0.8f, 1}, {1, 0.9f}};
            if (crack > 0) {
                for (float[] v : d) {
                    line(canvas, cx + v[0] * 40, cy + v[1] * 40, cx + v[0] * (40 + 90 * crack),
                            cy + v[1] * (40 + 88 * crack), TX, 2);
                }
            }
        } else {
            for (int k = 0; k < 22; k++) {
                float a = k * 2.4f, r = 80 + (30 + (k % 4) * 16) * open;
                float x = cx + r * (float) Math.cos(a), y = cy + r * (float) Math.sin(a), z = 9 + (k % 3) * 6;
                path.rewind();
                path.moveTo(x, y - z);
                path.lineTo(x + z, y + z * 0.4f);
                path.lineTo(x - z * 0.6f, y + z);
                path.close();
                fill(canvas, k % 3 != 0 ? GR : GRD);
                canvas.drawPath(path, paint);
            }
            ring(canvas, cx, cy, 66, GR, 4, GRD);
            centred(canvas, "中和", cx, cy + 11, 30, GR, medium);
        }
        centred(canvas, done ? "A.T. FIELD NEUTRALIZED"
                : p > 0 ? "FIELD INTEGRITY  " + Math.round(100 - 100 * p) + "%" : "A.T. FIELD ACTIVE",
                187, 170, 16, done ? GR : OR, mono);
        float y = 610 - p * PUSH;
        if (p > 0 && !done) line(canvas, cx, 610, cx, y, OR, 4);
        ring(canvas, cx, y, 27, done ? GR : OR, 4, SF);
        path.rewind();
        path.moveTo(cx - 11, y + 5);
        path.lineTo(cx, y - 8);
        path.lineTo(cx + 11, y + 5);
        stroke(canvas, done ? GR : OR, 5);
    }

    /** L5: each third of the slide pulls one lock bar; with all three out the doors part. */
    private void cage(Canvas canvas) {
        boolean done = done();
        float gap = 70 * open;
        if (open > 0) {
            fill(canvas, GRD);
            canvas.drawRect(117, 160, 257, 505, paint);
            centred(canvas, "解除", 187, 312, 40, GR, medium);
            centred(canvas, "RELEASED", 187, 344, 14, GR, mono);
        }
        for (int dir = -1; dir <= 1; dir += 2) {
            float e = 187 + dir * (gap + 1), far = 187 + dir * 200;
            float[][] edge = {{e, 160}, {e, 250}, {e + dir * 28, 278}, {e + dir * 28, 362}, {e, 390}, {e, 505}};
            path.rewind();
            path.moveTo(far, 160);
            for (float[] q : edge) path.lineTo(q[0], q[1]);
            path.lineTo(far, 505);
            path.close();
            fill(canvas, SF);
            canvas.drawPath(path, paint);
            path.rewind();
            path.moveTo(edge[0][0], edge[0][1]);
            for (float[] q : edge) path.lineTo(q[0], q[1]);
            stroke(canvas, done ? GR : Color.blend(BG, OR, 0.5f), 4);
            for (int k = 0; k < 6; k++) {
                float a = 187 + dir * (gap + 60 + k * 22);
                path.rewind();
                path.moveTo(a, 478);
                path.lineTo(a + dir * 12, 478);
                path.lineTo(a - dir * 8, 505);
                path.lineTo(a - dir * 20, 505);
                path.close();
                fill(canvas, done ? GRD : Color.blend(BG, OR, 0.5f));
                canvas.drawPath(path, paint);
            }
        }
        float[] at = {205, 320, 440};
        int out = 0;
        for (int k = 0; k < 3; k++) {
            float pulled = clamp((p - k / 3f) / (UNLOCK - 2 / 3f));
            float y = at[k], half = 125.5f - (125.5f - 44) * pulled;
            boolean free = pulled >= 1;
            if (free) out++;
            int c = free ? GR : RD;
            float left = 62 - 42 * pulled, right = 313 + 42 * pulled;
            fill(canvas, c);
            canvas.drawRect(left, y, left + half, y + 26, paint);
            canvas.drawRect(right - half, y, right, y + 26, paint);
            if (pulled == 0) {
                fill(canvas, RDD);
                canvas.drawRect(70, y + 4, 305, y + 22, paint);
                centred(canvas, "LOCK 0" + (k + 1), 187, y + 18, 12, TX, mono);
            }
        }
        centred(canvas, done ? "CAGE OPEN" : p > 0 ? "RELEASING  " + out + " / 3" : "RESTRAINTS ENGAGED",
                187, 542, 16, done ? GR : p > 0 ? OR : RD, mono);
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    private void fill(Canvas canvas, int colour) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(LockTint.of(colour));
    }

    private void stroke(Canvas canvas, int colour, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(LockTint.of(colour));
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void line(Canvas canvas, float x0, float y0, float x1, float y1, int colour, float width) {
        fill(canvas, colour);
        paint.setStrokeWidth(width);
        canvas.drawLine(x0, y0, x1, y1, paint);
    }

    private void chevron(Canvas canvas, float x, float y, float w, float h, int colour) {
        path.rewind();
        path.moveTo(x, y);
        path.lineTo(x + w * 0.45f, y);
        path.lineTo(x + w, y + h / 2);
        path.lineTo(x + w * 0.45f, y + h);
        path.lineTo(x, y + h);
        path.lineTo(x + w * 0.55f, y + h / 2);
        path.close();
        fill(canvas, colour);
        canvas.drawPath(path, paint);
    }

    private void octagon(float x, float y, float r) {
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
    }

    private void outline(Canvas canvas, float x, float y, float r, int colour, float width) {
        octagon(x, y, r - width / 2);
        stroke(canvas, colour, width);
    }

    private void ring(Canvas canvas, float x, float y, float r, int edge, float width, int face) {
        octagon(x, y, r);
        fill(canvas, face);
        canvas.drawPath(path, paint);
        outline(canvas, x, y, r, edge, width);
    }

    private void text(Canvas canvas, String s, float x, float y, float size, int colour, Typeface face) {
        fill(canvas, colour);
        paint.setTypeface(face);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(s, x, y, paint);
    }

    private void centred(Canvas canvas, String s, float x, float y, float size, int colour, Typeface face) {
        fill(canvas, colour);
        paint.setTypeface(face);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(s, x, y, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }
}
