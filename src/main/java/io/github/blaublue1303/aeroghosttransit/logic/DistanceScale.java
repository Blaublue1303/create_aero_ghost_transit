package io.github.blaublue1303.aeroghosttransit.logic;

/**
 * The distance bar of the settings window (unit tested): 8 to 4096 blocks on a logarithmic scale, so 128 and 512 are
 * both easy to grab, and what a player sees at a distance.
 */
public final class DistanceScale {
    public static final int MIN = 8;
    public static final int MAX = 4096;
    private static final double OCTAVES = Math.log((double) MAX / MIN) / Math.log(2);

    /** What is at a distance: the real ship, its distant shape or nothing. */
    public enum Zone {
        REAL, SHAPE, NOTHING
    }

    private DistanceScale() {
    }

    /** @return 0 (left end) to 1 (right end) */
    public static double position(double blocks) {
        double b = Math.max(MIN, Math.min(MAX, blocks));
        return Math.log(b / MIN) / Math.log(2) / OCTAVES;
    }

    /** Opposite of {@link #position}. */
    public static double blocks(double position) {
        double p = Math.max(0, Math.min(1, position));
        return MIN * Math.pow(2, p * OCTAVES);
    }

    /** Rounds a dragged distance to a handy number: steps of about 1/16 of the value. {@code fine} = whole blocks. */
    public static int snap(double blocks, boolean fine) {
        if (fine) {
            return (int) Math.round(blocks);
        }
        int step = Math.max(1, Integer.highestOneBit(Math.max(1, (int) blocks)) / 16);
        return (int) (Math.round(blocks / step) * step);
    }

    public static Zone zone(double blocks, int realUntil, int shapeUntil, boolean shapes) {
        if (blocks <= realUntil) {
            return Zone.REAL;
        }
        return shapes && blocks <= shapeUntil ? Zone.SHAPE : Zone.NOTHING;
    }
}
