package io.github.blaublue1303.aeroghosttransit.logic;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/** The movement that takes one body from an old to a new pose, to apply the same movement to attached bodies. */
public final class RigidMove {
    private final Vector3d fromPos;
    private final Vector3d toPos;
    private final Quaterniond turn;

    public RigidMove(Vector3dc fromPos, Quaterniondc fromRot, Vector3dc toPos, Quaterniondc toRot) {
        this.fromPos = new Vector3d(fromPos);
        this.toPos = new Vector3d(toPos);
        this.turn = new Quaterniond(toRot).mul(new Quaterniond(fromRot).conjugate()).normalize();
    }

    public Vector3d position(Vector3dc pos) {
        return turn.transform(new Vector3d(pos).sub(fromPos)).add(toPos);
    }

    public Quaterniond rotation(Quaterniondc rot) {
        return new Quaterniond(turn).mul(rot).normalize();
    }

    public double distance() {
        return fromPos.distance(toPos);
    }

    /** Turn angle in degrees, 0 to 180. */
    public double degrees() {
        return Math.toDegrees(2.0D * Math.acos(Math.min(1.0D, Math.abs(turn.w))));
    }
}
