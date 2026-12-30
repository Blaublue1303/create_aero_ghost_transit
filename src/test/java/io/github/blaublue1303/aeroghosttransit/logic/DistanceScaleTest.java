package io.github.blaublue1303.aeroghosttransit.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import io.github.blaublue1303.aeroghosttransit.logic.DistanceScale.Zone;

class DistanceScaleTest {
    @Test
    void positionAndBlocksAreOpposites() {
        assertEquals(0, DistanceScale.position(1), 1e-9);
        assertEquals(1, DistanceScale.position(9999), 1e-9);
        for (int blocks : new int[] {8, 16, 128, 500, 512, 4096}) {
            assertEquals(blocks, DistanceScale.blocks(DistanceScale.position(blocks)), 1e-6);
        }
        assertEquals(4.0 / 9, DistanceScale.position(128), 1e-9);
    }

    @Test
    void snapsToHandyNumbers() {
        assertEquals(128, DistanceScale.snap(130.9, false));
        assertEquals(136, DistanceScale.snap(133, false));
        assertEquals(512, DistanceScale.snap(520, false));
        assertEquals(4096, DistanceScale.snap(4096, false));
        assertEquals(131, DistanceScale.snap(130.9, true));
    }

    @Test
    void zones() {
        assertEquals(Zone.REAL, DistanceScale.zone(128, 128, 512, true));
        assertEquals(Zone.SHAPE, DistanceScale.zone(129, 128, 512, true));
        assertEquals(Zone.NOTHING, DistanceScale.zone(513, 128, 512, true));
        assertEquals(Zone.NOTHING, DistanceScale.zone(300, 128, 512, false));
    }
}
