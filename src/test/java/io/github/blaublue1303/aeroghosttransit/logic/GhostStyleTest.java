package io.github.blaublue1303.aeroghosttransit.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

class GhostStyleTest {
    @Test
    void parsesColours() {
        assertEquals(0xFF8800, GhostStyle.parseColor("#ff8800", 1));
        assertEquals(0x123456, GhostStyle.parseColor("0x123456", 1));
        assertEquals(0xABCDEF, GhostStyle.parseColor(" ABCDEF ", 1));
    }

    @Test
    void badColourGivesFallback() {
        assertEquals(7, GhostStyle.parseColor("red", 7));
        assertEquals(7, GhostStyle.parseColor("#12345", 7));
        assertEquals(7, GhostStyle.parseColor("#GGGGGG", 7));
        assertEquals(7, GhostStyle.parseColor(null, 7));
    }

    @Test
    void shadingDarkensSidesButNotTop() {
        assertEquals(0xC8C8C8, GhostStyle.faceColor(0xC8C8C8, 5, true));
        assertEquals(0x646464, GhostStyle.faceColor(0xC8C8C8, 4, true));
        assertEquals(0xC8C8C8, GhostStyle.faceColor(0xC8C8C8, 4, false));
    }

    @Test
    void nearestKeepsTheClosest() {
        List<Integer> r = GhostStyle.nearest(List.of(50, 10, 30, 20), i -> i, 2);
        assertEquals(List.of(10, 20), r);
        assertEquals(List.of(5, 1), GhostStyle.nearest(List.of(5, 1), i -> i, 5));
    }
}
