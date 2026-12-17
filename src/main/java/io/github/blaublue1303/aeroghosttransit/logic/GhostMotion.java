package io.github.blaublue1303.aeroghosttransit.logic;

/**
 * Where the client draws the box between two updates (unit tested).
 *
 * <p>Every update carries the position and the velocity (blocks per tick) of the ship at the moment the server sent
 * it. The box is drawn ahead of the last update along that velocity ("dead reckoning"), so a fast ship is not drawn
 * one update interval behind. The jump between where the box was drawn and where the new update says it is gets
 * spread over one interval, so the box never jumps. After {@link #MAX_EXTRAPOLATION_INTERVALS} intervals without an
 * update the box stops instead of flying on.
 *
 * <p>{@code predict = false} is the plain smoothing of version 0.1.0 (glide from the drawn position to the newest
 * update within one interval). It is kept for the comparison in the client test.
 */
public final class GhostMotion {
    public static final double MAX_EXTRAPOLATION_INTERVALS = 2.0D;
    /** A bigger jump (new route, teleport) is not smoothed. */
    public static final double SNAP_DISTANCE = 256.0D;

    private final boolean predict;
    private final double[] base = new double[3];
    private final double[] velocity = new double[3];
    private final double[] correction = new double[3];
    private double age;
    private int interval = 10;
    private boolean hasPose;

    public GhostMotion(boolean predict) {
        this.predict = predict;
    }

    public boolean hasPose() {
        return hasPose;
    }

    /** New update from the server. */
    public void update(double x, double y, double z, double vx, double vy, double vz, int intervalTicks) {
        double[] drawn = hasPose ? position(0.0D) : null;
        base[0] = x;
        base[1] = y;
        base[2] = z;
        if (predict) {
            velocity[0] = vx;
            velocity[1] = vy;
            velocity[2] = vz;
        }
        if (drawn == null) {
            correction[0] = correction[1] = correction[2] = 0.0D;
        } else {
            correction[0] = drawn[0] - x;
            correction[1] = drawn[1] - y;
            correction[2] = drawn[2] - z;
            double jump = Math.sqrt(correction[0] * correction[0] + correction[1] * correction[1]
                    + correction[2] * correction[2]);
            if (jump > SNAP_DISTANCE) {
                correction[0] = correction[1] = correction[2] = 0.0D;
            }
        }
        interval = Math.max(1, intervalTicks);
        age = 0.0D;
        hasPose = true;
    }

    /** One client tick passed. */
    public void tick() {
        age += 1.0D;
    }

    public double age() {
        return age;
    }

    /** Fraction of the old drawn position that is still mixed in (1 right after an update, 0 after one interval). */
    public double blend(double partialTick) {
        return 1.0D - Interpolation.progress(age + partialTick, interval);
    }

    public double[] position(double partialTick) {
        double a = age + partialTick;
        double ahead = predict ? Math.min(a, interval * MAX_EXTRAPOLATION_INTERVALS) : 0.0D;
        double keep = blend(partialTick);
        return new double[] {base[0] + velocity[0] * ahead + correction[0] * keep,
                base[1] + velocity[1] * ahead + correction[1] * keep,
                base[2] + velocity[2] * ahead + correction[2] * keep};
    }
}
