package io.github.blaublue1303.aeroghosttransit.logic;

import java.util.Comparator;
import java.util.List;

/** Pure helpers for how the box looks (unit tested): colour parsing, face shading and the nearest-first limit. */
public final class GhostStyle {
    public static final int DEFAULT_COLOR = 0x0F1316;
    /** Brightness per face in the order -z, +z, -x, +x, -y, +y (ship frame; the top is the brightest). */
    private static final float[] SHADE = {0.80F, 0.80F, 0.65F, 0.65F, 0.50F, 1.00F};

    private GhostStyle() {
    }

    /** Parses "#RRGGBB", "RRGGBB" or "0xRRGGBB"; anything else gives {@code fallback}. */
    public static int parseColor(String text, int fallback) {
        if (text == null) {
            return fallback;
        }
        String s = text.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        } else if (s.startsWith("0x") || s.startsWith("0X")) {
            s = s.substring(2);
        }
        if (s.length() != 6) {
            return fallback;
        }
        try {
            return Integer.parseInt(s, 16);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** @return packed 0xRRGGBB of {@code color} for the given face (0..5), darkened if {@code shading} is on */
    public static int faceColor(int color, int face, boolean shading) {
        if (!shading || face < 0 || face >= SHADE.length) {
            return color & 0xFFFFFF;
        }
        float f = SHADE[face];
        int r = Math.round((color >> 16 & 255) * f);
        int g = Math.round((color >> 8 & 255) * f);
        int b = Math.round((color & 255) * f);
        return r << 16 | g << 8 | b;
    }

    /** The {@code limit} entries with the smallest distance, nearest first. */
    public static <T> List<T> nearest(List<T> items, java.util.function.ToDoubleFunction<T> distance, int limit) {
        if (items.size() <= limit) {
            return items;
        }
        return items.stream().sorted(Comparator.comparingDouble(distance)).limit(limit).toList();
    }
}
