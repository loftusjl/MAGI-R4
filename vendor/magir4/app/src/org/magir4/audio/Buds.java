package org.magir4.audio;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.IOException;

/**
 * Earbuds with controls of their own (AirPods, Galaxy Buds, Soundcore Liberty 4 NC): the pair that is connected, and
 * the latest it said. Talking to them blocks, so it happens on a thread of its own and {@link #state} is what the screen
 * draws.
 */
final class Buds {
    private static final String TAG = "Magir4Earbuds";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** The connected pair's answer (keys as in {@link AirPods}), or null with no supported pair. */
    private static volatile Bundle state;
    private static volatile Runnable listener;
    private static boolean started, reading, again;

    private Buds() { }

    static Bundle state() {
        return state;
    }

    /** Called from the screen while it shows: {@code changed} runs on the main thread when there is something new. */
    static synchronized void watch(Context c, Runnable changed) {
        listener = changed;
        if (!started) {
            started = true;
            AirPods.init(c);
            GalaxyBuds.init(c);
        }
        refresh();
    }

    static void unwatch() {
        listener = null;
    }

    static synchronized void refresh() {
        if (reading) {
            again = true;
            return;
        }
        reading = true;
        new Thread(() -> {
            Bundle now = null;
            try {
                BluetoothDevice d = connected();
                if (d != null) now = Earbuds.get(d);
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "read: " + e);
            }
            publish(now);
            synchronized (Buds.class) {
                reading = false;
                if (again) {
                    again = false;
                    refresh();
                }
            }
        }, "Earbuds read").start();
    }

    /** Changes one setting on the connected pair. */
    static void set(String key, String value) {
        new Thread(() -> {
            try {
                BluetoothDevice d = connected();
                if (d == null) return;
                Bundle change = new Bundle();
                change.putString(key, value);
                publish(Earbuds.set(d, change));
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "set " + key + ": " + e);
            }
        }, "Earbuds set").start();
    }

    private static void publish(Bundle answer) {
        // an answer with an address is a pair; a bare error keeps nothing on screen
        Bundle next = answer != null && answer.containsKey("address") ? answer : null;
        if (next == null && state == null) return;
        state = next;
        Runnable l = listener;
        if (l != null) MAIN.post(l);
    }

    private static BluetoothDevice connected() {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null || !a.isEnabled()) return null;
        for (BluetoothDevice d : a.getBondedDevices()) {
            if (d.isConnected() && (AirPods.is(d) || GalaxyBuds.is(d) || Earbuds.soundcoreUuid(d) != null)) return d;
        }
        return null;
    }

    // what the protocol classes answer with
    static Bundle ok() {
        Bundle b = new Bundle();
        b.putBoolean("ok", true);
        return b;
    }

    static Bundle err(String code, String message) {
        Bundle b = new Bundle();
        b.putBoolean("ok", false);
        b.putString("error", code + ": " + message);
        return b;
    }

    /** A pair sent something by itself. */
    static void notify(String what) {
        if (what.equals("earbuds") && listener != null) refresh();
    }
}
