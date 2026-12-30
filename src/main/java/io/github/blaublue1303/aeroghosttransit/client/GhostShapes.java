package io.github.blaublue1303.aeroghosttransit.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.joml.Matrix4f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;

import io.github.blaublue1303.aeroghosttransit.logic.GhostStyle;
import io.github.blaublue1303.aeroghosttransit.logic.ShapeGrid;
import io.github.blaublue1303.aeroghosttransit.logic.ShipPart;

import net.minecraft.world.level.material.MapColor;

/**
 * Ship shapes the server sent, each as one mesh on the graphics card. The mesh is built once (and again if the look
 * in the client config changes), so drawing a distant ship is a single draw call. Render thread only.
 */
final class GhostShapes {
    /** Far more ships than one server sends; protects against endless growth. */
    private static final int MAX_SHAPES = 1024;
    private static final int GLASS_COLOR = 0xBFD3DE;
    private static final Map<UUID, Entry> SHAPES = new HashMap<>();
    private static final Map<UUID, List<ShipPart>> PARTS = new HashMap<>();

    private GhostShapes() {
    }

    /** Everything that is baked into the mesh. */
    record Look(boolean colored, int color, boolean shading) {
    }

    private static final class Entry {
        final ShapeGrid grid;
        VertexBuffer mesh;
        Look look;

        Entry(ShapeGrid grid) {
            this.grid = grid;
        }

        void close() {
            if (mesh != null) {
                mesh.close();
                mesh = null;
            }
        }
    }

    static void put(UUID vehicleId, ShapeGrid grid) {
        if (SHAPES.size() >= MAX_SHAPES && !SHAPES.containsKey(vehicleId)) {
            return;
        }
        Entry old = SHAPES.put(vehicleId, new Entry(grid));
        if (old != null) {
            old.close();
        }
    }

    static void putParts(UUID vehicleId, List<ShipPart> parts) {
        if (parts.isEmpty()) {
            PARTS.remove(vehicleId);
        } else if (PARTS.size() < MAX_SHAPES || PARTS.containsKey(vehicleId)) {
            PARTS.put(vehicleId, parts);
        }
    }

    /** Bodies attached to this ship, drawn with it. */
    static List<ShipPart> parts(UUID vehicleId) {
        return PARTS.getOrDefault(vehicleId, List.of());
    }

    static boolean has(UUID vehicleId) {
        return SHAPES.containsKey(vehicleId);
    }

    /** The shape of a ship or part, null if the server has not sent it. */
    static ShapeGrid grid(UUID vehicleId) {
        Entry entry = SHAPES.get(vehicleId);
        return entry == null ? null : entry.grid;
    }

    static void clear() {
        SHAPES.values().forEach(Entry::close);
        SHAPES.clear();
        PARTS.clear();
    }

    /**
     * Draws one shape; the render state (shader, depth, blending) must already be set up.
     *
     * @param modelView ship frame (blocks relative to the controller) to view space
     */
    static void draw(UUID vehicleId, Look look, Matrix4f modelView) {
        Entry entry = SHAPES.get(vehicleId);
        if (entry.mesh == null || !look.equals(entry.look)) {
            entry.close();
            entry.mesh = build(entry.grid, look);
            entry.look = look;
        }
        ShapeGrid g = entry.grid;
        Matrix4f matrix = new Matrix4f(modelView).translate(g.originX(), g.originY(), g.originZ()).scale(g.cell());
        entry.mesh.bind();
        entry.mesh.drawWithShader(matrix, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
    }

    private static VertexBuffer build(ShapeGrid grid, Look look) {
        List<ShapeGrid.Quad> quads = grid.quads(look.colored());
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(Math.max(1, quads.size()) * 4 * 16)) {
            BufferBuilder builder = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (ShapeGrid.Quad q : quads) {
                int base = look.colored() ? blockColor(q.color()) : look.color();
                int rgb = GhostStyle.faceColor(base, q.face(), look.shading());
                float[] x = {q.x0(), q.x1()};
                float[] y = {q.y0(), q.y1()};
                float[] z = {q.z0(), q.z1()};
                // corner numbers as in GhostBox.corners: bit 0 = x max, bit 1 = y max, bit 2 = z max
                for (int corner : GhostRenderer.FACES[q.face()]) {
                    builder.addVertex(x[corner & 1], y[corner >> 1 & 1], z[corner >> 2 & 1]).setColor(rgb >> 16 & 255,
                            rgb >> 8 & 255, rgb & 255, 255);
                }
            }
            MeshData data = builder.buildOrThrow();
            VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            buffer.bind();
            buffer.upload(data);
            VertexBuffer.unbind();
            return buffer;
        }
    }

    static int blockColor(byte id) {
        return id == ShapeGrid.GLASS ? GLASS_COLOR : MapColor.byId(id).col;
    }
}
