package io.github.blaublue1303.aeroghosttransit.client;

import org.joml.Matrix4f;
import org.joml.Vector3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws every known box as a plain black cuboid. No collision, no shadow, no block entities, no lighting: one draw
 * call with 6 faces per ship.
 */
public final class GhostRenderer {
    private static final int[][] FACES = {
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
        if (mc.level == null || GhostClientState.ghosts().isEmpty()) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.debugQuads());
        boolean drawn = false;
        pose.pushPose();
        Matrix4f matrix = pose.last().pose();
        for (GhostClientState.Ghost ghost : GhostClientState.ghosts()) {
            if (ghost.vehicleId().isPresent() && SableClientView.realShipVisible(mc.level, ghost.vehicleId().get())) {
                continue;
            }
            double[] pos = ghost.position(partialTick);
            Vector3d[] corners = ghost.box().corners(pos[0] - cam.x, pos[1] - cam.y, pos[2] - cam.z,
                    ghost.rotation(partialTick));
            for (int[] face : FACES) {
                // both windings, so the box is solid from every side whatever the culling of the render type
                for (int i = 0; i < 4; i++) {
                    vertex(consumer, matrix, corners[face[i]]);
                }
                for (int i = 3; i >= 0; i--) {
                    vertex(consumer, matrix, corners[face[i]]);
                }
            }
            drawn = true;
        }
        pose.popPose();
        if (drawn) {
            buffers.endBatch(RenderType.debugQuads());
        }
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, Vector3d v) {
        consumer.addVertex(matrix, (float) v.x, (float) v.y, (float) v.z).setColor(0, 0, 0, 255);
    }
}
