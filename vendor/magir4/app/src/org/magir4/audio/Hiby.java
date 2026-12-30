package org.magir4.audio;

import android.app.Activity;
import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;


/**
 * The look of stock HiBy OS on the R4: text styles and controls, drawn here (no HiBy assets), in the current theme's
 * colours.
 *
 * @remarks Measurements come from the stock screens, see {@code docs/hiby-stock-ui.md}. Colours are Android's system
 * colours, which the root bridge sets per theme; call {@link #load} before building a screen.
 */
final class Hiby {
    static int ACCENT, LIST_BG, SCREEN_BG, BAR, TITLE, VALUE, LABEL, TRACK, MENU_TRACK, MARK, OFF_LINE, OFF_KNOB,
            SELECTED;
    /** A theme's own screen header band and section heading colour; 0 and the accent for themes without. */
    static int HEADER, SECTION;

    private Hiby() {
    }

    static void load(Context c) {
        // a light theme (Daylight) puts Android in light mode: its palettes then run the other way round
        boolean light = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_NO;
        int background = c.getColor(light ? android.R.color.system_surface_light
                : android.R.color.system_neutral1_900);
        int foreground = c.getColor(light ? android.R.color.system_on_surface_light
                : android.R.color.system_neutral1_50);
        ACCENT = c.getColor(light ? android.R.color.system_primary_light : android.R.color.system_accent1_100);
        LIST_BG = SCREEN_BG = background;
        BAR = 0xFF000000;
        TITLE = VALUE = foreground;
        LABEL = c.getColor(light ? android.R.color.system_on_surface_variant_light
                : android.R.color.system_neutral2_200);
        TRACK = Color.blend(background, foreground, 0.85f);
        MENU_TRACK = MARK = Color.blend(background, foreground, 0.28f);
        OFF_LINE = Color.blend(background, foreground, 0.2f);
        OFF_KNOB = Color.blend(background, foreground, 0.5f);
        SELECTED = Color.blend(background, BAR, 0.5f);
        HEADER = 0;
        SECTION = ACCENT;
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    }

    /** Black app bar with a back arrow, as on stock's MSEB and PEQ screens. */
    static View appBar(Activity a, String title) {
        LinearLayout bar = row(a);
        bar.setBackgroundColor(BAR);
        bar.setMinimumHeight(dp(a, 56));
        TextView back = text(a, "←", 24, TITLE);
        back.setContentDescription("Back");
        back.setGravity(Gravity.CENTER);
        back.setOnClickListener(v -> a.finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(a, 56), dp(a, 56)));
        TextView t = text(a, title, 20, TITLE);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(dp(a, 16), 0, 0, 0);
        bar.addView(t);
        return bar;
    }

    /** White rounded button (stock MSEB "Save" / "Import"). */
    static TextView pill(Context c, String label, View.OnClickListener l) {
        TextView t = text(c, label, 15, LIST_BG);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 32));
        t.setPadding(dp(c, 16), dp(c, 4), dp(c, 16), dp(c, 4));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(TITLE);
        bg.setCornerRadius(dp(c, 40));
        t.setBackground(bg);
        t.setOnClickListener(l);
        return t;
    }

    /** A confirmation in stock's wording: Confirm, or the X. */
    static void confirm(Context c, String title, String message, Runnable ok) {
        Popup.show((Activity) c, title, text(c, message, 14, LABEL), "Confirm", ok, null, null);
    }

    private static Path octagon(float l, float t, float r, float b, float cut) {
        Path p = new Path();
        p.moveTo(l + cut, t);
        p.lineTo(r - cut, t);
        p.lineTo(r, t + cut);
        p.lineTo(r, b - cut);
        p.lineTo(r - cut, b);
        p.lineTo(l + cut, b);
        p.lineTo(l, b - cut);
        p.lineTo(l, t + cut);
        p.close();
        return p;
    }

    /** Stock's octagon radio button, display only. */
    static final class Radio extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean checked;

        void setChecked(boolean on) {
            checked = on;
            invalidate();
        }

        Radio(Context c, boolean checked) {
            super(c);
            this.checked = checked;
        }

        @Override protected void onDraw(Canvas canvas) {
            float d = getResources().getDisplayMetrics().density, cx = getWidth() / 2f, cy = getHeight() / 2f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f * d);
            paint.setColor(checked ? ACCENT : OFF_KNOB);
            canvas.drawPath(octagon(cx - 10 * d, cy - 10 * d, cx + 10 * d, cy + 10 * d, 6 * d), paint);
            if (!checked) return;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(TITLE);
            canvas.drawPath(octagon(cx - 6 * d, cy - 6 * d, cx + 6 * d, cy + 6 * d, 3.5f * d), paint);
        }
    }

    /** Stock's octagon switch. */
    static final class Toggle extends CompoundButton {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Toggle(Context c, String description) {
            super(c);
            setClickable(true);
            setFocusable(true);
            setContentDescription(description);
        }

        /** The words beside a switch flip it too. */
        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (getParent() instanceof LinearLayout line && line.getOrientation() == LinearLayout.HORIZONTAL
                    && !line.hasOnClickListeners()) {
                line.setOnClickListener(v -> { if (isEnabled()) performClick(); });
            }
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(dp(getContext(), 56), dp(getContext(), 44));
        }

        @Override public void setChecked(boolean checked) {
            super.setChecked(checked);
            invalidate();
        }

        @Override public CharSequence getAccessibilityClassName() {
            return "android.widget.Switch";
        }

        @Override protected void onDraw(Canvas canvas) {
            float d = getResources().getDisplayMetrics().density;
            float left = (getWidth() - 52 * d) / 2, top = (getHeight() - 26 * d) / 2;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f * d);
            paint.setColor(isChecked() ? ACCENT : OFF_LINE);
            canvas.drawPath(octagon(left, top, left + 52 * d, top + 26 * d, 8 * d), paint);
            float x = left + (isChecked() ? 29 : 3) * d;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(isChecked() ? TITLE : OFF_KNOB);
            canvas.drawPath(octagon(x, top + 3 * d, x + 20 * d, top + 23 * d, 6 * d), paint);
        }
    }

    /** Stock's octagon − / + button beside an MSEB slider. */
    static final class Step extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean plus;

        Step(Context c, boolean plus, String description, Runnable onClick) {
            super(c);
            this.plus = plus;
            setContentDescription(description);
            setFocusable(true);
            setOnClickListener(v -> onClick.run());
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(dp(getContext(), 40), dp(getContext(), 40));
        }

        @Override protected void onDraw(Canvas canvas) {
            float d = getResources().getDisplayMetrics().density, cx = getWidth() / 2f, cy = getHeight() / 2f;
            paint.setColor(ACCENT);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f * d);
            canvas.drawPath(octagon(cx - 14 * d, cy - 14 * d, cx + 14 * d, cy + 14 * d, 8 * d), paint);
            canvas.drawLine(cx - 6 * d, cy, cx + 6 * d, cy, paint);
            if (plus) canvas.drawLine(cx, cy - 6 * d, cx, cy + 6 * d, paint);
        }
    }

    /**
     * Stock's three slider styles.
     *
     * @remarks A vertical swipe over a slider scrolls the page instead of changing it: the value moves only after a
     * horizontal drag or a tap. A double tap puts the default back, as in HiBy Music.
     */
    static final class Slider extends View {
        /** MSEB: thick track filled from the centre. PEQ: thin, filled from the left. MENU: the audio menu's. */
        enum Look { MSEB, PEQ, MENU }

        /** Applies a new value and returns the value actually stored. */
        interface OnChange {
            double changed(double value);
        }

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Look look;
        private final double min, max, step;
        private final boolean logarithmic;
        private double value;
        private OnChange listener;
        private float downX, downY;
        private boolean dragging;
        private double fallback = Double.NaN;
        private long lastTap;

        Slider(Context c, Look look, double min, double max, double step, boolean logarithmic) {
            super(c);
            this.look = look;
            this.min = min;
            this.max = max;
            this.step = step;
            this.logarithmic = logarithmic;
            value = min;
            setFocusable(true);
        }

        void setOnChange(OnChange l) {
            listener = l;
        }

        /** Sets the value a double tap returns to. */
        void setDefault(double v) {
            fallback = v;
        }

        /** Shows {@code v} without reporting a change. */
        void show(double v) {
            value = Math.max(min, Math.min(max, v));
            invalidate();
        }

        /** Moves by {@code n} steps and reports it. */
        void nudge(int n) {
            change(value + n * step);
        }

        private void change(double v) {
            double snapped = Math.max(min, Math.min(max, min + Math.round((v - min) / step) * step));
            if (Math.abs(snapped - value) < step / 2) return;
            value = snapped;
            if (listener != null) value = listener.changed(snapped);
            invalidate();
        }

        private float thumbRadius() {
            return dp(getContext(), look == Look.MSEB ? 10 : look == Look.PEQ ? 9 : 6);
        }

        private float position(double v) {
            double f = logarithmic ? Math.log(v / min) / Math.log(max / min) : (v - min) / (max - min);
            float pad = dp(getContext(), 10);
            return (float) (pad + f * (getWidth() - 2 * pad));
        }

        private void changeAt(float x) {
            float pad = dp(getContext(), 10);
            double f = Math.max(0, Math.min(1, (x - pad) / (getWidth() - 2 * pad)));
            change(logarithmic ? min * Math.pow(max / min, f) : min + f * (max - min));
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), dp(getContext(), look == Look.MENU ? 32 : 44));
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!isEnabled()) return false;
            float slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = Math.abs(e.getX() - downX);
                    if (!dragging && dx > slop && dx > Math.abs(e.getY() - downY)) {
                        dragging = true;
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (dragging) changeAt(e.getX());
                    return true;
                case MotionEvent.ACTION_UP:
                    boolean tap = !dragging && Math.hypot(e.getX() - downX, e.getY() - downY) <= slop;
                    if (tap && !Double.isNaN(fallback)
                            && e.getEventTime() - lastTap <= ViewConfiguration.getDoubleTapTimeout()) {
                        change(fallback);
                        lastTap = 0;
                        return true;
                    }
                    lastTap = tap ? e.getEventTime() : 0;
                    if (dragging || tap) changeAt(e.getX());
                    return true;
                default:
                    return true;
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            Context c = getContext();
            float cy = getHeight() / 2f, start = position(min), end = position(max), x = position(value);
            float half = dp(c, look == Look.MSEB ? 2.5f : 1);
            paint.setStyle(Paint.Style.FILL);
            if (look == Look.MSEB) {
                float zero = position(Math.max(min, Math.min(max, 0)));
                paint.setColor(MARK);
                canvas.drawRect(zero, cy - dp(c, 20), zero + Math.max(1, dp(c, 1)), cy + dp(c, 20), paint);
                paint.setColor(TRACK);
                canvas.drawRect(start, cy - half, end, cy + half, paint);
                paint.setColor(ACCENT);
                float dash = dp(c, 5.3f), period = dash + dp(c, 2.7f), length = Math.abs(x - zero);
                for (float at = 0; at < length; at += period) {
                    float from = x > zero ? zero + at : zero - Math.min(length, at + dash);
                    float to = x > zero ? zero + Math.min(length, at + dash) : zero - at;
                    canvas.drawRect(from, cy - half, to, cy + half, paint);
                }
            } else {
                paint.setColor(look == Look.MENU ? MENU_TRACK : TRACK);
                canvas.drawRect(start, cy - half, end, cy + half, paint);
                paint.setColor(ACCENT);
                canvas.drawRect(start, cy - half, x, cy + half, paint);
            }
            paint.setColor(TITLE);
            canvas.drawCircle(x, cy, thumbRadius(), paint);
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.SeekBar");
            info.setRangeInfo(new AccessibilityNodeInfo.RangeInfo(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT,
                    (float) min, (float) max, (float) value));
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }

        @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) nudge(1);
            else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) nudge(-1);
            else return super.performAccessibilityAction(action, arguments);
            return true;
        }
    }
}
