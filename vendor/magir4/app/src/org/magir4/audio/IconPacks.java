package org.magir4.audio;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Log;

import com.android.apksig.ApkSigner;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Icon styles for Lawnchair: our own octagon styles, drawn here from the apps that are installed, plus any icon pack
 * on the device. Our pack is filled from a template, signed with a key kept in this app and installed by it.
 */
final class IconPacks {
    static final String OURS = "org.magir4.icons", STOCK = "stock";
    static final String[][] STYLES = {{"octagon", "Octagon"}, {"double", "Double ring"}, {"solid", "Solid plate"},
        {STOCK, "Stock"}};
    private static final int SLOTS = 400, SIZE = 192;
    private static final String KEY = "magir4-iconpack";
    /** The frame of a pack that only recolours: none of our plates, each icon keeps its own shape. */
    private static final String NONE = "none";
    /**
     * Theme colours from the plate up: the further a pixel is from the icon's background, the higher it goes. The solid
     * plate is the accent, so it climbs the other way. iconpack/build_template.py tints with the same ones.
     */
    private static final int[] RAMP = {android.R.color.system_neutral1_800, android.R.color.system_accent1_600,
        android.R.color.system_accent1_100, android.R.color.system_neutral1_50};
    private static final int[] SOLID_RAMP = {android.R.color.system_accent1_100, android.R.color.system_accent1_600,
        android.R.color.system_neutral1_800, android.R.color.system_neutral1_900};

    private IconPacks() {
    }

    /** @returns the frame: a style id from {@link #STYLES}. */
    static String choice(Context c) {
        return prefs(c).getString("choice", STOCK);
    }

    /** @returns the installed pack the icons come from, or "" for each app's own. */
    static String pack(Context c) {
        String p = prefs(c).getString("pack", "");
        return p.isEmpty() || installed(c).containsKey(p) ? p : "";
    }

    /** Whether icons are recoloured with the theme's colours. */
    static boolean tinted(Context c) {
        return prefs(c).getBoolean("tint", false);
    }

    /** Whether these choices need the pack we draw ourselves. */
    static boolean ours(String style, boolean tint) {
        return tint || generated(style);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("icons", Context.MODE_PRIVATE);
    }

    /**
     * A pack's own icons.
     *
     * @returns for an app, the pack's art for it, or null when the pack has none (or {@code pack} is "")
     */
    static Function<ActivityInfo, Drawable> source(Context c, String pack) {
        Map<String, String> names = new HashMap<>();
        Resources res;
        try {
            if (pack.isEmpty()) return app -> null;
            res = c.getPackageManager().getResourcesForApplication(pack);
            int xml = res.getIdentifier("appfilter", "xml", pack);
            try (InputStream in = xml != 0 ? null : res.getAssets().open("appfilter.xml")) {
                XmlPullParser p;
                if (xml != 0) {
                    p = res.getXml(xml);
                } else {
                    p = XmlPullParserFactory.newInstance().newPullParser();
                    p.setInput(in, null);
                }
                for (int e = p.next(); e != XmlPullParser.END_DOCUMENT; e = p.next()) {
                    if (e != XmlPullParser.START_TAG || !"item".equals(p.getName())) continue;
                    names.put(p.getAttributeValue(null, "component"), p.getAttributeValue(null, "drawable"));
                }
            }
        } catch (Exception e) {   // someone else's pack: any part of it may be malformed
            Log.w("Magir4Icons", "cannot read " + pack, e);
            return app -> null;
        }
        return app -> {
            String name = names.get("ComponentInfo{" + app.packageName + "/" + app.name + "}");
            int id = name == null ? 0 : res.getIdentifier(name, "drawable", pack);
            if (id == 0) return null;
            try {
                Drawable art = res.getDrawable(id, null);
                // small art is pixel art: scale it in hard squares
                if (art.getIntrinsicWidth() > 0 && art.getIntrinsicWidth() < 96) art.setFilterBitmap(false);
                return art;
            } catch (Resources.NotFoundException e) {
                return null;
            }
        };
    }

    static boolean generated(String choice) {
        return choice.equals("octagon") || choice.equals("double") || choice.equals("solid");
    }

    /** Other icon packs installed: package name to label. */
    static Map<String, String> installed(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, String> found = new LinkedHashMap<>();
        for (String action : new String[] {"org.adw.ActivityStarter.THEMES", "org.adw.launcher.THEMES",
                "com.novalauncher.THEME"}) {
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(action), 0)) {
                String p = r.activityInfo.packageName;
                if (!OURS.equals(p)) found.put(p, r.activityInfo.applicationInfo.loadLabel(pm).toString());
            }
        }
        return found;
    }

    /** The apps a launcher shows. */
    static List<ActivityInfo> apps(Context c) {
        List<ActivityInfo> apps = new ArrayList<>();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo r : c.getPackageManager().queryIntentActivities(main, 0)) apps.add(r.activityInfo);
        Collections.sort(apps, (a, b) -> (a.packageName + a.name).compareTo(b.packageName + b.name));
        return apps;
    }

    static final String LAUNCHER = "app.lawnchair";

    /** Set while Lawnchair's sheet is up: until it closes, what Lawnchair reports is not yet the answer. */
    static volatile boolean asking;

    /** The pack Lawnchair has selected, "" for none. */
    static String selected(Context c) {
        return prefs(c).getString("selected", "");
    }

    static void report(Context c, String pack) {
        String now = pack == null ? "" : pack;
        prefs(c).edit().putString("selected", now).apply();
        if (asking || OURS.equals(now)) return;
        // chosen or cleared in Lawnchair's own settings: our pack is no longer what is on screen
        if (drawn(c) || !now.equals(prefs(c).getString("pack", ""))) {
            prefs(c).edit().putString("choice", STOCK).putString("pack", now).putBoolean("tint", false)
                    .putString("drawn", "").apply();
            IconService.sync(c);
        }
    }

    /** @return what to hand back to {@link #restore} if the new choice is turned down. */
    static Map<String, ?> snapshot(Context c) {
        return prefs(c).getAll();
    }

    static void restore(Context c, Map<String, ?> was) {
        SharedPreferences.Editor edit = prefs(c).edit();
        for (String key : new String[] {"choice", "pack", "drawn"}) {
            if (was.containsKey(key)) edit.putString(key, (String) was.get(key));
            else edit.remove(key);
        }
        edit.putBoolean("tint", Boolean.TRUE.equals(was.get("tint"))).commit();
        IconService.sync(c);
    }

    /**
     * Makes this the device's icons: {@code pack}'s art (or each app's own, for "") in {@code style}'s frame, in the
     * theme's colours when {@code tint}. Slow when it has to draw: call off the main thread.
     *
     * @return the pack Lawnchair has still to be asked to select, or null when it needs no asking
     * @throws IOException when the pack cannot be written, signed or installed
     */
    static synchronized String apply(Context c, String style, String pack, boolean tint) throws IOException {
        boolean ours = ours(style, tint);
        String selected = selected(c);
        // Each app's own icons while Lawnchair has a pack selected: ours, with nothing in it. It is the only way back from
        // someone else's pack, and keeping ours selected means Lawnchair does not ask again next time.
        boolean blank = !ours && pack.isEmpty() && !selected.isEmpty();
        if (ours || blank) {
            build(c, style, pack, tint, blank);
            install(c, new File(c.getFilesDir(), "iconpack.apk"));
        } else if (pack.isEmpty() && installedOurs(c)) {
            // without it Lawnchair shows each app's own icons; kept while another pack is only being asked about
            c.getPackageManager().getPackageInstaller().uninstall(OURS, result(c).getIntentSender());
        }
        String use = ours || blank ? OURS : pack;
        prefs(c).edit().putString("choice", style).putString("pack", pack).putBoolean("tint", tint)
                .putString("drawn", ours ? signature(c, style, pack, tint) : "").commit();
        IconService.sync(c);
        return use.isEmpty() || use.equals(selected) ? null : use;
    }

    /** Lawnchair's own sheet: one tap on Apply there. */
    static Intent useInLauncher(String pack) {
        return new Intent("app.lawnchair.APPLY_ICONS").setPackage(LAUNCHER).putExtra("packageName", pack);
    }

    private static boolean installedOurs(Context c) {
        try {
            c.getPackageManager().getApplicationInfo(OURS, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static PendingIntent result(Context c) {
        return PendingIntent.getBroadcast(c, 0, new Intent(c, InstallResult.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
    }

    private static void install(Context c, File apk) throws IOException {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(OURS);
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                Files.copy(apk.toPath(), out);
                session.fsync(out);
            }
            InstallResult.expect();
            session.commit(result(c).getIntentSender());
        }
        String problem = InstallResult.await();
        if (problem != null) {
            // signed by an earlier key (this app's data was cleared): take the old one out, the next try goes in
            if (installedOurs(c)) installer.uninstall(OURS, result(c).getIntentSender());
            throw new IOException("icon pack not installed: " + problem);
        }
        apk.delete();
    }

    /** Whether our pack is in use and still shows the installed apps: then there is nothing to redraw. */
    static boolean current(Context c) {
        return installedOurs(c) && prefs(c).getString("drawn", "")
                .equals(signature(c, choice(c), pack(c), tinted(c)));
    }

    /** Whether our own pack is the one in use, and so has to be redrawn as apps come and go. */
    static boolean drawn(Context c) {
        return !prefs(c).getString("drawn", "").isEmpty();
    }

    /** Changes with the style, the pack, the theme, and any app being added, removed or updated. */
    private static String signature(Context c, String style, String pack, boolean tint) {
        StringBuilder s = new StringBuilder(style).append(tint ? " tint " : " ").append(pack);
        try {
            if (!pack.isEmpty()) {
                s.append(new File(c.getPackageManager().getApplicationInfo(pack, 0).sourceDir).lastModified());
            }
        } catch (PackageManager.NameNotFoundException e) {
            s.append('?');
        }
        for (int colour : new int[] {android.R.color.system_accent1_100, android.R.color.system_accent1_600,
                android.R.color.system_neutral1_800}) {
            s.append(' ').append(c.getColor(colour));
        }
        for (ActivityInfo app : apps(c)) {
            s.append(' ').append(app.name).append(':').append(new File(app.applicationInfo.sourceDir).lastModified());
        }
        return s.toString();
    }

    private static void build(Context c, String style, String pack, boolean tint, boolean blank) throws IOException {
        Function<ActivityInfo, Drawable> packArt = source(c, pack);
        List<ActivityInfo> apps = blank ? new ArrayList<>() : apps(c);
        if (apps.size() > SLOTS) apps = apps.subList(0, SLOTS);
        Map<String, byte[]> replaced = new LinkedHashMap<>();
        StringBuilder filter = new StringBuilder("<resources>\n");
        for (int i = 0; i < apps.size(); i++) {
            ActivityInfo app = apps.get(i);
            Drawable own = packArt.apply(app);
            boolean packed = own != null;
            if (!packed) own = app.loadIcon(c.getPackageManager());
            String frame = generated(style) ? style : NONE;
            Bitmap drawn = art(own, frame, packed);
            char kind = 'i';
            if (tint) {
                Bitmap[] masks = masks(drawn, glyph(own, frame));
                for (int m = 0; m < masks.length; m++) {
                    replaced.put(String.format("res/drawable-nodpi-v4/m%03d_%d.png", i, m), png(masks[m]));
                }
                kind = style.equals("solid") ? 's' : 't';
            } else {
                replaced.put(String.format("res/drawable-nodpi-v4/g%03d.png", i), png(drawn));
            }
            filter.append(String.format("<item component=\"ComponentInfo{%s/%s}\" drawable=\"%c%03d\"/>\n",
                    app.packageName, app.name, kind, i));
        }
        replaced.put("assets/appfilter.xml", filter.append("</resources>\n").toString().getBytes(StandardCharsets.UTF_8));

        Map<String, byte[]> template = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(c.getAssets().open("iconpack.apk"))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) template.put(e.getName(), in.readAllBytes());
        }
        for (String part : new String[] {"under", "over"}) {
            String name = part + "_" + (generated(style) ? style : NONE);
            byte[] plate = template.get("res/drawable/" + name + ".xml");
            if (plate == null) throw new IOException("template has no " + name);
            template.put("res/drawable/" + part + ".xml", plate);
        }
        for (Map.Entry<String, byte[]> e : replaced.entrySet()) {
            if (!template.containsKey(e.getKey())) throw new IOException("template has no " + e.getKey());
            template.put(e.getKey(), e.getValue());
        }
        File unsigned = new File(c.getCacheDir(), "iconpack-unsigned.apk");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(unsigned.toPath()))) {
            for (Map.Entry<String, byte[]> e : template.entrySet()) {
                out.putNextEntry(new ZipEntry(e.getKey()));
                out.write(e.getValue());
                out.closeEntry();
            }
        }
        File signed = new File(c.getFilesDir(), "iconpack.apk.tmp");
        sign(unsigned, signed);
        if (!signed.renameTo(new File(c.getFilesDir(), "iconpack.apk"))) throw new IOException("rename failed");
        unsigned.delete();
    }

    private static byte[] png(Bitmap b) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, out);
        return out.toByteArray();
    }

    /** Whether {@link #art} gives just the app's one-colour glyph, which is all foreground. */
    static boolean glyph(Drawable icon, String style) {
        return style.equals("solid") && icon instanceof AdaptiveIconDrawable
                && ((AdaptiveIconDrawable) icon).getMonochrome() != null;
    }

    /**
     * The art as one white mask per ramp step, to be tinted and stacked: the first is the whole silhouette, each next
     * one the part that reaches that step. A pixel's step is how far its colour is from the icon's background, taken
     * from the ring just inside the silhouette.
     */
    private static Bitmap[] masks(Bitmap art, boolean flat) {
        int w = art.getWidth(), h = art.getHeight(), n = w * h;
        int[] px = new int[n];
        art.getPixels(px, 0, w, 0, 0, w, h);
        float[] step = new float[n];
        Arrays.fill(step, RAMP.length - 1);
        if (!flat) spread(px, w, h, step);
        Bitmap[] masks = new Bitmap[RAMP.length];
        int[] out = new int[n];
        for (int m = 0; m < masks.length; m++) {
            for (int i = 0; i < n; i++) {
                float k = m == 0 ? 1 : Math.max(0, Math.min(1, step[i] - (m - 1)));
                out[i] = Math.round((px[i] >>> 24) * k) << 24 | 0xFFFFFF;
            }
            masks[m] = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
        }
        return masks;
    }

    /** Fills {@code step} from each pixel's distance to the background; art of a single colour stays at the top. */
    private static void spread(int[] px, int w, int h, float[] step) {
        final int r = 6;
        int[] sum = new int[(w + 1) * (h + 1)];   // integral image of the silhouette
        for (int y = 0; y < h; y++) {
            for (int x = 0, row = 0; x < w; x++) {
                row += px[y * w + x] >>> 31;
                sum[(y + 1) * (w + 1) + x + 1] = sum[y * (w + 1) + x + 1] + row;
            }
        }
        int[][] ring = new int[3][px.length];
        int edge = 0, solid = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = px[y * w + x];
                if (p >>> 31 == 0) continue;
                solid++;
                int x0 = Math.max(0, x - r), x1 = Math.min(w, x + r + 1);
                int y0 = Math.max(0, y - r), y1 = Math.min(h, y + r + 1);
                int inside = sum[y1 * (w + 1) + x1] - sum[y0 * (w + 1) + x1] - sum[y1 * (w + 1) + x0]
                        + sum[y0 * (w + 1) + x0];
                if (inside == (2 * r + 1) * (2 * r + 1)) continue;
                for (int c = 0; c < 3; c++) ring[c][edge] = p >> (16 - 8 * c) & 255;
                edge++;
            }
        }
        if (edge == 0) return;
        int[] bg = new int[3];
        for (int c = 0; c < 3; c++) {
            Arrays.sort(ring[c], 0, edge);
            bg[c] = ring[c][edge / 2];
        }
        float[] far = new float[px.length], sorted = new float[solid];
        for (int i = 0, k = 0; i < px.length; i++) {
            float red = (px[i] >> 16 & 255) - bg[0], green = (px[i] >> 8 & 255) - bg[1], blue = (px[i] & 255) - bg[2];
            far[i] = (float) Math.sqrt(0.3f * red * red + 0.55f * green * green + 0.15f * blue * blue) / 255;
            if (px[i] >>> 31 != 0) sorted[k++] = far[i];
        }
        Arrays.sort(sorted);
        float most = sorted[(int) (0.95f * (solid - 1))];
        if (most < 0.12f) return;
        for (int i = 0; i < px.length; i++) step[i] = Math.min(1, far[i] / most) * (RAMP.length - 1);
    }

    /** The art in the theme's colours, as the launcher will stack it. */
    static Bitmap recolour(Context c, Bitmap art, String style, boolean flat) {
        Bitmap bitmap = Bitmap.createBitmap(art.getWidth(), art.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint();
        Bitmap[] masks = masks(art, flat);
        for (int m = 0; m < masks.length; m++) {
            int colour = c.getColor((style.equals("solid") ? SOLID_RAMP : RAMP)[m]);
            paint.setColorFilter(new PorterDuffColorFilter(colour, PorterDuff.Mode.SRC_IN));
            canvas.drawBitmap(masks[m], 0, 0, paint);
        }
        return bitmap;
    }

    private static void sign(File from, File to) throws IOException {
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if (!store.containsAlias(KEY)) {
                KeyPairGenerator g = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");
                g.initialize(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_SIGN).setKeySize(2048)
                        .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                        .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1).build());
                g.generateKeyPair();
            }
            ApkSigner.SignerConfig signer = new ApkSigner.SignerConfig.Builder("MAGIR4",
                    (PrivateKey) store.getKey(KEY, null),
                    Collections.singletonList((X509Certificate) store.getCertificate(KEY))).build();
            new ApkSigner.Builder(Collections.singletonList(signer)).setInputApk(from).setOutputApk(to)
                    .setMinSdkVersion(29).setV1SigningEnabled(false).build().sign();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {   // ApkSigner.sign() declares several
            throw new IOException("could not sign the icon pack", e);
        }
    }

    /** The octagon of iconpack/build_template.py, {@code inset} (of 96) in from a {@code size} square's edge. */
    static Path octagon(float size, float inset) {
        float lo = inset * size / 96, hi = size - lo, cut = (hi - lo) * 0.29f;
        Path p = new Path();
        p.moveTo(lo + cut, lo);
        p.lineTo(hi - cut, lo);
        p.lineTo(hi, lo + cut);
        p.lineTo(hi, hi - cut);
        p.lineTo(hi - cut, hi);
        p.lineTo(lo + cut, hi);
        p.lineTo(lo, hi - cut);
        p.lineTo(lo, lo + cut);
        p.close();
        return p;
    }

    /** What goes between a style's two plates: the app's own art, cut to the octagon. */
    static Bitmap art(Drawable icon, String style, boolean packed) {
        Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        if (style.equals(NONE)) {
            icon.setBounds(0, 0, SIZE, SIZE);
            icon.draw(canvas);
            return bitmap;
        }
        float inset = style.equals("double") ? 13 : style.equals("solid") ? 16 : 5;
        if (glyph(icon, style)) {
            Drawable glyph = ((AdaptiveIconDrawable) icon).getMonochrome().mutate();
            glyph.setColorFilter(new PorterDuffColorFilter(0xFF100800, PorterDuff.Mode.SRC_IN));
            int half = Math.round(SIZE * 0.66f);   // the layer is 108 units for a 72 unit icon
            glyph.setBounds(SIZE / 2 - half, SIZE / 2 - half, SIZE / 2 + half, SIZE / 2 + half);
            glyph.draw(canvas);
            return bitmap;
        }
        canvas.clipPath(octagon(SIZE, inset));
        int box = Math.round(SIZE - 2 * inset * SIZE / 96), mid = SIZE / 2;
        if (icon instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) icon;
            int half = box * 108 / 72 / 2;
            for (Drawable layer : new Drawable[] {adaptive.getBackground(), adaptive.getForeground()}) {
                if (layer == null) continue;
                layer.setBounds(mid - half, mid - half, mid + half, mid + half);
                layer.draw(canvas);
            }
        } else {
            // a plain icon sits on the dark plate inside the corners; pack art, often square, a little further in
            int half = packed ? box * 7 / 20 : box * 2 / 5;
            icon.setBounds(mid - half, mid - half, mid + half, mid + half);
            icon.draw(canvas);
        }
        return bitmap;
    }

    /** One finished icon as the launcher will show it, for the preview. */
    static void draw(Context c, Canvas canvas, Bitmap art, String style, float x, float y, float size) {
        int accent = c.getColor(android.R.color.system_accent1_100);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.save();
        canvas.translate(x, y);
        if (!generated(style)) {   // recoloured, without a frame
            canvas.drawBitmap(art, null, new android.graphics.RectF(0, 0, size, size), paint);
            canvas.restore();
            return;
        }
        paint.setColor(style.equals("solid") ? accent : c.getColor(android.R.color.system_neutral1_800));
        canvas.drawPath(octagon(size, style.equals("octagon") ? 3 : 2), paint);
        canvas.drawBitmap(art, null, new android.graphics.RectF(0, 0, size, size), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(accent);
        if (style.equals("octagon")) {
            paint.setStrokeWidth(size * 6 / 96);
            canvas.drawPath(octagon(size, 3), paint);
        } else if (style.equals("double")) {
            paint.setStrokeWidth(size * 4 / 96);
            canvas.drawPath(octagon(size, 2), paint);
            paint.setColor(c.getColor(android.R.color.system_accent1_600));
            canvas.drawPath(octagon(size, 10), paint);
        }
        canvas.restore();
    }
}
