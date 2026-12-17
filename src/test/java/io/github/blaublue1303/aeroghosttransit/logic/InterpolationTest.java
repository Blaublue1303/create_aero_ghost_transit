package io.github.blaublue1303.aeroghosttransit.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class InterpolationTest {
    @Test
    void progressIsClamped() {
        assertEquals(0, Interpolation.progress(-3, 10), 1e-9);
        assertEquals(0.5, Interpolation.progress(5, 10), 1e-9);
        assertEquals(1, Interpolation.progress(25, 10), 1e-9);
        assertEquals(1, Interpolation.progress(0, 0), 1e-9);
    }

    @Test
    void lerp() {
        assertEquals(15, Interpolation.lerp(10, 20, 0.5), 1e-9);
    }
}
