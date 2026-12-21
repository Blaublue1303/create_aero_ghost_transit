package io.github.blaublue1303.aeroghosttransit.client;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix4f;
import org.joml.Vector3d;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import io.github.blaublue1303.aeroghosttransit.ClientConfig;
import io.github.blaublue1303.aeroghosttransit.logic.GhostStyle;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * Draws every known box as a plain dark cuboid (colour and shading from the client config). No collision, no shadow, no block entities, no lighting: one draw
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
        if (mc.level == null || GhostClientState.ghosts().isEmpty() || !ClientConfig.GHOST_RENDERING.get()) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.debugQuads());
        boolean drawn = false;
        int color = GhostStyle.parseColor(ClientConfig.GHOST_COLOR.get(), GhostStyle.DEFAULT_COLOR);
        boolean shading = ClientConfig.FACE_SHADING.get();
        List<GhostClientState.Ghost> visible = new ArrayList<>();
        for (GhostClientState.Ghost ghost : GhostClientState.ghosts()) {
            if (!ghost.vehicleId().isPresent() || !SableClientView.realShipVisible(mc.level, ghost.vehicleId().get())) {
                visible.add(ghost);
            }
        }
        visible = GhostStyle.nearest(visible, g -> {
            double[] p = g.position(partialTick);
            double dx = p[0] - cam.x, dy = p[1] - cam.y, dz = p[2] - cam.z;
            return dx * dx + dy * dy + dz * dz;
        }, ClientConfig.MAX_VISIBLE_GHOSTS.get());
        pose.pushPose();
        Matrix4f matrix = pose.last().pose();
        for (GhostClientState.Ghost ghost : visible) {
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
            drawn = true;
        }
        pose.popPose();
        if (drawn) {
            buffers.endBatch(RenderType.debugQuads());
        }
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, Vector3d v, int rgb) {
        consumer.addVertex(matrix, (float) v.x, (float) v.y, (float) v.z).setColor(rgb >> 16 & 255, rgb >> 8 & 255,
                rgb & 255, 255);
    }
}
