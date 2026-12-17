package io.github.blaublue1303.aeroghosttransit.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GhostMotionTest {
    /** 120 blocks per second = 6 blocks per tick, an update every 10 ticks. */
    private static final double SPEED = 6.0D;

    @Test
    void fastShipIsNotDrawnBehind() {
        GhostMotion predicted = new GhostMotion(true);
        GhostMotion old = new GhostMotion(false);
        double worstPredicted = 0;
        double worstOld = 0;
        for (int t = 0; t <= 200; t++) {
            double truth = t * SPEED;
            if (t % 10 == 0) {
                predicted.update(truth, 0, 0, SPEED, 0, 0, 10);
                old.update(truth, 0, 0, SPEED, 0, 0, 10);
            }
            if (t >= 20) {
                worstPredicted = Math.max(worstPredicted, Math.abs(predicted.position(0)[0] - truth));
                worstOld = Math.max(worstOld, Math.abs(old.position(0)[0] - truth));
            }
            predicted.tick();
            old.tick();
        }
        assertTrue(worstPredicted < 1e-6, "predicted error " + worstPredicted);
        assertTrue(worstOld >= 50, "old error " + worstOld);
    }

    @Test
    void newUpdateDoesNotJump() {
        GhostMotion m = new GhostMotion(true);
        m.update(0, 0, 0, 6, 0, 0, 10);
        for (int i = 0; i < 5; i++) {
            m.tick();
        }
        double before = m.position(0)[0];
        // the ship bounced back: it is at 20, moving the other way
        m.update(20, 0, 0, -6, 0, 0, 10);
        assertEquals(before, m.position(0)[0], 1e-9);
        for (int i = 0; i < 10; i++) {
            m.tick();
        }
        assertEquals(20 - 60, m.position(0)[0], 1e-9);
    }

    @Test
    void stopsWhenUpdatesStop() {
        GhostMotion m = new GhostMotion(true);
        m.update(0, 0, 0, 6, 0, 0, 10);
        for (int i = 0; i < 100; i++) {
            m.tick();
        }
        assertEquals(6 * 10 * GhostMotion.MAX_EXTRAPOLATION_INTERVALS, m.position(0)[0], 1e-9);
    }

    @Test
    void hugeJumpSnaps() {
        GhostMotion m = new GhostMotion(true);
        m.update(0, 0, 0, 0, 0, 0, 10);
        m.update(5000, 0, 0, 0, 0, 0, 10);
        assertEquals(5000, m.position(0)[0], 1e-9);
    }

    @Test
    void bounceWithEarlyUpdatesStaysClose() {
        // ship goes back and forth between -100 and +100 at 6 blocks per tick; the server sends every 10 ticks and
        // early when the box would be more than 2 blocks off
        GhostMotion m = new GhostMotion(true);
        double[] sentPos = null;
        double[] sentVel = null;
        long sentAt = 0;
        double x = 0;
        double v = SPEED;
        double worst = 0;
        int packets = 0;
        for (int t = 0; t < 400; t++) {
            double prev = x;
            x += v;
            if (Math.abs(x) > 100) {
                x = Math.signum(x) * 200 - x;
                v = -v;
            }
            double[] pos = {x, 0, 0};
            double[] vel = {x - prev, 0, 0};
            boolean send = t % 10 == 0 || sentPos == null
                    || GhostSendPolicy.sendEarly(sentPos, sentVel, t - sentAt, pos, 10);
            if (send) {
                m.update(x, 0, 0, vel[0], 0, 0, 10);
                sentPos = pos;
                sentVel = vel;
                sentAt = t;
                packets++;
            }
            if (t > 20) {
                worst = Math.max(worst, Math.abs(m.position(0)[0] - x));
            }
            m.tick();
        }
        // after a bounce the box needs a few ticks to swing over, but it never trails a whole interval (60 blocks)
        assertTrue(worst < 30, "worst " + worst);
        assertTrue(packets < 400 / 10 + 20, "packets " + packets);
    }
}
