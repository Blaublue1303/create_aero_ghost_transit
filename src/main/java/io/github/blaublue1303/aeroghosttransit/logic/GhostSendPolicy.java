package io.github.blaublue1303.aeroghosttransit.logic;

/**
 * Server side: when to send the box again before the regular interval (unit tested). The server knows where the
 * client draws the box (last sent position plus velocity times the ticks since then). If the ship is now more than
 * {@link #MAX_ERROR_BLOCKS} away from that, for example because it stopped, turned or bounced back, an extra update
 * goes out at once.
 */
public final class GhostSendPolicy {
    public static final double MAX_ERROR_BLOCKS = 2.0D;
    /** At most one extra update per this many ticks. */
    public static final int MIN_TICKS_BETWEEN = 2;

    private GhostSendPolicy() {
    }

    public static boolean sendEarly(double[] sentPos, double[] sentVelocity, long ticksSinceSent, double[] pos,
            int intervalTicks) {
        if (ticksSinceSent < MIN_TICKS_BETWEEN) {
            return false;
        }
        double ahead = Math.min(ticksSinceSent, intervalTicks * GhostMotion.MAX_EXTRAPOLATION_INTERVALS);
        double dx = sentPos[0] + sentVelocity[0] * ahead - pos[0];
        double dy = sentPos[1] + sentVelocity[1] * ahead - pos[1];
        double dz = sentPos[2] + sentVelocity[2] * ahead - pos[2];
        return dx * dx + dy * dy + dz * dz > MAX_ERROR_BLOCKS * MAX_ERROR_BLOCKS;
    }
}
