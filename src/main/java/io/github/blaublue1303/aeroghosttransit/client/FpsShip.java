package io.github.blaublue1303.aeroghosttransit.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;

import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Client test only: builds a big hollow train-like hull (64 x 9 x 7, glass windows, lamps) and assembles it into a
 * real Sable sub-level, like a ship of Create Aeronautics, to compare FPS with the black box.
 */
final class FpsShip {
    static final int LENGTH = 64;
    static final int WIDTH = 9;
    static final int HEIGHT = 7;
    static volatile int blocks;
    static volatile String error;

    private FpsShip() {
    }

    static void build(IntegratedServer server, UUID playerId, int offsetX, int offsetZ) {
        server.execute(() -> {
            try {
                ServerPlayer player = server.getPlayerList().getPlayer(playerId);
                ServerLevel level = player.serverLevel();
                BlockPos origin = player.blockPosition().offset(offsetX, 1, offsetZ);
                List<BlockPos> placed = new ArrayList<>();
                for (int x = 0; x < LENGTH; x++) {
                    for (int y = 0; y < HEIGHT; y++) {
                        for (int z = 0; z < WIDTH; z++) {
                            boolean shell = x == 0 || x == LENGTH - 1 || y == 0 || y == HEIGHT - 1 || z == 0
                                    || z == WIDTH - 1;
                            if (!shell) {
                                continue;
                            }
                            BlockState state;
                            if ((z == 0 || z == WIDTH - 1) && (y == 3 || y == 4) && x % 4 != 0) {
                                state = Blocks.GLASS.defaultBlockState();
                            } else if (y == HEIGHT - 1 && x % 8 == 4 && z == WIDTH / 2) {
                                state = Blocks.SEA_LANTERN.defaultBlockState();
                            } else if (y == 0) {
                                state = Blocks.IRON_BLOCK.defaultBlockState();
                            } else {
                                state = (x + y) % 2 == 0 ? Blocks.WHITE_CONCRETE.defaultBlockState()
                                        : Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState();
                            }
                            BlockPos pos = origin.offset(x, y, z);
                            level.setBlockAndUpdate(pos, state);
                            placed.add(pos);
                        }
                    }
                }
                // a few seats inside, so there are block entities / extra models like on a real train
                for (int x = 2; x < LENGTH - 2; x += 3) {
                    BlockPos seat = origin.offset(x, 1, 2);
                    level.setBlockAndUpdate(seat, Blocks.OAK_STAIRS.defaultBlockState());
                    placed.add(seat);
                }
                SubLevelAssemblyHelper.assembleBlocks(level, origin, placed,
                        new BoundingBox3i(origin, origin.offset(LENGTH - 1, HEIGHT - 1, WIDTH - 1)));
                blocks = placed.size();
            } catch (Exception | LinkageError e) {
                error = String.valueOf(e);
            }
        });
    }
}
