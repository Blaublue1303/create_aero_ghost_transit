package io.github.blaublue1303.aeroghosttransit.logic;

import java.util.List;
import java.util.UUID;

/**
 * A ship body that is attached to the main one (a coupled car, the turning part of a bearing): where it sits in the
 * frame of the main ship (blocks relative to the controller, rotation as quaternion). The part's own shape is stored
 * under its id like the shape of any ship.
 */
public record ShipPart(UUID id, float x, float y, float z, float qx, float qy, float qz, float qw) {
    /** More attached bodies than this are not drawn in the distance. */
    public static final int MAX_PARTS = 32;
    private static final float MAX_OFFSET = 512.0F;

    public boolean isSane() {
        float q = qx * qx + qy * qy + qz * qz + qw * qw;
        return Math.abs(x) <= MAX_OFFSET && Math.abs(y) <= MAX_OFFSET && Math.abs(z) <= MAX_OFFSET && q > 0.9F
                && q < 1.1F;
    }

    /** Same body at nearly the same place (half a block, about 6 degrees). */
    public boolean similar(ShipPart o) {
        float dx = x - o.x;
        float dy = y - o.y;
        float dz = z - o.z;
        float dot = qx * o.qx + qy * o.qy + qz * o.qz + qw * o.qw;
        return id.equals(o.id) && dx * dx + dy * dy + dz * dz < 0.25F && Math.abs(dot) > 0.9986F;
    }

    /** Whether both lists describe the same arrangement; both must be sorted by id. */
    public static boolean similar(List<ShipPart> a, List<ShipPart> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).similar(b.get(i))) {
                return false;
            }
        }
        return true;
    }
}
