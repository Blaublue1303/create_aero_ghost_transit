package io.github.blaublue1303.aeroghosttransit.client;

import java.util.ArrayList;
import java.util.List;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Client test only: builds a hollow train-like hull (glass windows, lamps, seats) and assembles it into a real Sable
 * sub-level, like a ship of Create Aeronautics. Runs on the server thread.
 */
final class FpsShip {
    private FpsShip() {
    }

    record Built(ServerSubLevel ship, int blocks) {
    }

    /** Redstone Magnet of Create Simulated (comes with Create Aeronautics), or null if not installed. */
    static BlockState magnet(Direction facing) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("simulated", "redstone_magnet"))
                .map(Block::defaultBlockState)
                .filter(state -> state.hasProperty(BlockStateProperties.FACING))
                .map(state -> state.setValue(BlockStateProperties.FACING, facing))
                .orElse(null);
    }

    /**
     * @param magnets put a powered Redstone Magnet into both end walls (facing outwards, a redstone block behind it)
     */
    static Built build(ServerLevel level, BlockPos origin, int length, int height, int width, boolean magnets) {
        List<BlockPos> placed = new ArrayList<>();
        for (int x = 0; x < length; x++) {
            for (int y = 0; y < height; y++) {
                for (int z = 0; z < width; z++) {
                    boolean shell = x == 0 || x == length - 1 || y == 0 || y == height - 1 || z == 0 || z == width - 1;
                    if (!shell) {
                        continue;
                    }
                    BlockState state;
                    if ((z == 0 || z == width - 1) && (y == height / 2 || y == height / 2 + 1) && x % 4 != 0) {
                        state = Blocks.GLASS.defaultBlockState();
                    } else if (y == height - 1 && x % 8 == 4 && z == width / 2) {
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
        for (int x = 2; x < length - 2; x += 3) {
            BlockPos seat = origin.offset(x, 1, 2);
            level.setBlockAndUpdate(seat, Blocks.OAK_STAIRS.defaultBlockState());
            placed.add(seat);
        }
        if (magnets && magnet(Direction.EAST) != null) {
            int y = height / 2;
            int z = width / 2;
            placeMagnet(level, origin.offset(0, y, z), Direction.WEST, origin.offset(1, y, z), placed);
            placeMagnet(level, origin.offset(length - 1, y, z), Direction.EAST, origin.offset(length - 2, y, z), placed);
        }
        ServerSubLevel ship = SubLevelAssemblyHelper.assembleBlocks(level, origin, placed,
                new BoundingBox3i(origin, origin.offset(length - 1, height - 1, width - 1)));
        return new Built(ship, placed.size());
    }

    static void placeMagnet(ServerLevel level, BlockPos pos, Direction facing, BlockPos power, List<BlockPos> placed) {
        level.setBlockAndUpdate(pos, magnet(facing));
        level.setBlockAndUpdate(power, Blocks.REDSTONE_BLOCK.defaultBlockState());
        if (placed != null) {
            if (!placed.contains(pos)) {
                placed.add(pos);
            }
            if (!placed.contains(power)) {
                placed.add(power);
            }
        }
    }

}
