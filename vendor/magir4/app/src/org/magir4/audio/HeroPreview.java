package org.magir4.audio;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.PathParser;
import android.view.View;

import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

/**
 * The top of the Themes screen: the home screen as the current choices make it (wallpaper, theme colours, top bar
 * style, battery and height). The bar is drawn with the shapes of SystemUI's MagiArt: keep the two alike.
 */
final class HeroPreview extends View {
    private static final List<String> SHOWN = Arrays.asList("net.stytches.m4rt33", "org.magir4.audio",
            "com.android.settings", "com.android.vending", "app.lawnchair");

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final String theme, style, gauge, size, iconStyle, pack;
    private final boolean tint;
    private final List<Bitmap> art = new ArrayList<>();
    private Bitmap wallpaper;

    HeroPreview(Context c, String theme, String style, String gauge, String size, String iconStyle, String pack,
            boolean tint) {
        super(c);
        this.theme = theme;
        this.style = style;
        this.gauge = gauge;
        this.size = size;
        this.iconStyle = iconStyle;
        this.pack = pack;
        this.tint = tint;
        samples();
        setContentDescription("Preview: " + Themes.name(c, theme) + ", top bar " + style + ", battery " + gauge
                + ", " + size + " height");
    }

    /** Four installed apps, each as the chosen icons show it. */
    private void samples() {
        PackageManager pm = getContext().getPackageManager();
        List<ActivityInfo> apps = IconPacks.apps(getContext());
        apps.sort((a, b) -> rank(a.packageName) - rank(b.packageName));
        Function<ActivityInfo, Drawable> packArt = IconPacks.source(getContext(), pack);
        for (ActivityInfo app : apps.subList(0, Math.min(4, apps.size()))) {
            Drawable d = packArt.apply(app);
            boolean packed = d != null;
            if (!packed) d = app.loadIcon(pm);
            if (IconPacks.ours(iconStyle, tint)) {
                String frame = IconPacks.generated(iconStyle) ? iconStyle : "none";
                Bitmap b = IconPacks.art(d, frame, packed);
                art.add(tint ? IconPacks.recolour(getContext(), b, frame, IconPacks.glyph(d, frame)) : b);
            } else {
                Bitmap b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, 192, 192);
                d.draw(new Canvas(b));
                art.add(b);
            }
        }
    }

    private static int rank(String pkg) {
        int i = SHOWN.indexOf(pkg);
        return i < 0 ? SHOWN.size() : i;
    }

    void setWallpaper(Bitmap b) {
        wallpaper = b;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        Context c = getContext();
        float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight();
        int background = Themes.colour(c, theme, "background", 0xFF121318);
        int accent = Themes.colour(c, theme, "primary", 0xFFFF6A00);
        int surface = Themes.colour(c, theme, "surface", 0xFF2F3036);
        canvas.clipPath(plate(0, 0, w, h, 14 * d));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(background);
        canvas.drawRect(0, 0, w, h, paint);
        if (wallpaper != null) {
            float s = Math.max(w / wallpaper.getWidth(), h / wallpaper.getHeight());
            float ww = wallpaper.getWidth() * s, wh = wallpaper.getHeight() * s;
            canvas.drawBitmap(wallpaper, null, new RectF((w - ww) / 2, (h - wh) / 2, (w + ww) / 2, (h + wh) / 2), paint);
        }
        // heights as the overlays give them: 50, 61 and 72 of the R4's pixels
        float barH = w * ("xl".equals(size) ? 72 : "large".equals(size) ? 61 : 50) / 750;
        topBar(canvas, w, barH, accent);

        float tileW = (w - 36 * d) / 2, tileY = barH + 12 * d;
        for (int i = 0; i < 2; i++) {
            float x = 12 * d + i * (tileW + 12 * d);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(i == 0 ? accent : surface);
            canvas.drawPath(plate(x, tileY, x + tileW, tileY + 34 * d, 10 * d), paint);
            paint.setColor(i == 0 ? background : Themes.colour(c, theme, "foreground", 0xFFE3E2E9));
            canvas.drawRect(x + 16 * d, tileY + 16 * d, x + tileW * 0.6f, tileY + 19 * d, paint);
        }
        float icon = 44 * d, gap = (w - 4 * icon) / 5, y = h - icon - 12 * d;
        for (int i = 0; i < art.size(); i++) {
            float x = gap + i * (icon + gap);
            if (IconPacks.ours(iconStyle, tint)) {
                IconPacks.draw(c, canvas, art.get(i), iconStyle, x, y, icon);
            } else {
                canvas.drawBitmap(art.get(i), null, new RectF(x, y, x + icon, y + icon), paint);
            }
        }
    }

    private void topBar(Canvas canvas, float w, float h, int accent) {
        Context context = getContext();
        boolean band = "band".equals(style), unit1 = "unit-01".equals(theme), unit2 = "unit-02".equals(theme);
        int BODY = unit1 ? 0xFF5B2A9E : unit2 ? 0xFFB3121F : Themes.colour(context, theme, "background", 0xFF0B0A0D);
        int black = unit1 || unit2 ? BODY : Themes.colour(context, theme, "background", 0xFF000000);
        int LINE = accent, TINT = (accent & 0x00FFFFFF) | 0x4D000000, SIDE = (accent & 0x00FFFFFF) | 0x59000000;
        int INK = onAccent(context);
        int ink = band ? INK : accent;
        canvas.save();
        canvas.scale(w / 750, h / 50);
        Canvas c = canvas;
        switch (style) {
            case "rail":
                String rail = "M0,0H750V48H570L554,40H216L200,48H0Z";
                fill(c, rail, BODY);
                fill(c, rail, TINT);
                line(c, "M0,48H200L216,40H554L570,48H750", LINE, 2);
                break;
            case "hazard":
                fill(c, "M0,0H750V50H0Z", BODY);
                fill(c, "M0,0H208L195,46H0Z", SIDE);
                fill(c, "M522,0H750V46H542Z", SIDE);
                for (int x = 200; x < 528; x += 16) fill(c, "M" + (x + 6) + ",42h8l-6,8h-8z", LINE);
                line(c, "M0,46H195L208,0M522,0L542,46H750", LINE, 2);
                break;
            case "band":
                fill(c, "M0,0H750V36L736,50H14L0,36Z", LINE);
                line(c, "M190,43H562", INK, 2);
                break;
            default:
                fill(c, "M0,0H750V50H0Z", black);
        }
        canvas.restore();

        float unit = w / 750;   // one R4 pixel; the taller bars' overlays make what is in them bigger too
        float grow = "xl".equals(size) ? 1.55f : "large".equals(size) ? 1.28f : 1f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ink);
        paint.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        paint.setTextSize(28 * unit * grow);
        paint.setTextAlign(Paint.Align.LEFT);
        float middle = h / 2;
        String time = LocalTime.now().format(DateTimeFormatter.ofPattern(
                android.text.format.DateFormat.is24HourFormat(context) ? "H:mm" : "h:mm"));
        canvas.drawText(time, 44 * unit, middle + 10 * unit * grow, paint);
        // the date plate after the clock
        float side = 28 * unit * grow, x = 44 * unit + paint.measureText(time) + 10 * unit;
        canvas.drawPath(plate(x, middle - side / 2, x + side, middle + side / 2, side * 0.28f), paint);
        paint.setColor(band ? accent : black);
        paint.setTextSize(side * 0.64f);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(String.valueOf(LocalDate.now().getDayOfMonth()), x + side / 2, middle + side * 0.23f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        battery(canvas, w - 44 * unit - 44 * unit * grow, middle - 13 * unit * grow, 44 * unit * grow,
                27 * unit * grow, ink, gauge);
    }

    private int onAccent(Context c) {
        JSONObject t = Themes.all(c).optJSONObject(theme);
        JSONObject contrast = t == null ? null : t.optJSONObject("contrast");
        String hex = contrast == null ? "" : contrast.optString("on-primary", "");
        return hex.isEmpty() ? 0xFF100800 : Color.parse(hex);
    }

    /** The battery shapes of {@code build_topbar.py}: drawn upright in a 12 x 20 box, then turned to lie left to right. */
    private void battery(Canvas canvas, float x, float y, float w, float h, int ink, String kind) {
        Path shape = new Path();
        if (kind.equals("segments")) {
            shape.addPath(path(new float[] {3.5f, 0, 8.5f, 0, 8.5f, 1.5f, 3.5f, 1.5f}));
            for (int i = 0; i < 4; i++) {
                float end = 20 - i * 4.6f, top = end - 3.9f;
                Path cell = path(new float[] {1.6f, top, 12, top, 12, end - 1.6f, 10.4f, end, 0, end, 0, top + 1.6f});
                cell.close();
                shape.addPath(cell);
            }
        } else if (kind.equals("chevrons")) {
            for (int i = 0; i < 5; i++) {
                float t = 15.6f - i * 3.9f;
                Path arrow = path(new float[] {0, t + 2, 6, t, 12, t + 2, 12, t + 4.3f, 6, t + 2.3f, 0, t + 4.3f});
                arrow.close();
                shape.addPath(arrow);
            }
        } else if (kind.equals("octagon")) {
            shape = path(new float[] {3.5f, 0, 8.5f, 0, 12, 3.5f, 12, 16.5f, 8.5f, 20, 3.5f, 20, 0, 16.5f, 0, 3.5f});
            shape.close();
        } else {   // Android's own, upright
            paint.setColor(ink);
            canvas.drawRect(x + w * 0.35f, y, x + w * 0.65f, y + h, paint);
            return;
        }
        Matrix turn = new Matrix();
        turn.setValues(new float[] {0, -w / 20, x + w, h / 12, 0, y, 0, 0, 1});
        shape.transform(turn);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor((ink & 0x00FFFFFF) | 0x45000000);
        canvas.drawPath(shape, paint);
        canvas.save();
        canvas.clipRect(x, y, x + w * 0.7f, y + h);   // part charged, as the real one shows it
        paint.setColor(ink);
        canvas.drawPath(shape, paint);
        canvas.restore();
    }

    private void fill(Canvas canvas, String data, int colour) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colour);
        canvas.drawPath(PathParser.createPathFromPathData(data), paint);
    }

    private void line(Canvas canvas, String data, int colour, int width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(colour);
        canvas.drawPath(PathParser.createPathFromPathData(data), paint);
    }

    private static Path path(float[] points) {
        Path p = new Path();
        p.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) p.lineTo(points[i], points[i + 1]);
        return p;
    }

    private static Path plate(float l, float t, float r, float b, float cut) {
        return path(new float[] {l + cut, t, r - cut, t, r, t + cut, r, b - cut, r - cut, b, l + cut, b, l, b - cut,
            l, t + cut});
    }
}
