package org.magir4.audio;

/** Small ARGB helpers for theme colours. */
final class Color {
    private Color() {
    }

    /** @returns {@code from} moved {@code amount} (0..1) of the way to {@code to}, opaque. */
    static int blend(int from, int to, float amount) {
        int r = mix((from >> 16) & 0xFF, (to >> 16) & 0xFF, amount);
        int g = mix((from >> 8) & 0xFF, (to >> 8) & 0xFF, amount);
        int b = mix(from & 0xFF, to & 0xFF, amount);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int mix(int a, int b, float amount) {
        return Math.round(a + (b - a) * amount);
    }

    /** @returns the opaque colour of {@code #rrggbb}. */
    static int parse(String hex) {
        return 0xFF000000 | Integer.parseInt(hex.substring(1), 16);
    }
}
