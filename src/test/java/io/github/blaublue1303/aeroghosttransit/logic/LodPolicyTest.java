package io.github.blaublue1303.aeroghosttransit.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LodPolicyTest {
    @Test
    void limitShrinksOnlyAfterUnloadNearby() {
        assertEquals(128, LodPolicy.materializeLimit(128, 32, false));
        assertEquals(96, LodPolicy.materializeLimit(128, 32, true));
        assertEquals(0, LodPolicy.materializeLimit(20, 32, true));
    }

    @Test
    void unloadNearbySetsFlagAndLeavingClearsIt() {
        boolean flag = LodPolicy.nearAfterUnload(false, true, false, 120, 128, 32);
        assertTrue(flag, "unloaded while a player is at 120 m");
        flag = LodPolicy.nearAfterUnload(flag, false, false, 150, 128, 32);
        assertTrue(flag, "still inside 160 m: keep");
        flag = LodPolicy.nearAfterUnload(flag, false, false, 161, 128, 32);
        assertFalse(flag, "player left: reset");
        assertFalse(LodPolicy.nearAfterUnload(false, true, false, 400, 128, 32), "unloaded with nobody near");
        assertFalse(LodPolicy.nearAfterUnload(false, true, true, 50, 128, 32), "still loaded");
    }

    @Test
    void ghostRanges() {
        assertTrue(LodPolicy.ghostRecipient(300, false, 128, 512));
        assertTrue(LodPolicy.ghostRecipient(300, true, 128, 512));
        assertFalse(LodPolicy.ghostRecipient(600, false, 128, 512));
        assertFalse(LodPolicy.ghostRecipient(50, true, 128, 512), "near a loaded ship: real ship");
        assertTrue(LodPolicy.ghostRecipient(50, false, 128, 512), "near but still unloaded: box until it is back");
    }
}
