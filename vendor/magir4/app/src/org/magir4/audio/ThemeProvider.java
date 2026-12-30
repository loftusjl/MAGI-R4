package org.magir4.audio;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Tells M4RT33 which theme the device wears and whether it should wear it too.
 *
 * @remarks Theme colours are not sensitive, so anyone may read. {@code call("current")} returns {@code sync}
 * and, when a theme is on, {@code theme}: a JSON object in M4RT33's themes.json shape plus {@code key}.
 * {@code call("set_sync", "1"|"0")} changes the same switch the Themes page shows; only M4RT33 and the adb shell may.
 *
 * @example
 * <pre>
 * content call --uri content://org.magir4.audio.theme --method current
 * </pre>
 */
public final class ThemeProvider extends ContentProvider {
    private static final String PLAYER = "net.stytches.m4rt33";

    @Override public boolean onCreate() {
        return true;
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        Bundle out = new Bundle();
        if ("set_sync".equals(method)) {
            int uid = Binder.getCallingUid();
            if (!PLAYER.equals(getCallingPackage()) && uid != 0 && uid != Process.SHELL_UID) {
                throw new SecurityException("only M4RT33");
            }
            Device.set(getContext(), "theme_sync", "1".equals(arg) ? "1" : "0");
        } else if (!"current".equals(method)) {
            return out;
        }
        out.putBoolean("sync", !"0".equals(Device.get("theme_sync", "1")));
        String id = Device.get("theme", "android");
        if ("android".equals(id)) return out;
        // the themes in M4RT33's own shape (assets/themes.json), under the same ids as ours
        JSONObject theme;
        try (InputStream in = getContext().getAssets().open("themes.json")) {
            theme = new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8)).optJSONObject(id);
        } catch (IOException | JSONException e) {
            throw new IllegalStateException("themes.json", e);
        }
        if (theme == null) return out;
        try {
            out.putString("theme", theme.put("key", id).toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return out;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        return null;
    }

    @Override public String getType(Uri u) {
        return null;
    }

    @Override public Uri insert(Uri u, ContentValues v) {
        return null;
    }

    @Override public int delete(Uri u, String s, String[] a) {
        return 0;
    }

    @Override public int update(Uri u, ContentValues v, String s, String[] a) {
        return 0;
    }
}
