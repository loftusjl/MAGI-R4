package org.magir4.audio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

/**
 * Laid over a control while the change it asked for is being carried out: hazard stripes running across the plate and a
 * "同期 SYNC" tag in its corner. Use as the view's foreground; it keeps itself moving while the view is shown.
 */
final class SyncStripes extends Drawable {
    private static final String TAG_TEXT = "同期 SYNC";
    private final float dp;
    private final int stripe, tagFace, tagText;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path plate = new Path(), band = new Path();
    private final Runnable tick = this::invalidateSelf;

    /** @param onAccent whether the plate underneath is filled with the accent */
    SyncStripes(Context c, boolean onAccent) {
        dp = Hiby.dp(c, 1);
        stripe = (onAccent ? Hiby.LIST_BG : Hiby.ACCENT) & 0x00ffffff | 0x48000000;
        tagFace = onAccent ? Hiby.LIST_BG : Hiby.ACCENT;
        tagText = onAccent ? Hiby.ACCENT : Hiby.LIST_BG;
        paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
    }

    @Override public void draw(Canvas canvas) {
        float w = getBounds().width(), h = getBounds().height(), cut = 9 * dp, step = 18 * dp;
        plate.rewind();   // the same cut corners as Ui.plate
        plate.moveTo(cut, 0);
        plate.lineTo(w, 0);
        plate.lineTo(w, h - cut);
        plate.lineTo(w - cut, h);
        plate.lineTo(0, h);
        plate.lineTo(0, cut);
        plate.close();
        canvas.save();
        canvas.clipPath(plate);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(stripe);
        float shift = SystemClock.uptimeMillis() % 600 / 600f * step;
        for (float x = shift - h - step; x < w; x += step) {
            band.rewind();
            band.moveTo(x, h);
            band.lineTo(x + h, 0);
            band.lineTo(x + h + step / 2, 0);
            band.lineTo(x + step / 2, h);
            band.close();
            canvas.drawPath(band, paint);
        }
        paint.setTextSize(9 * dp);
        float tw = paint.measureText(TAG_TEXT), pad = 4 * dp;
        paint.setColor(tagFace);
        canvas.drawRect(w - tw - 2 * pad, 0, w, 13 * dp, paint);
        paint.setColor(tagText);
        canvas.drawText(TAG_TEXT, w - tw - pad, 10 * dp, paint);
        canvas.restore();
        scheduleSelf(tick, SystemClock.uptimeMillis() + 33);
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
}
