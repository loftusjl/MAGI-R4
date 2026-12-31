package org.magir4.audio;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.android.systemui.shared.clocks.MagiPanel;

import java.util.Calendar;

/** Picks the style of one home screen clock: the three panels, drawn as they would look now. */
public final class ClockStyleActivity extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        int id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish();
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int margin = Math.round(20 * density);
        int width = getResources().getDisplayMetrics().widthPixels - 2 * margin;
        int theme = Themes.colour(this, Themes.current(), "primary", 0xFFFFB020);
        MagiPanel.State state = ClockWidget.state(this);
        Calendar now = Calendar.getInstance();
        state.hour = android.text.format.DateFormat.is24HourFormat(this)
                ? now.get(Calendar.HOUR_OF_DAY) : (now.get(Calendar.HOUR_OF_DAY) + 11) % 12 + 1;
        state.minute = now.get(Calendar.MINUTE);
        state.second = now.get(Calendar.SECOND);
        int chosen = ClockWidget.styles(this).getInt(String.valueOf(id), ClockWidget.PANEL);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(margin, margin, margin, margin);
        for (int style = 0; style < ClockWidget.STYLES.length; style++) {
            TextView name = new TextView(this);
            name.setText(ClockWidget.STYLES[style] + (style == chosen ? "  \u25cf" : ""));
            name.setTextSize(16);
            name.setTextColor(theme | 0xFF000000);
            name.setPadding(0, margin / 2, 0, margin / 4);
            list.addView(name);

            ImageView picture = new ImageView(this);
            picture.setImageBitmap(ClockWidget.picture(width, style, theme, state));
            picture.setContentDescription(ClockWidget.STYLES[style]);
            int pick = style;
            picture.setOnClickListener(v -> {
                ClockWidget.styles(this).edit().putInt(String.valueOf(id), pick).apply();
                ClockWidget.refresh(this);
                setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
                finish();
            });
            list.addView(picture, new LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(list);
        setContentView(scroll);
    }
}
