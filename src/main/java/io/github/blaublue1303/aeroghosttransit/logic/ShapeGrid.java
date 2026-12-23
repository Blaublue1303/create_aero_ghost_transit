package io.github.blaublue1303.aeroghosttransit.logic;

import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Coarse 3D shape of a ship (unit tested): a grid of cubic cells in the ship's own frame. Each cell holds 0 (empty) or
 * a colour id (Minecraft map colour, or {@link #GLASS}). {@code cell} is the edge length of a cell in blocks and
 * {@code originX/Y/Z} the lower corner of the grid relative to the controller, like in {@link GhostBox}.
 */
public record ShapeGrid(int nx, int ny, int nz, int cell, float originX, float originY, float originZ, byte[] cells) {
    /** Upper limit for the cells per axis, also checked for data from the network. */
    public static final int MAX_SIDE = 64;
    /** Colour id for blocks without a map colour, mostly glass. */
    public static final byte GLASS = 63;

    public ShapeGrid {
        if (nx < 1 || ny < 1 || nz < 1 || nx > MAX_SIDE || ny > MAX_SIDE || nz > MAX_SIDE || cell < 1 || cell > 4096
                || !Float.isFinite(originX) || !Float.isFinite(originY) || !Float.isFinite(originZ)
                || cells.length != nx * ny * nz) {
            throw new IllegalArgumentException("invalid shape " + nx + "x" + ny + "x" + nz + " cell " + cell);
        }
    }

    /** One flat rectangle on the outside: {@code face} as in the box renderer, corners in cells. */
    public record Quad(int face, int x0, int y0, int z0, int x1, int y1, int z1, byte color) {
    }

    /** Edge length of a cell so that the longest side fits into {@code resolution} cells. */
    public static int cellSize(int longestSide, int resolution) {
        int r = Math.max(1, Math.min(MAX_SIDE, resolution));
        return Math.max(1, (longestSide + r - 1) / r);
    }

    public int index(int x, int y, int z) {
        return x + nx * (y + ny * z);
    }

    public boolean empty() {
        for (byte b : cells) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }

    public boolean sameAs(ShapeGrid o) {
        return o != null && nx == o.nx && ny == o.ny && nz == o.nz && cell == o.cell
                && Math.abs(originX - o.originX) < 0.01F && Math.abs(originY - o.originY) < 0.01F
                && Math.abs(originZ - o.originZ) < 0.01F && Arrays.equals(cells, o.cells);
    }

    // ------------------------------------------------------------------------------------------------------------

    /** Cells compressed for the network and the save file. */
    public byte[] pack() {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            deflater.setInput(cells);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(1024);
            byte[] buffer = new byte[4096];
            while (!deflater.finished()) {
                out.write(buffer, 0, deflater.deflate(buffer));
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    /** @throws IllegalArgumentException if the data does not have exactly the announced size */
    public static ShapeGrid unpack(int nx, int ny, int nz, int cell, float ox, float oy, float oz, byte[] packed) {
        if (nx < 1 || ny < 1 || nz < 1 || nx > MAX_SIDE || ny > MAX_SIDE || nz > MAX_SIDE) {
            throw new IllegalArgumentException("invalid shape size");
        }
        byte[] cells = new byte[nx * ny * nz];
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(packed);
            int n = 0;
            while (n < cells.length) {
                int read = inflater.inflate(cells, n, cells.length - n);
                if (read <= 0) {
                    throw new IllegalArgumentException("shape data too short");
                }
                n += read;
            }
        } catch (DataFormatException e) {
            throw new IllegalArgumentException("broken shape data", e);
        } finally {
            inflater.end();
        }
        return new ShapeGrid(nx, ny, nz, cell, ox, oy, oz, cells);
    }

    // ------------------------------------------------------------------------------------------------------------

    /**
     * The visible outside as few rectangles as possible. Rooms inside a closed hull are not drawn.
     *
     * @param colored false = the whole ship in one colour, neighbouring faces are merged whatever their colour
     */
    public List<Quad> quads(boolean colored) {
        boolean[] outside = outside();
        int[] size = {nx, ny, nz};
        List<Quad> out = new ArrayList<>();
        for (int face = 0; face < 6; face++) {
            // face order: -z, +z, -x, +x, -y, +y
            int axis = face < 2 ? 2 : face < 4 ? 0 : 1;
            int step = (face & 1) == 0 ? -1 : 1;
            int u = (axis + 1) % 3;
            int v = (axis + 2) % 3;
            int[] p = new int[3];
            byte[] mask = new byte[size[u] * size[v]];
            for (p[axis] = 0; p[axis] < size[axis]; p[axis]++) {
                for (p[v] = 0; p[v] < size[v]; p[v]++) {
                    for (p[u] = 0; p[u] < size[u]; p[u]++) {
                        byte c = cells[index(p[0], p[1], p[2])];
                        boolean visible = c != 0;
                        if (visible) {
                            p[axis] += step;
                            visible = p[axis] < 0 || p[axis] >= size[axis] || outside[index(p[0], p[1], p[2])];
                            p[axis] -= step;
                        }
                        mask[p[u] + size[u] * p[v]] = visible ? colored ? c : 1 : 0;
                    }
                }
                merge(mask, size[u], size[v], face, axis, u, v, p[axis] + (step > 0 ? 1 : 0), out);
            }
        }
        return out;
    }

    private static void merge(byte[] mask, int w, int h, int face, int axis, int u, int v, int plane, List<Quad> out) {
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                byte c = mask[i + w * j];
                if (c == 0) {
                    continue;
                }
                int width = 1;
                while (i + width < w && mask[i + width + w * j] == c) {
                    width++;
                }
                int height = 1;
                while (j + height < h && rowIs(mask, i + w * (j + height), width, c)) {
                    height++;
                }
                for (int k = 0; k < height; k++) {
                    Arrays.fill(mask, i + w * (j + k), i + w * (j + k) + width, (byte) 0);
                }
                int[] lo = new int[3];
                int[] hi = new int[3];
                lo[axis] = hi[axis] = plane;
                lo[u] = i;
                hi[u] = i + width;
                lo[v] = j;
                hi[v] = j + height;
                out.add(new Quad(face, lo[0], lo[1], lo[2], hi[0], hi[1], hi[2], c));
            }
        }
    }

    private static boolean rowIs(byte[] mask, int from, int width, byte c) {
        for (int i = 0; i < width; i++) {
            if (mask[from + i] != c) {
                return false;
            }
        }
        return true;
    }

    /** Empty cells that are connected to the outside of the grid. */
    private boolean[] outside() {
        boolean[] seen = new boolean[cells.length];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int z = 0; z < nz; z++) {
            for (int y = 0; y < ny; y++) {
                for (int x = 0; x < nx; x++) {
                    if (x == 0 || y == 0 || z == 0 || x == nx - 1 || y == ny - 1 || z == nz - 1) {
                        visit(x, y, z, seen, queue);
                    }
                }
            }
        }
        while (!queue.isEmpty()) {
            int i = queue.poll();
            int x = i % nx;
            int y = i / nx % ny;
            int z = i / (nx * ny);
            visit(x - 1, y, z, seen, queue);
            visit(x + 1, y, z, seen, queue);
            visit(x, y - 1, z, seen, queue);
            visit(x, y + 1, z, seen, queue);
            visit(x, y, z - 1, seen, queue);
            visit(x, y, z + 1, seen, queue);
        }
        return seen;
    }

    private void visit(int x, int y, int z, boolean[] seen, ArrayDeque<Integer> queue) {
        if (x < 0 || y < 0 || z < 0 || x >= nx || y >= ny || z >= nz) {
            return;
        }
        int i = index(x, y, z);
        if (!seen[i] && cells[i] == 0) {
            seen[i] = true;
            queue.add(i);
        }
    }

    // ------------------------------------------------------------------------------------------------------------

    /** Collects blocks into cells: a cell is filled if a full row of blocks fits in; its colour is the most common one. */
    public static final class Builder {
        private final int nx;
        private final int ny;
        private final int nz;
        private final int cell;
        private final int[] count;
        private final byte[] candidate;
        private final int[] votes;

        public Builder(int sizeX, int sizeY, int sizeZ, int cell) {
            this.cell = cell;
            nx = (sizeX + cell - 1) / cell;
            ny = (sizeY + cell - 1) / cell;
            nz = (sizeZ + cell - 1) / cell;
            count = new int[nx * ny * nz];
            candidate = new byte[count.length];
            votes = new int[count.length];
        }

        /** Block position relative to the lower corner of the ship. */
        public void add(int x, int y, int z, byte color) {
            int i = x / cell + nx * (y / cell + ny * (z / cell));
            count[i]++;
            if (votes[i] == 0) {
                candidate[i] = color;
                votes[i] = 1;
            } else if (candidate[i] == color) {
                votes[i]++;
            } else {
                votes[i]--;
            }
        }

        public ShapeGrid build(float ox, float oy, float oz) {
            byte[] cells = new byte[count.length];
            for (int i = 0; i < cells.length; i++) {
                cells[i] = count[i] >= cell ? candidate[i] : 0;
            }
            return new ShapeGrid(nx, ny, nz, cell, ox, oy, oz, cells);
        }
    }
}
