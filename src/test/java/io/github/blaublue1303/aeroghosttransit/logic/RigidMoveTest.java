package io.github.blaublue1303.aeroghosttransit.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

class RigidMoveTest {
    @Test
    void attachedBodyKeepsItsPlaceWhenTheShipTurns() {
        // ship moves 1000 blocks along x and turns 90 degrees around y; the car hangs 10 blocks behind it (+z)
        Quaterniond turned = new Quaterniond().rotateY(Math.PI / 2);
        RigidMove move = new RigidMove(new Vector3d(5, 80, 5), new Quaterniond(), new Vector3d(1005, 90, 5), turned);
        Vector3d car = move.position(new Vector3d(5, 80, 15));
        Vector3d expected = turned.transform(new Vector3d(0, 0, 10)).add(1005, 90, 5);
        assertEquals(0.0, car.distance(expected), 1.0E-9);
        assertEquals(10.0, car.distance(1005, 90, 5), 1.0E-9);
        assertEquals(90.0, move.degrees(), 1.0E-6);
        assertEquals(1.0, Math.abs(move.rotation(new Quaterniond()).dot(turned)), 1.0E-9);
    }

    @Test
    void noMovementChangesNothing() {
        Quaterniond q = new Quaterniond().rotateXYZ(0.3, 1.2, -0.4);
        RigidMove move = new RigidMove(new Vector3d(1, 2, 3), q, new Vector3d(1, 2, 3), q);
        assertEquals(0.0, move.distance(), 1.0E-9);
        assertEquals(0.0, move.degrees(), 1.0E-5);
        assertEquals(0.0, move.position(new Vector3d(9, 8, 7)).distance(9, 8, 7), 1.0E-9);
    }

    @Test
    void partsAreComparedWithTolerance() {
        UUID id = UUID.randomUUID();
        ShipPart a = new ShipPart(id, 1, 2, 3, 0, 0, 0, 1);
        assertTrue(ShipPart.similar(List.of(a), List.of(new ShipPart(id, 1.2f, 2, 3, 0, 0, 0, -1))));
        assertFalse(ShipPart.similar(List.of(a), List.of(new ShipPart(id, 2, 2, 3, 0, 0, 0, 1))));
        assertFalse(ShipPart.similar(List.of(a), List.of()));
        assertFalse(new ShipPart(id, 1, 2, 3, 0, 0, 0, 0).isSane());
        assertFalse(new ShipPart(id, Float.NaN, 2, 3, 0, 0, 0, 1).isSane());
        assertTrue(a.isSane());
    }
}
