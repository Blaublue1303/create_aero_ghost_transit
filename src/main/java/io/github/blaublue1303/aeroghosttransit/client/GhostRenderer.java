package io.github.blaublue1303.aeroghosttransit.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;

import io.github.blaublue1303.aeroghosttransit.ClientConfig;
import io.github.blaublue1303.aeroghosttransit.ClientConfig.GhostLook;
import io.github.blaublue1303.aeroghosttransit.logic.GhostStyle;
import io.github.blaublue1303.aeroghosttransit.logic.ShipPart;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws the distant ships: their coarse shape if the server sent one (one prepared mesh per ship), else a plain
 * cuboid. No collision, no shadow, no block entities.
 */
public final class GhostRenderer {
    /** Corner numbers per face, order -z, +z, -x, +x, -y, +y. */
    static final int[][] FACES = {
            {0, 2, 3, 1}, // -z
            {4, 5, 7, 6}, // +z
            {0, 4, 6, 2}, // -x
            {1, 3, 7, 5}, // +x
            {0, 1, 5, 4}, // -y
            {2, 6, 7, 3}  // +y
    };

    private GhostRenderer() {
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || GhostClientState.ghosts().isEmpty() || !ClientConfig.GHOST_RENDERING.get()) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        List<GhostClientState.Ghost> visible = new ArrayList<>();
        for (GhostClientState.Ghost ghost : GhostClientState.ghosts()) {
            if (ghost.vehicleId().isEmpty() || !SableClientView.realShipVisible(mc.level, ghost.vehicleId().get())) {
                visible.add(ghost);
            }
        }
        visible = GhostStyle.nearest(visible, g -> {
            double[] p = g.position(partialTick);
            double dx = p[0] - cam.x, dy = p[1] - cam.y, dz = p[2] - cam.z;
            return dx * dx + dy * dy + dz * dz;
        }, ClientConfig.MAX_VISIBLE_GHOSTS.get());
        if (visible.isEmpty()) {
            return;
        }

        GhostLook look = ClientConfig.GHOST_LOOK.get();
        int color = GhostStyle.parseColor(ClientConfig.GHOST_COLOR.get(), GhostStyle.DEFAULT_COLOR);
        boolean shading = ClientConfig.FACE_SHADING.get();
        Matrix4f matrix = event.getPoseStack().last().pose();
        List<GhostClientState.Ghost> shapes = new ArrayList<>();
        List<GhostClientState.Ghost> boxes = new ArrayList<>();
        for (GhostClientState.Ghost ghost : visible) {
            boolean shape = look != GhostLook.BOX && ghost.vehicleId().isPresent()
                    && GhostShapes.has(ghost.vehicleId().get());
            (shape ? shapes : boxes).add(ghost);
        }
        if (!boxes.isEmpty()) {
            drawBoxes(mc, boxes, matrix, cam, partialTick, color, shading);
        }
        if (!shapes.isEmpty()) {
            boolean colored = look == GhostLook.COLORED;
            // block colours get darker at night, like the terrain; the dark silhouette stays as it is
            float light = colored ? mc.level.getSkyDarken(partialTick) : 1.0F;
            drawShapes(shapes, matrix, cam, partialTick, new GhostShapes.Look(colored, colored ? 0 : color, shading),
                    light);
        }
    }

    private static void drawShapes(List<GhostClientState.Ghost> ghosts, Matrix4f pose, Vec3 cam, float partialTick,
            GhostShapes.Look look, float light) {
        RenderType type = RenderType.debugQuads(); // plain colours, seen from both sides
        type.setupRenderState();
        RenderSystem.setShaderColor(light, light, light, 1.0F);
        try {
            for (GhostClientState.Ghost ghost : ghosts) {
                double[] pos = ghost.position(partialTick);
                Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose)
                        .translate((float) (pos[0] - cam.x), (float) (pos[1] - cam.y), (float) (pos[2] - cam.z))
                        .rotate(new Quaternionf(ghost.rotation(partialTick)));
                UUID ship = ghost.vehicleId().get();
                GhostShapes.draw(ship, look, modelView);
                for (ShipPart part : GhostShapes.parts(ship)) {
                    if (GhostShapes.has(part.id())) {
                        GhostShapes.draw(part.id(), look, new Matrix4f(modelView).translate(part.x(), part.y(), part.z())
                                .rotate(new Quaternionf(part.qx(), part.qy(), part.qz(), part.qw())));
                    }
                }
            }
        } finally {
            VertexBuffer.unbind();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            type.clearRenderState();
        }
    }

    private static void drawBoxes(Minecraft mc, List<GhostClientState.Ghost> ghosts, Matrix4f matrix, Vec3 cam,
            float partialTick, int color, boolean shading) {
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.debugQuads());
        for (GhostClientState.Ghost ghost : ghosts) {
            double[] pos = ghost.position(partialTick);
            Vector3d[] corners = ghost.box().corners(pos[0] - cam.x, pos[1] - cam.y, pos[2] - cam.z,
                    ghost.rotation(partialTick));
            for (int f = 0; f < FACES.length; f++) {
                int[] face = FACES[f];
                int rgb = GhostStyle.faceColor(color, f, shading);
                // both windings, so the box is solid from every side whatever the culling of the render type
                for (int i = 0; i < 4; i++) {
                    vertex(consumer, matrix, corners[face[i]], rgb);
                }
                for (int i = 3; i >= 0; i--) {
                    vertex(consumer, matrix, corners[face[i]], rgb);
                }
            }
        }
        buffers.endBatch(RenderType.debugQuads());
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, Vector3d v, int rgb) {
        consumer.addVertex(matrix, (float) v.x, (float) v.y, (float) v.z).setColor(rgb >> 16 & 255, rgb >> 8 & 255,
                rgb & 255, 255);
    }
}
