package io.github.blaublue1303.aeroghosttransit.logic;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

class ShapeGridTest {
    private static ShapeGrid grid(int nx, int ny, int nz, byte fill) {
        byte[] cells = new byte[nx * ny * nz];
        java.util.Arrays.fill(cells, fill);
        return new ShapeGrid(nx, ny, nz, 1, 0, 0, 0, cells);
    }

    private static long area(ShapeGrid g, boolean colored) {
        return g.quads(colored).stream()
                .mapToLong(q -> (long) Math.max(1, q.x1() - q.x0()) * Math.max(1, q.y1() - q.y0())
                        * Math.max(1, q.z1() - q.z0()))
                .sum();
    }

    @Test
    void cellSizeFitsTheLongestSide() {
        assertEquals(1, ShapeGrid.cellSize(32, 32));
        assertEquals(2, ShapeGrid.cellSize(33, 32));
        assertEquals(7, ShapeGrid.cellSize(200, 32));
        assertEquals(1, ShapeGrid.cellSize(1, 32));
    }

    @Test
    void solidBlockIsSixQuads() {
        ShapeGrid g = grid(4, 3, 7, (byte) 5);
        assertEquals(6, g.quads(true).size());
        assertEquals(2 * (4 * 3 + 4 * 7 + 3 * 7), area(g, true));
    }

    @Test
    void roomInsideAClosedHullIsNotDrawn() {
        ShapeGrid g = grid(5, 5, 5, (byte) 5);
        g.cells()[g.index(2, 2, 2)] = 0;
        assertEquals(6, g.quads(true).size());
        // with an opening the inside is visible
        g.cells()[g.index(2, 2, 1)] = 0;
        g.cells()[g.index(2, 2, 0)] = 0;
        assertTrue(area(g, true) > 150);
    }

    @Test
    void colorsSplitQuadsOnlyWhenColored() {
        ShapeGrid g = grid(2, 1, 1, (byte) 5);
        g.cells()[1] = 9;
        assertEquals(6, g.quads(false).size());
        assertEquals(10, g.quads(true).size());
    }

    @Test
    void quadAreaIsTheExposedSurface() {
        Random random = new Random(7);
        byte[] cells = new byte[8 * 6 * 9];
        for (int i = 0; i < cells.length; i++) {
            cells[i] = (byte) (random.nextInt(4) == 0 ? 1 + random.nextInt(3) : 0);
        }
        ShapeGrid g = new ShapeGrid(8, 6, 9, 1, 0, 0, 0, cells);
        assertEquals(area(g, false), area(g, true));
        assertTrue(g.quads(false).size() <= g.quads(true).size());
    }

    @Test
    void packAndUnpack() {
        ShapeGrid g = grid(20, 10, 32, (byte) 0);
        new Random(3).nextBytes(g.cells());
        ShapeGrid back = ShapeGrid.unpack(20, 10, 32, 1, 0, 0, 0, g.pack());
        assertArrayEquals(g.cells(), back.cells());
        assertTrue(g.sameAs(back));
        assertThrows(IllegalArgumentException.class, () -> ShapeGrid.unpack(21, 10, 32, 1, 0, 0, 0, g.pack()));
        assertThrows(IllegalArgumentException.class, () -> ShapeGrid.unpack(200, 10, 32, 1, 0, 0, 0, g.pack()));
        assertThrows(IllegalArgumentException.class, () -> ShapeGrid.unpack(2, 2, 2, 1, 0, 0, 0, new byte[] {1, 2, 3}));
    }

    @Test
    void builderKeepsWallsAndDropsSingleBlocks() {
        ShapeGrid.Builder b = new ShapeGrid.Builder(10, 4, 4, 2);
        for (int x = 0; x < 6; x++) {
            b.add(x, 0, 0, (byte) (x == 0 ? 3 : 8)); // one row
        }
        b.add(9, 3, 3, (byte) 8); // single block
        ShapeGrid g = b.build(-1, -2, -3);
        assertEquals(5, g.nx());
        assertEquals(8, g.cells()[g.index(1, 0, 0)]);
        assertEquals(0, g.cells()[g.index(4, 1, 1)]);
        assertFalse(g.empty());
        assertEquals(-2.0F, g.originY());
    }
}
