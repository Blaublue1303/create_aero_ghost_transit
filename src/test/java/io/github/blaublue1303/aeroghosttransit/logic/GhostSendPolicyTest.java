package io.github.blaublue1303.aeroghosttransit.logic;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GhostSendPolicyTest {
    @Test
    void steadyShipNeedsNoExtraUpdate() {
        assertFalse(GhostSendPolicy.sendEarly(new double[] {0, 0, 0}, new double[] {6, 0, 0}, 5,
                new double[] {30, 0, 0}, 10));
    }

    @Test
    void turnTriggersExtraUpdate() {
        assertTrue(GhostSendPolicy.sendEarly(new double[] {0, 0, 0}, new double[] {6, 0, 0}, 3,
                new double[] {6, 0, 0}, 10));
    }

    @Test
    void notTwiceInARow() {
        assertFalse(GhostSendPolicy.sendEarly(new double[] {0, 0, 0}, new double[] {6, 0, 0}, 1,
                new double[] {-50, 0, 0}, 10));
    }
}
