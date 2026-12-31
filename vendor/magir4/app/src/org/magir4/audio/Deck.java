package org.magir4.audio;

import android.animation.ValueAnimator;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.format.DateFormat;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/**
 * The M4RT33 tape deck lock screen (pen page "M4RT33 lock v2"): the player's full-screen cassette, held by two clamps.
 * Dragging the latch pulls the clamps back; at the end of the rail the deck ejects. The reels, cover and titles follow
 * whatever is playing, and tapping them works them as in M4RT33.
 *
 * @remarks Drawn in {@link LockView}'s 375 x 667 design space. The deck_* art comes from os/tools/deck.
 */
final class Deck {
    static final String PLAYER = "net.stytches.m4rt33";
    /** How far the latch travels. */
    static final float TRAVEL = 241;
    /** How far out each clamp sits from the pen drawing, so that its arms clear the title. */
    private static final float WIDER = 20;
    /** A reel held this long seeks, as in M4RT33. */
    private static final long HOLD = 450, STEP = 250;
    private static final Map<Integer, Halo> glows = new HashMap<>(), rims = new HashMap<>();   // of the clamps
    private static final long BREATH = 6000;
    private static final int AMBER = 0xFFFFB020, DARK = 0xFF0A0402, TAPE = 0xFF0B0704, RED = 0xFFE8112D,
            GREEN = 0xFF7CFF3A;
    /** M4RT33's cassette units (711 x 400) per housing unit; see os/tools/deck/render.py. */
    private static final float K = 1040f / 711;
    private static final Map<Integer, Bitmap> art = new HashMap<>();   // shared by the lock screen and thumbnails

    private final Context context;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fade = new Paint();
    private final Path window = new Path(), strip = new Path();
    private final RectF box = new RectF();
    private final Typeface mono = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL);
    private final Typeface kanji = Typeface.create(Typeface.SERIF, Typeface.BOLD);
    private final Typeface title = Typeface.create("sans-serif", Typeface.BOLD);
    private MediaController media;
    private Bitmap cover, blurred;
    private long looked, frame;
    private float reelLeft, reelRight;
    private final Handler hold = new Handler(Looper.getMainLooper());
    private int pressed;   // -1 the previous reel, 1 the next, 2 between them, 0 nothing
    private boolean seeking;
    private long heldSince, target;
    private Runnable redraw;

    Deck(Context c) {
        context = c;
        window.moveTo(29, 67);
        window.lineTo(53, 37);
        window.lineTo(658, 37);
        window.lineTo(682, 67);
        window.lineTo(682, 280);
        window.quadTo(682, 296, 666, 296);
        window.lineTo(45, 296);
        window.quadTo(29, 296, 29, 280);
        window.close();
        strip.addRoundRect(125.5f, 119.6f, 584.5f, 239.6f, 60, 60, Path.Direction.CW);
        fade.setShader(new LinearGradient(160, 0, 290, 0, 0xFF000000, 0, Shader.TileMode.CLAMP));
        fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    /** Whether M4RT33 is installed: the deck is only offered with it. */
    static boolean available(Context c) {
        try {
            c.getPackageManager().getApplicationInfo(PLAYER, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    boolean playing() {
        PlaybackState state = media == null ? null : media.getPlaybackState();
        return state != null && state.getState() == PlaybackState.STATE_PLAYING;
    }

    /**
     * A finger on a reel or between them, at design coordinates. Lifting it acts; holding a reel seeks, the upper
     * one back and the lower one forward, faster the longer it is held.
     *
     * @returns whether it was on one
     */
    boolean press(float x, float y, Runnable changed) {
        if (media == null || x < 150 || x > 255 || y < 165 || y > 500) return false;
        pressed = y < 265 ? -1 : y > 400 ? 1 : 2;
        redraw = changed;
        seeking = false;
        if (pressed != 2) hold.postDelayed(seek, HOLD);
        return true;
    }

    /** The finger lifted. */
    void release() {
        hold.removeCallbacks(seek);
        if (media != null && pressed != 0 && !seeking) {
            MediaController.TransportControls controls = media.getTransportControls();
            if (pressed == -1) controls.skipToPrevious();
            else if (pressed == 1) controls.skipToNext();
            else if (playing()) controls.pause();
            else controls.play();
        }
        pressed = 0;
    }

    /** The finger slid off, or the screen went away: nothing happens. */
    void cancel() {
        hold.removeCallbacks(seek);
        pressed = 0;
    }

    private final Runnable seek = new Runnable() {
        @Override public void run() {
            if (media == null || pressed == 0) return;
            MediaMetadata data = media.getMetadata();
            long now = SystemClock.uptimeMillis();
            if (!seeking) {
                seeking = true;
                heldSince = now;
                target = position();
            }
            long length = data == null ? 0 : data.getLong(MediaMetadata.METADATA_KEY_DURATION);
            long step = Math.min(20000, 2500 + (now - heldSince) * 7 / 2);
            target = Math.max(0, target + pressed * step);
            if (length > 0) target = Math.min(target, Math.max(0, length - 1500));
            media.getTransportControls().seekTo(target);
            redraw.run();
            hold.postDelayed(this, STEP);
        }
    };

    /** Where the tape is now, in milliseconds. */
    private long position() {
        PlaybackState state = media == null ? null : media.getPlaybackState();
        if (state == null) return 0;
        long at = state.getPosition();
        if (playing()) at += (long) ((SystemClock.elapsedRealtime() - state.getLastPositionUpdateTime())
                * state.getPlaybackSpeed());
        return at;
    }

    /**
     * Whatever is playing, or else what is paused, M4RT33 first either way, so a tape paused here can be started
     * again. Looked up at most once a second.
     */
    private void look() {
        long now = SystemClock.uptimeMillis();
        if (looked != 0 && now - looked < 1000) return;
        looked = now;
        MediaController found = null;
        int best = 0;
        try {
            for (MediaController c : context.getSystemService(MediaSessionManager.class)
                    // the status lights' listener lets a trial install see sessions before the permission is granted
                    .getActiveSessions(new ComponentName(context, LightsService.class))) {
                if (c.getMetadata() == null) continue;
                PlaybackState s = c.getPlaybackState();
                boolean live = s != null && s.getState() == PlaybackState.STATE_PLAYING;
                int rank = (live ? 3 : 1) + (c.getPackageName().equals(PLAYER) ? 1 : 0);
                if (rank > best) {
                    best = rank;
                    found = c;
                }
            }
        } catch (SecurityException ignored) {
            // no media access: an empty tape
        }
        media = found;
    }

    /**
     * @param p the latch, 0 locked to 1 released
     * @param eject how far the deck has left the screen, 0 to 1
     */
    void draw(Canvas canvas, float p, float eject) {
        look();
        MediaMetadata data = media == null ? null : media.getMetadata();
        long length = data == null ? 0 : data.getLong(MediaMetadata.METADATA_KEY_DURATION);
        long at = position();
        float played = length > 0 ? Math.max(0, Math.min(1, at / (float) length)) : 0;

        canvas.save();
        canvas.translate(0, -eject * 700);
        canvas.clipRect(0, 0, 375, 667);
        fill(DARK);
        canvas.drawRect(0, 0, 375, 667, paint);
        picture(canvas, R.drawable.deck_under, 0, 0, 375, 667);
        cassette(canvas, data, at, length, played);
        battery(canvas);
        clamps(canvas, p);
        controls(canvas, p);
        canvas.restore();
        if (eject > 0) hazard(canvas, 667 - eject * 700);
    }

    private void cassette(Canvas canvas, MediaMetadata data, long at, long length, float played) {
        Bitmap image = data == null ? null : data.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (image == null && data != null) image = data.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (image != cover) {
            cover = image;
            // a few pixels stretched over the window is M4RT33's blurred backdrop
            blurred = image == null ? null : Bitmap.createScaledBitmap(image, 14, 14, true);
        }
        canvas.save();
        inCassette(canvas);
        if (cover != null) {
            canvas.save();
            canvas.clipPath(window);
            box.set(9, -180, 702, 513);
            canvas.drawBitmap(blurred, null, box, paint);
            box.set(29, 37, 288, 296);
            canvas.saveLayer(box, null);
            canvas.drawBitmap(cover, null, box, paint);
            canvas.drawRect(box, fade);
            canvas.restore();
            fill(0x38000000);
            canvas.drawPath(window, paint);
            canvas.restore();
        }
        canvas.restore();
        picture(canvas, R.drawable.deck_over, 0, 0, 375, 667);

        canvas.save();
        inCassette(canvas);
        canvas.clipPath(strip);
        if (cover != null) {
            fill(0xB0080809);
            canvas.drawPath(strip, paint);
        }
        fill(TAPE);
        canvas.drawCircle(185.5f, 179.6f, 78 * (float) Math.sqrt(1.44 - 0.63 * played), paint);
        canvas.drawCircle(524.5f, 179.6f, 78 * (float) Math.sqrt(0.81 + 0.63 * played), paint);
        canvas.restore();

        long now = SystemClock.uptimeMillis();
        if (playing() && frame != 0) {
            float seconds = Math.min(100, now - frame) / 1000f;
            reelLeft = (reelLeft - 120 * seconds) % 360;
            reelRight = (reelRight - 140 * seconds) % 360;
        }
        frame = now;
        canvas.save();
        inCassette(canvas);
        reel(canvas, 185.5f, reelLeft);
        reel(canvas, 524.5f, reelRight);
        canvas.restore();
        picture(canvas, R.drawable.deck_front, 0, 0, 375, 667);

        canvas.save();
        inCassette(canvas);
        String name = data == null ? null : data.getString(MediaMetadata.METADATA_KEY_TITLE);
        words(canvas, name == null ? "Nothing playing" : name, 45, 98, 36, Paint.Align.LEFT, 620, 0xFFFFFFFF);
        if (data != null) {
            words(canvas, time(at), 116, 187, 22, Paint.Align.RIGHT, 90, 0xFFFFFFFF);
            words(canvas, length > 0 ? time(length) : "--:--", 594, 187, 22, Paint.Align.LEFT, 90, 0xFFFFFFFF);
            String artist = data.getString(MediaMetadata.METADATA_KEY_ARTIST);
            String album = data.getString(MediaMetadata.METADATA_KEY_ALBUM);
            if (artist != null) words(canvas, artist.toUpperCase(), 355.5f, 265, 21, Paint.Align.CENTER, 460, -1);
            if (album != null) words(canvas, album, 355.5f, 285, 16, Paint.Align.CENTER, 460, 0xB3FFFFFF);
        }
        canvas.restore();
    }

    /** M4RT33 turns its cassette a quarter turn on an upright screen. */
    private void inCassette(Canvas canvas) {
        canvas.translate(375, 0);
        canvas.rotate(90);
        canvas.scale(0.5f, 0.5f);
        canvas.translate(147, 82);
        canvas.scale(K, K);
    }

    private void reel(Canvas canvas, float x, float degrees) {
        float half = 81 / K;
        canvas.save();
        canvas.rotate(degrees, x, 179.6f);
        picture(canvas, R.drawable.deck_hub, x - half, 179.6f - half, half * 2, half * 2);
        canvas.restore();
    }

    private void battery(Canvas canvas) {
        int level = context.getSystemService(BatteryManager.class)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        canvas.save();
        canvas.translate(375, 0);
        canvas.rotate(90);
        canvas.scale(0.5f, 0.5f);
        fill(GREEN);
        for (int i = 0; i < Math.round(level * 0.12f); i++) {
            canvas.drawRect(1256, 520 - i * 17, 1308, 532 - i * 17, paint);
        }
        canvas.restore();
    }

    private void clamps(Canvas canvas, float p) {
        boolean open = p >= 0.97f, moving = p > 0;
        float out = p * 66;
        int left = open ? R.drawable.deck_jaw_l_open : moving ? R.drawable.deck_jaw_l_moving
                : R.drawable.deck_jaw_l_locked;
        int right = open ? R.drawable.deck_jaw_r_open : moving ? R.drawable.deck_jaw_r_moving
                : R.drawable.deck_jaw_r_locked;
        float l = 2 - WIDER - out, r = 265 + WIDER + out;
        // the light first: it comes from under the whole mechanism
        glow(canvas, left, true, l, 158, 108, 324);
        glow(canvas, right, false, r, 158, 108, 324);
        picture(canvas, R.drawable.deck_housing_l, 0, 158, 63, 324);
        picture(canvas, R.drawable.deck_housing_r, 312, 158, 63, 324);
        picture(canvas, left, l, 158, 108, 324);
        picture(canvas, right, r, 158, 108, 324);
    }

    /** A neon tube round the two square ends of a clamp in the theme's colour: a halo and a bright rim, breathing. */
    private void glow(Canvas canvas, int id, boolean leftJaw, float x, float y, float w, float h) {
        Bitmap bitmap = load(id);
        // never down to dark: between 0.8 and full, one breath in six seconds
        float breath = !ValueAnimator.areAnimatorsEnabled() ? 1
                : 0.9f + 0.1f * (float) Math.sin(SystemClock.uptimeMillis() % BREATH * 2 * Math.PI / BREATH);
        paint.setStyle(Paint.Style.FILL);
        halo(canvas, glows, id, leftJaw, bitmap, 33, 3, x, y, w, h, breath);
        halo(canvas, rims, id, leftJaw, bitmap, 9, 3, x, y, w, h, breath);
    }

    private void halo(Canvas canvas, Map<Integer, Halo> cache, int id, boolean leftJaw, Bitmap bitmap, int radius,
            int passes,
            float x, float y, float w, float h, float strength) {
        Halo halo = cache.get(id);
        if (halo == null) {
            Paint blur = new Paint();
            // only outside the shape: over its own drop shadow, never over the metal
            blur.setMaskFilter(new BlurMaskFilter(radius, BlurMaskFilter.Blur.OUTER));
            halo = new Halo();
            halo.shape = ends(bitmap, leftJaw).extractAlpha(blur, halo.offset);
            cache.put(id, halo);
        }
        float sx = w / bitmap.getWidth(), sy = h / bitmap.getHeight();
        box.set(x + halo.offset[0] * sx, y + halo.offset[1] * sy,
                x + (halo.offset[0] + halo.shape.getWidth()) * sx, y + (halo.offset[1] + halo.shape.getHeight()) * sy);
        paint.setColor(LockTint.glow());
        paint.setAlpha(Math.round(255 * strength));
        for (int i = 0; i < passes; i++) canvas.drawBitmap(halo.shape, null, box, paint);   // one pass is faint
    }

    /** A blurred outline and where it sits against its part. */
    private static final class Halo {
        Bitmap shape;
        final int[] offset = new int[2];
    }

    /**
     * The solid metal of a clamp's two ends, without its drop shadow or the bar that joins them: the parts past
     * the bar, at the top and bottom of the art (os/tools/deck/clamps.py, a 120 x 360 drawing).
     */
    private static Bitmap ends(Bitmap art, boolean leftJaw) {
        int w = art.getWidth(), h = art.getHeight();
        int[] px = new int[w * h];
        art.getPixels(px, 0, w, 0, 0, w, h);
        for (int i = 0; i < px.length; i++) {
            int x = i % w * 120 / w, y = i / w * 360 / h;
            boolean end = (leftJaw ? x >= 54 : x < 66) && (y < 84 || y >= 276);
            px[i] = end && px[i] >>> 24 >= 230 ? 0xFF000000 : 0;
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }

    private Bitmap load(int id) {
        Bitmap bitmap = art.get(id);
        if (bitmap == null) {
            bitmap = LockTint.of(BitmapFactory.decodeResource(context.getResources(), id));
            art.put(id, bitmap);
        }
        return bitmap;
    }

    private void controls(Canvas canvas, float p) {
        boolean open = p >= 0.97f;
        int colour = open ? GREEN : p > 0 ? AMBER : RED;
        Date now = new Date();
        String clock = DateFormat.format(DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm", now).toString();
        plate(canvas, 127, 52, 122, 34, AMBER);
        say(canvas, clock, 188, 77, 24, AMBER, mono, Paint.Align.CENTER);
        plate(canvas, 50, 508, 136, 40, colour);   // short of the track length beside it
        say(canvas, open ? "解除" : p > 0 ? "解除中" : "固定", 60, 533, 15, colour, kanji, Paint.Align.LEFT);
        say(canvas, open ? "CLAMPS OPEN" : p > 0 ? "RELEASING" : "LOCKED", 110, 533, 11, colour, mono,
                Paint.Align.LEFT);
        picture(canvas, R.drawable.deck_rail, 22, 566, 331, 70);
        picture(canvas, R.drawable.deck_latch, 30 + p * TRAVEL, 568, 74, 66);
        fill(DARK);
        canvas.drawRect(107, 640, 269, 662, paint);
        say(canvas, open ? "RELEASE TO EJECT" : p > 0 ? "KEEP GOING ▶" : "DRAG THE LATCH ▶", 188, 656, 12, AMBER,
                mono, Paint.Align.CENTER);
    }

    /** The bottom edge of the ejecting deck. */
    private void hazard(Canvas canvas, float y) {
        canvas.save();
        canvas.clipRect(0, y, 375, y + 16);
        fill(DARK);
        canvas.drawRect(0, y, 375, y + 16, paint);
        fill(0xFFFF7300);
        Path stripe = new Path();
        for (int x = -16; x < 375; x += 18) {
            stripe.rewind();
            stripe.moveTo(x + 16, y);
            stripe.lineTo(x + 25, y);
            stripe.lineTo(x + 9, y + 16);
            stripe.lineTo(x, y + 16);
            stripe.close();
            canvas.drawPath(stripe, paint);
        }
        canvas.restore();
    }

    private static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    private void plate(Canvas canvas, float x, float y, float w, float h, int edge) {
        fill(DARK);
        canvas.drawRect(x, y, x + w, y + h, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1);
        paint.setColor(LockTint.of(edge));
        canvas.drawRect(x, y, x + w, y + h, paint);
    }

    private void say(Canvas canvas, String s, float x, float y, float size, int colour, Typeface face,
            Paint.Align align) {
        fill(colour);
        paint.setTypeface(face);
        paint.setTextSize(size);
        paint.setTextAlign(align);
        canvas.drawText(s, x, y, paint);
    }

    /** A line on the cassette, cut with an ellipsis to fit, with a dark edge against the cover. */
    private void words(Canvas canvas, String s, float x, float y, float size, Paint.Align align, float room,
            int colour) {
        paint.setTypeface(title);
        paint.setTextSize(size);
        if (paint.measureText(s) > room) {
            s = s.substring(0, paint.breakText(s, true, room - paint.measureText("…"), null)) + "…";
        }
        paint.setShadowLayer(3, 0, 1, 0xCC000000);
        say(canvas, s, x, y, size, colour, title, align);
        paint.clearShadowLayer();
    }

    /** The theme changed: the art is recoloured again when next drawn. */
    static void repaint() {
        art.clear();
    }

    private void fill(int colour) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(LockTint.of(colour));
    }

    private void picture(Canvas canvas, int id, float x, float y, float w, float h) {
        Bitmap bitmap = load(id);
        fill(0xFFFFFFFF);
        box.set(x, y, x + w, y + h);
        canvas.drawBitmap(bitmap, null, box, paint);
    }
}
