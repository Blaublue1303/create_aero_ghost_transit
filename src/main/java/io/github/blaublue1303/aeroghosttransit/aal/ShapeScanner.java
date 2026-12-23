package io.github.blaublue1303.aeroghosttransit.aal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;

import io.github.blaublue1303.aeroghosttransit.logic.ShapeGrid;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;

/**
 * Reads the blocks of loaded ships into a coarse {@link ShapeGrid}, a few chunk sections per tick, so that a huge ship
 * never causes a lag spike. Only reads, never changes a block.
 */
final class ShapeScanner {
    /** 16x16x16 sections with blocks per server tick. */
    private static final int SECTIONS_PER_TICK = 6;

    private final ArrayDeque<Job> queue = new ArrayDeque<>();

    private record Section(LevelChunk chunk, LevelChunkSection data, int y) {
    }

    private static final class Job {
        final ServerSubLevel ship;
        final int minX;
        final int minY;
        final int minZ;
        final int maxX;
        final int maxY;
        final int maxZ;
        final float originX;
        final float originY;
        final float originZ;
        final ShapeGrid.Builder grid;
        final List<Section> sections = new ArrayList<>();
        int next;

        Job(ServerSubLevel ship, Vec3 anchor, BoundingBox3ic b, int resolution) {
            this.ship = ship;
            minX = b.minX();
            minY = b.minY();
            minZ = b.minZ();
            maxX = b.maxX();
            maxY = b.maxY();
            maxZ = b.maxZ();
            originX = (float) (minX - anchor.x);
            originY = (float) (minY - anchor.y);
            originZ = (float) (minZ - anchor.z);
            int sx = maxX - minX + 1;
            int sy = maxY - minY + 1;
            int sz = maxZ - minZ + 1;
            grid = new ShapeGrid.Builder(sx, sy, sz, ShapeGrid.cellSize(Math.max(sx, Math.max(sy, sz)), resolution));
            for (PlotChunkHolder holder : ship.getPlot().getLoadedChunks()) {
                LevelChunk chunk = holder.getChunk();
                if (chunk == null) {
                    continue;
                }
                LevelChunkSection[] all = chunk.getSections();
                for (int i = 0; i < all.length; i++) {
                    if (!all[i].hasOnlyAir()) {
                        sections.add(new Section(chunk, all[i], chunk.getSectionYFromSectionIndex(i) << 4));
                    }
                }
            }
        }

        void scan(ServerLevel level, Section s) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            int bx = s.chunk.getPos().getMinBlockX();
            int bz = s.chunk.getPos().getMinBlockZ();
            for (int y = Math.max(minY, s.y); y <= Math.min(maxY, s.y + 15); y++) {
                for (int z = Math.max(minZ, bz); z <= Math.min(maxZ, bz + 15); z++) {
                    for (int x = Math.max(minX, bx); x <= Math.min(maxX, bx + 15); x++) {
                        BlockState state = s.data.getBlockState(x & 15, y & 15, z & 15);
                        if (!state.isAir()) {
                            grid.add(x - minX, y - minY, z - minZ, color(level, state, pos.set(x, y, z)));
                        }
                    }
                }
            }
        }
    }

    private static byte color(ServerLevel level, BlockState state, BlockPos pos) {
        MapColor color;
        try {
            color = state.getMapColor(level, pos);
        } catch (RuntimeException e) {
            // blocks of other mods may expect a block entity here
            color = MapColor.NONE;
        }
        return color == MapColor.NONE || color.id >= ShapeGrid.GLASS ? ShapeGrid.GLASS : (byte) color.id;
    }

    /** @param anchor the controller block in the ship's own block space, the centre of the ship frame we use */
    void request(ServerSubLevel ship, Vec3 anchor, BoundingBox3ic bounds, int resolution) {
        for (Job job : queue) {
            if (job.ship == ship) {
                return;
            }
        }
        queue.add(new Job(ship, anchor, bounds, resolution));
    }

    void tick() {
        int budget = SECTIONS_PER_TICK;
        while (budget > 0 && !queue.isEmpty()) {
            Job job = queue.peek();
            if (job.ship.isRemoved()) {
                queue.poll();
                continue;
            }
            ServerLevel level = job.ship.getLevel();
            while (budget > 0 && job.next < job.sections.size()) {
                job.scan(level, job.sections.get(job.next++));
                budget--;
            }
            if (job.next >= job.sections.size()) {
                queue.poll();
                ShapeGrid shape = job.grid.build(job.originX, job.originY, job.originZ);
                if (!shape.empty()) {
                    ShipShapes.get(level.getServer()).put(job.ship.getUniqueId(), shape);
                }
            }
        }
    }

    void clear() {
        queue.clear();
    }
}
