package org.magir4.audio;

import android.content.Context;
import android.content.SharedPreferences;

/** The handful of colours the owner keeps: {@link #SLOTS} slots of rrggbb, "" for an empty one. */
final class SavedColours {
    static final int SLOTS = 6;

    private SavedColours() {
    }

    static String[] all(Context c) {
        String[] out = new String[SLOTS];
        for (int i = 0; i < SLOTS; i++) out[i] = prefs(c).getString("slot" + i, "");
        return out;
    }

    /** The slot holding this colour, or -1. */
    static int find(Context c, String hex) {
        String[] all = all(c);
        for (int i = 0; i < SLOTS; i++) if (all[i].equalsIgnoreCase(hex)) return i;
        return -1;
    }

    /** Into the first empty slot; false when all are taken. */
    static boolean add(Context c, String hex) {
        int free = find(c, "");
        if (free < 0) return false;
        prefs(c).edit().putString("slot" + free, hex).apply();
        return true;
    }

    static void remove(Context c, int slot) {
        prefs(c).edit().remove("slot" + slot).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("colours", Context.MODE_PRIVATE);
    }
}
