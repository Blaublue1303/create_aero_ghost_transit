package io.github.blaublue1303.aeroghosttransit.logic;

/** Client-side smoothing between two box updates (unit tested). */
public final class Interpolation {
    private Interpolation() {
    }

    /** Progress 0..1 from the previous to the newest update, {@code age} ticks after the newest one arrived. */
    public static double progress(double age, int intervalTicks) {
        if (intervalTicks <= 0) {
            return 1.0D;
        }
        return Math.max(0.0D, Math.min(1.0D, age / intervalTicks));
    }

    public static double lerp(double from, double to, double t) {
        return from + (to - from) * t;
    }
}
