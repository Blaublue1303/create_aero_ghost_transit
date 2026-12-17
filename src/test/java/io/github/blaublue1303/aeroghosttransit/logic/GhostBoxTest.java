package io.github.blaublue1303.aeroghosttransit.logic;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Quaterniond;
import org.junit.jupiter.api.Test;

class GhostBoxTest {
    @Test
    void defaultIs5x5x20() {
        assertEquals(5, GhostBox.DEFAULT.width(), 1e-9);
        assertEquals(5, GhostBox.DEFAULT.height(), 1e-9);
        assertEquals(20, GhostBox.DEFAULT.length(), 1e-9);
        assertTrue(GhostBox.DEFAULT.isSane());
        assertFalse(new GhostBox(0, 0, 0, 0, 1, 1).isSane());
    }

    @Test
    void unrotatedBoundsAreOffsetPlusPosition() {
        double[] b = GhostBox.DEFAULT.worldBounds(100, 64, -50, null);
        assertArrayEquals(new double[] {97.5, 61.5, -60, 102.5, 66.5, -40}, b, 1e-9);
    }

    @Test
    void quarterTurnSwapsLengthAndWidth() {
        Quaterniond yaw90 = new Quaterniond().rotateY(Math.toRadians(90));
        double[] b = GhostBox.DEFAULT.worldBounds(0, 0, 0, yaw90);
        assertEquals(20, b[3] - b[0], 1e-9);
        assertEquals(5, b[5] - b[2], 1e-9);
        assertEquals(5, b[4] - b[1], 1e-9);
    }

    @Test
    void similarity() {
        GhostBox a = new GhostBox(-1, -1, -1, 1, 1, 1);
        assertTrue(a.similar(new GhostBox(-1.2, -1, -1, 1, 1, 1.3), 0.5));
        assertFalse(a.similar(new GhostBox(-2, -1, -1, 1, 1, 1), 0.5));
        assertFalse(a.similar(null, 0.5));
    }
}
