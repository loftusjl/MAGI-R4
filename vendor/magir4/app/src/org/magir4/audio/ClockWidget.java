package org.magir4.audio;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.util.TypedValue;
import android.widget.RemoteViews;

import com.android.systemui.shared.clocks.MagiPanel;

/**
 * The home screen clock: the timer panel of the lock screen styles, with ticking seconds. Each widget has its own
 * style, chosen in {@link ClockStyleActivity} (long-press the widget, then edit).
 */
public final class ClockWidget extends AppWidgetProvider {
    private static final int FALLBACK = 0xFFFFB020;
    static final String[] STYLES = {"MAGI-R4 panel", "MAGI-R4 alert", "MAGI-R4 stacked"};
    static final int PANEL = 0, ALERT = 1, STACKED = 2;

    static SharedPreferences styles(Context c) {
        return c.getSharedPreferences("clock_widget", Context.MODE_PRIVATE);
    }

    @Override public void onReceive(Context c, Intent intent) {
        if ("org.magir4.audio.CLOCK_REFRESH".equals(intent.getAction())) refresh(c);
        else super.onReceive(c, intent);
    }

    @Override public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        refresh(c);
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager manager, int id, Bundle options) {
        refresh(c);
    }

    @Override public void onDeleted(Context c, int[] ids) {
        SharedPreferences.Editor edit = styles(c).edit();
        for (int id : ids) edit.remove(String.valueOf(id));
        edit.apply();
    }

    /** Redraws every clock on the home screen: theme, battery, what is playing. */
    static void refresh(Context c) {
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        int[] ids = manager.getAppWidgetIds(new ComponentName(c, ClockWidget.class));
        if (ids.length == 0) return;
        int theme = Themes.colour(c, Themes.current(), "primary", FALLBACK);
        MagiPanel.State state = state(c);
        state.time = false;
        for (int id : ids) {
            // as wide as the launcher's cells are; every measure of the panel follows from that
            Bundle cells = manager.getAppWidgetOptions(id);
            int width = cells.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
            if (width <= 0) width = 300;
            int style = styles(c).getInt(String.valueOf(id), PANEL);
            // and no taller than them, or the panel's lower edge is cut off
            int height = cells.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
            if (height > 0) width = Math.min(width, (int) (height * MagiPanel.WIDTH / height(style)));
            manager.updateAppWidget(id, views(c, width, style, theme, state));
        }
    }

    /** Battery, charging and what plays, as they are now. */
    static MagiPanel.State state(Context c) {
        MagiPanel.State state = new MagiPanel.State();
        Intent battery = c.getApplicationContext()
                .registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (battery != null) {
            state.battery = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100
                    / Math.max(1, battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
            state.charging = battery.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        }
        state.level = MagiPanel.level(c.getSystemService(AudioManager.class));
        return state;
    }

    private static float height(int style) {
        return style == STACKED ? MagiPanel.STACKED_HEIGHT : MagiPanel.WIDE_HEIGHT;
    }

    /** The panel as a picture, `pixels` wide. */
    static Bitmap picture(int pixels, int style, int theme, MagiPanel.State state) {
        Bitmap panel = Bitmap.createBitmap(pixels, Math.round(pixels * height(style) / MagiPanel.WIDTH),
                Bitmap.Config.ARGB_8888);
        new MagiPanel().draw(new Canvas(panel), pixels, style == ALERT ? MagiPanel.ALERT_RED : theme,
                style == STACKED, state);
        return panel;
    }

    private static RemoteViews views(Context c, int width, int style, int theme, MagiPanel.State state) {
        float unit = width / MagiPanel.WIDTH, density = c.getResources().getDisplayMetrics().density;
        int accent = style == ALERT ? MagiPanel.ALERT_RED : theme;

        RemoteViews views = new RemoteViews(c.getPackageName(), R.layout.widget_clock);
        views.setImageViewBitmap(R.id.panel, picture(Math.round(width * density), style, theme, state));
        views.setViewLayoutWidth(R.id.clock, width, TypedValue.COMPLEX_UNIT_DIP);
        views.setViewLayoutHeight(R.id.clock, height(style) * unit, TypedValue.COMPLEX_UNIT_DIP);
        // where the panel leaves room for the digits; the stacked one's are stretched taller than the font's
        boolean stacked = style == STACKED;
        for (int id : new int[] {R.id.time, R.id.ghost_time}) {
            if (stacked) place(views, id, unit, 12, 66, 244, 86, 122f / 86);
            else place(views, id, unit, 10, 44, 181, 64, 1);
        }
        for (int id : new int[] {R.id.seconds, R.id.ghost_seconds}) {
            if (stacked) place(views, id, unit, 256, 101, 87, 57, 122f / 86);
            else place(views, id, unit, 191, 65, 66, 43, 1);
        }
        for (int id : new int[] {R.id.time, R.id.seconds}) views.setTextColor(id, accent | 0xFF000000);
        for (int id : new int[] {R.id.ghost_time, R.id.ghost_seconds}) {
            views.setTextColor(id, (accent & 0x00FFFFFF) | 0x2A000000);
        }
        views.setOnClickPendingIntent(R.id.clock, PendingIntent.getActivity(c, 0,
                new Intent(AlarmClock.ACTION_SHOW_ALARMS), PendingIntent.FLAG_IMMUTABLE));
        return views;
    }

    /** A line of digits, in the panel's design units; its text is as tall as its box. */
    private static void place(RemoteViews views, int id, float unit, int x, int y, int width, int height,
            float stretch) {
        views.setFloat(id, "setScaleY", stretch);
        views.setViewLayoutMargin(id, RemoteViews.MARGIN_START, x * unit, TypedValue.COMPLEX_UNIT_DIP);
        views.setViewLayoutMargin(id, RemoteViews.MARGIN_TOP, y * unit, TypedValue.COMPLEX_UNIT_DIP);
        views.setViewLayoutWidth(id, width * unit, TypedValue.COMPLEX_UNIT_DIP);
        views.setViewLayoutHeight(id, height * unit, TypedValue.COMPLEX_UNIT_DIP);
        views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, height * unit);
    }
}
