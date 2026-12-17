package io.github.blaublue1303.aeroghosttransit.logic;

import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * Size of a ship as a box around its controller block: {@code min}/{@code max} are offsets from the controller anchor
 * in the ship's own (unrotated) frame. The world box is the ship pose (anchor position + rotation) applied to it.
 */
public record GhostBox(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
    /** Fallback if the ship was never seen loaded: 5 wide, 5 high, 20 long, centred on the controller. */
    public static final GhostBox DEFAULT = new GhostBox(-2.5D, -2.5D, -10.0D, 2.5D, 2.5D, 10.0D);

    public double width() {
        return maxX - minX;
    }

    public double height() {
        return maxY - minY;
    }

    public double length() {
        return maxZ - minZ;
    }

    public boolean isSane() {
        return width() > 0.0D && height() > 0.0D && length() > 0.0D
                && width() < 4096.0D && height() < 4096.0D && length() < 4096.0D;
    }

    public boolean similar(GhostBox other, double tolerance) {
        return other != null
                && Math.abs(minX - other.minX) <= tolerance && Math.abs(minY - other.minY) <= tolerance
                && Math.abs(minZ - other.minZ) <= tolerance && Math.abs(maxX - other.maxX) <= tolerance
                && Math.abs(maxY - other.maxY) <= tolerance && Math.abs(maxZ - other.maxZ) <= tolerance;
    }

    /** The 8 corners in world space, order: bit 0 = x max, bit 1 = y max, bit 2 = z max. */
    public Vector3d[] corners(double px, double py, double pz, Quaterniond rotation) {
        Vector3d[] out = new Vector3d[8];
        for (int i = 0; i < 8; i++) {
            Vector3d v = new Vector3d((i & 1) == 0 ? minX : maxX, (i & 2) == 0 ? minY : maxY, (i & 4) == 0 ? minZ : maxZ);
            if (rotation != null) {
                rotation.transform(v);
            }
            out[i] = v.add(px, py, pz);
        }
        return out;
    }

    /** Axis-aligned world bounds {minX, minY, minZ, maxX, maxY, maxZ} of the rotated box. */
    public double[] worldBounds(double px, double py, double pz, Quaterniond rotation) {
        double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE,
                -Double.MAX_VALUE};
        for (Vector3d c : corners(px, py, pz, rotation)) {
            b[0] = Math.min(b[0], c.x);
            b[1] = Math.min(b[1], c.y);
            b[2] = Math.min(b[2], c.z);
            b[3] = Math.max(b[3], c.x);
            b[4] = Math.max(b[4], c.y);
            b[5] = Math.max(b[5], c.z);
        }
        return b;
    }
}
