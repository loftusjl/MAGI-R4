package org.magir4.audio;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import java.util.function.Consumer;

/**
 * The status light's palette: hue from left to right, full colour at the top to white at the bottom, and a reticle
 * to drag over it. No dark shades: the Brightness setting does that.
 */
final class ColourPad extends View {
    private final Paint hues = new Paint(), fade = new Paint(), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float hue, saturation;
    private Consumer<String> onPick;
    private Consumer<Boolean> onTouching;

    ColourPad(Context c, int rgb) {
        super(c);
        ring.setStyle(Paint.Style.STROKE);
        setContentDescription("Colour palette");
        show(rgb);
    }

    void show(int rgb) {
        float[] hsv = new float[3];
        Color.colorToHSV(0xFF000000 | rgb, hsv);
        hue = hsv[0];
        saturation = hsv[1];
        invalidate();
    }

    void setOnPick(Consumer<String> pick, Consumer<Boolean> touching) {
        onPick = pick;
        onTouching = touching;
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Hiby.dp(getContext(), 220));
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        int[] across = new int[7];
        for (int i = 0; i < across.length; i++) across[i] = Color.HSVToColor(new float[] {(i % 6) * 60, 1, 1});
        hues.setShader(new LinearGradient(0, 0, w, 0, across, null, Shader.TileMode.CLAMP));
        fade.setShader(new LinearGradient(0, 0, 0, h, 0x00FFFFFF, 0xFFFFFFFF, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        canvas.drawRect(0, 0, w, h, hues);
        canvas.drawRect(0, 0, w, h, fade);
        float x = hue / 360 * w, y = (1 - saturation) * h;
        float r = Hiby.dp(getContext(), 14), line = Hiby.dp(getContext(), 2);
        ring.setStrokeWidth(line);
        ring.setColor(Color.BLACK);
        canvas.drawCircle(x, y, r + line / 2, ring);
        ring.setColor(Color.WHITE);
        canvas.drawCircle(x, y, r - line / 2, ring);
        canvas.drawLine(x - r * 1.6f, y, x - r * 1.1f, y, ring);
        canvas.drawLine(x + r * 1.1f, y, x + r * 1.6f, y, ring);
        canvas.drawLine(x, y - r * 1.6f, x, y - r * 1.1f, ring);
        canvas.drawLine(x, y + r * 1.1f, x, y + r * 1.6f, ring);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            // the palette is dragged in both directions: the page must not scroll meanwhile
            getParent().requestDisallowInterceptTouchEvent(true);
            if (onTouching != null) onTouching.accept(true);
        }
        if (action != MotionEvent.ACTION_CANCEL && getWidth() > 0 && getHeight() > 0) {
            hue = 360 * clamp(e.getX() / getWidth());
            saturation = 1 - clamp(e.getY() / getHeight());
            invalidate();
            if (onPick != null) {
                onPick.accept(String.format("%06x",
                        0xFFFFFF & Color.HSVToColor(new float[] {Math.min(hue, 359.9f), saturation, 1})));
            }
        }
        if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && onTouching != null) {
            onTouching.accept(false);
        }
        return true;
    }

    private static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }
}
