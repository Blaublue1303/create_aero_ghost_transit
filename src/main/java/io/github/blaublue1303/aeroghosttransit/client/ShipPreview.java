package io.github.blaublue1303.aeroghosttransit.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.VertexConsumer;

import io.github.blaublue1303.aeroghosttransit.ClientConfig.GhostLook;
import io.github.blaublue1303.aeroghosttransit.logic.GhostStyle;
import io.github.blaublue1303.aeroghosttransit.logic.ShapeGrid;
import io.github.blaublue1303.aeroghosttransit.logic.ShipPart;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.FastColor;
import net.minecraft.world.level.material.MapColor;

/**
 * The turning ship in the settings window, drawn from the same shapes as the distant ships in the world: a ship the
 * server has already sent (the player's own train), else a small built-in maglev.
 */
final class ShipPreview {
    /** A ship with more faces is not drawn here every frame; the built-in one is shown instead. */
    private static final int MAX_FACES = 12000;

    /** One flat face in ship space; {@code side} as in {@link GhostRenderer#FACES}. */
    private record Face(Vector3f[] corners, int side, int color) {
    }

    private final List<Face> faces = new ArrayList<>();
    private final List<Face> box = new ArrayList<>();
    private final Vector3f center = new Vector3f();
    private float across;
    private float height;
    private final boolean own;

    private ShipPreview(boolean own) {
        this.own = own;
    }

    static ShipPreview create() {
        for (GhostClientState.Ghost ghost : GhostClientState.ghosts()) {
            UUID ship = ghost.vehicleId().orElse(null);
            ShapeGrid grid = ship == null ? null : GhostShapes.grid(ship);
            if (grid == null) {
                continue;
            }
            ShipPreview preview = new ShipPreview(true);
            preview.add(grid, new Matrix4f());
            for (ShipPart part : GhostShapes.parts(ship)) {
                ShapeGrid partGrid = GhostShapes.grid(part.id());
                if (partGrid != null) {
                    preview.add(partGrid, new Matrix4f().translate(part.x(), part.y(), part.z())
                            .rotate(new Quaternionf(part.qx(), part.qy(), part.qz(), part.qw())));
                }
            }
            if (!preview.faces.isEmpty() && preview.faces.size() <= MAX_FACES) {
                preview.finish();
                return preview;
            }
        }
        ShipPreview preview = new ShipPreview(false);
        preview.add(maglev(), new Matrix4f());
        preview.finish();
        return preview;
    }

    /** Whether this is a ship from the world, not the built-in one. */
    boolean isOwnShip() {
        return own;
    }

    private void add(ShapeGrid grid, Matrix4f toShip) {
        Matrix4f matrix = new Matrix4f(toShip).translate(grid.originX(), grid.originY(), grid.originZ()).scale(grid.cell());
        for (ShapeGrid.Quad q : grid.quads(true)) {
            faces.add(face(matrix, q.face(), new float[] {q.x0(), q.x1()}, new float[] {q.y0(), q.y1()},
                    new float[] {q.z0(), q.z1()}, GhostShapes.blockColor(q.color())));
        }
    }

    private static Face face(Matrix4f matrix, int side, float[] x, float[] y, float[] z, int color) {
        Vector3f[] corners = new Vector3f[4];
        for (int i = 0; i < 4; i++) {
            int corner = GhostRenderer.FACES[side][i];
            corners[i] = matrix.transformPosition(new Vector3f(x[corner & 1], y[corner >> 1 & 1], z[corner >> 2 & 1]));
        }
        return new Face(corners, side, color);
    }

    private void finish() {
        Vector3f min = new Vector3f(Float.MAX_VALUE);
        Vector3f max = new Vector3f(-Float.MAX_VALUE);
        for (Face face : faces) {
            for (Vector3f corner : face.corners()) {
                min.min(corner);
                max.max(corner);
            }
        }
        min.add(max, center).mul(0.5F);
        float dx = max.x - min.x;
        float dz = max.z - min.z;
        across = Math.max(1, (float) Math.sqrt(dx * dx + dz * dz));
        height = Math.max(1, max.y - min.y);
        for (int side = 0; side < 6; side++) {
            box.add(face(new Matrix4f(), side, new float[] {min.x, max.x}, new float[] {min.y, max.y},
                    new float[] {min.z, max.z}, 0));
        }
    }

    /**
     * Draws the ship around a point of the screen.
     *
     * @param width  room for the ship in pixels, whatever way it is turned
     * @param far    0 = the real ship with its block colours, 1 = the distant look, between = blended
     * @param yaw    radians
     * @param pitch  radians, positive = seen from above
     */
    void draw(GuiGraphics graphics, float x, float y, float width, float roomHeight, float yaw, float pitch, float far,
            GhostLook look, int color, boolean shading) {
        float tilted = height * (float) Math.cos(pitch) + across * (float) Math.abs(Math.sin(pitch));
        float scale = Math.min(width / across, roomHeight / tilted);
        if (scale <= 0) {
            return;
        }
        // screen y points down; depth is squeezed so that the ship stays below texts and tooltips
        Matrix4f toScreen = new Matrix4f().translate(x, y, 60).scale(scale, -scale, scale * 40 / Math.max(1, width))
                .rotateX(pitch).rotateY(yaw).translate(-center.x, -center.y, -center.z);
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer consumer = graphics.bufferSource().getBuffer(RenderType.gui());
        Vector3f[] p = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
        for (Face face : look == GhostLook.BOX && far > 0.5F ? box : faces) {
            float area = 0;
            for (int i = 0; i < 4; i++) {
                toScreen.transformPosition(face.corners()[i], p[i]);
            }
            for (int i = 0; i < 4; i++) {
                Vector3f next = p[i + 1 & 3];
                area += p[i].x * next.y - next.x * p[i].y;
            }
            int real = GhostStyle.faceColor(face.color(), face.side(), true);
            int distant = GhostStyle.faceColor(look == GhostLook.COLORED ? face.color() : color, face.side(), shading);
            int rgb = 0xFF000000 | FastColor.ARGB32.lerp(far, real, distant);
            for (int i = 0; i < 4; i++) {
                Vector3f corner = p[area <= 0 ? i : 3 - i]; // the winding the GUI does not cull
                consumer.addVertex(pose, corner.x, corner.y, corner.z).setColor(rgb);
            }
        }
        graphics.flush();
    }

    /** Two streamlined cars, white with a red stripe and a row of windows. */
    private static ShapeGrid maglev() {
        int length = 34;
        int width = 6;
        ShapeGrid.Builder builder = new ShapeGrid.Builder(length, 6, width, 1);
        for (int x = 0; x < length; x++) {
            int fromEnd = Math.min(x, length - 1 - x);
            boolean gap = x == length / 2 || x == length / 2 - 1;
            int top = gap ? 4 : Math.min(5, 2 + fromEnd / 2 + (fromEnd > 0 ? 1 : 0));
            for (int y = 0; y <= top; y++) {
                for (int z = 0; z < width; z++) {
                    boolean side = z == 0 || z == width - 1;
                    if (side && (y == 5 || gap || fromEnd == 0)) {
                        continue; // round roof, narrow gangway and nose
                    }
                    MapColor color = MapColor.SNOW;
                    if (y == 0 || gap) {
                        color = MapColor.COLOR_GRAY;
                    } else if (y == 2 && side) {
                        color = MapColor.COLOR_RED;
                    }
                    boolean window = side && y == 3 && fromEnd > 4 && x % 4 != 0;
                    boolean windscreen = !side && fromEnd <= 4 && fromEnd >= 1 && y == top && y >= 3;
                    builder.add(x, y, z, window || windscreen ? (byte) MapColor.COLOR_LIGHT_BLUE.id : (byte) color.id);
                }
            }
        }
        return builder.build(0, 0, 0);
    }
}
