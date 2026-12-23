package io.github.blaublue1303.aeroghosttransit.aal;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;

import io.github.blaublue1303.aeroghosttransit.logic.ShapeGrid;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.create_aeronautics_automated_logistics.route.PlaybackMode;
import net.sprocketgames.create_aeronautics_automated_logistics.route.Route;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteId;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RoutePoint;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteRotation;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteStatus;
import net.sprocketgames.create_aeronautics_automated_logistics.service.AutomatedLogisticsServices;
import net.sprocketgames.create_aeronautics_automated_logistics.service.PlaybackOperationResult;
import net.sprocketgames.create_aeronautics_automated_logistics.vehicle.SableSubLevelVehicleController;
import net.sprocketgames.create_aeronautics_automated_logistics.vehicle.VehicleController;
import net.sprocketgames.create_aeronautics_automated_logistics.vehicle.VehicleControllerRef;

/**
 * CI self test with a real ship on a real route: Sable assembles a small ship with a transponder, Automated Logistics
 * flies it along x. Only two areas have loaded chunks: A at the start and B in the middle of the route, where an
 * imaginary player stands. Expected: the ship is unloaded between A and B, brought back in B in the middle of the route,
 * flies on as a real ship, its chunk lease is given back, and it is unloaded again after B. Never two ships.
 */
public final class RouteSelfTest {
    private static final String AAL = AalMixinPlugin.AAL_MOD_ID;
    private static final BlockPos ORIGIN = new BlockPos(2000, 120, 2000);
    private static final int ROUTE_LENGTH = 480;
    /** Chunks of area B, relative to the start chunk. */
    private static final int B_FROM = 10;
    private static final int B_TO = 16;
    private static final int LENGTH = 11;
    private static final int WIDTH = 5;

    private enum Step { BUILD, ASSEMBLE, START, FLY }

    private static Step step = Step.BUILD;
    private static int ticks;
    private static List<BlockPos> blocks;
    private static UUID ship;
    private static RouteId routeId;
    private static boolean unloadedBefore;
    private static boolean caught;
    private static boolean flownLoaded;
    private static double restoredAt = Double.NaN;
    private static double maxDeviation;
    private static String lastStart = "";

    private RouteSelfTest() {
    }

    /** One server tick. @return null while running, else the result, starting with FAIL if something is wrong */
    public static String tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        ticks++;
        switch (step) {
            case BUILD -> {
                int cx = ORIGIN.getX() >> 4;
                force(level, cx - 2, cx + 2);
                force(level, cx + B_FROM, cx + B_TO);
                blocks = build(level);
                next(Step.ASSEMBLE);
            }
            case ASSEMBLE -> {
                if (ticks < 20) {
                    return null;
                }
                ServerSubLevel assembled = SubLevelAssemblyHelper.assembleBlocks(level, ORIGIN, blocks,
                        new BoundingBox3i(ORIGIN, ORIGIN.offset(LENGTH - 1, 2, WIDTH - 1)));
                if (assembled == null) {
                    return "FAIL ship not assembled";
                }
                ship = assembled.getUniqueId();
                next(Step.START);
            }
            case START -> {
                if (ticks % 10 != 0) {
                    return null;
                }
                if (start(level)) {
                    next(Step.FLY);
                } else if (ticks > 600) {
                    return "FAIL route not started: " + lastStart;
                }
            }
            case FLY -> {
                return fly(level);
            }
        }
        return null;
    }

    private static void next(Step s) {
        step = s;
        ticks = 0;
    }

    private static void force(ServerLevel level, int fromX, int toX) {
        int cz = ORIGIN.getZ() >> 4;
        for (int x = fromX; x <= toX; x++) {
            for (int z = cz - 2; z <= cz + 2; z++) {
                level.setChunkForced(x, z, true);
                level.getChunk(x, z);
            }
        }
    }

    private static Block block(String path) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(AAL, path)).orElseThrow();
    }

    /** Iron deck with a red wool bow and the transponder on top. */
    private static List<BlockPos> build(ServerLevel level) {
        List<BlockPos> out = new ArrayList<>();
        for (int x = 0; x < LENGTH; x++) {
            for (int z = 0; z < WIDTH; z++) {
                BlockPos pos = ORIGIN.offset(x, 0, z);
                level.setBlockAndUpdate(pos, (x > 7 ? Blocks.RED_WOOL : Blocks.IRON_BLOCK).defaultBlockState());
                out.add(pos);
            }
        }
        BlockPos transponder = ORIGIN.offset(5, 1, 2);
        level.setBlockAndUpdate(transponder, block("ship_transponder").defaultBlockState());
        out.add(transponder);
        return out;
    }

    private static ServerSubLevel live(ServerLevel level) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        return container.getSubLevel(ship) instanceof ServerSubLevel s && !s.isRemoved() ? s : null;
    }

    private static boolean start(ServerLevel level) {
        ServerSubLevel live = live(level);
        if (live == null) {
            lastStart = "ship not live";
            return false;
        }
        BlockPos controllerPos = null;
        BoundingBox3ic b = live.getPlot().getBoundingBox();
        for (BlockPos pos : BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
            if (level.getBlockState(pos).is(block("ship_transponder"))) {
                controllerPos = pos.immutable();
            }
        }
        if (controllerPos == null) {
            lastStart = "transponder not found on the ship";
            return false;
        }
        VehicleControllerRef ref = new VehicleControllerRef(SableSubLevelVehicleController.TYPE, level.dimension(),
                Optional.of(ship), Optional.of(controllerPos));
        Optional<SableSubLevelVehicleController> controller = SableSubLevelVehicleController.resolve(level, ref);
        if (controller.isEmpty()) {
            lastStart = "controller not resolved";
            return false;
        }
        BlockPos station = ORIGIN.offset(0, -10, 0);
        level.setBlockAndUpdate(station, block("airship_station").defaultBlockState());
        Vec3 from = controller.get().position();
        RouteRotation rotation = controller.get().routeRotation().orElse(new RouteRotation(0, 0, 0, 1));
        List<RoutePoint> points = new ArrayList<>();
        for (int d = 0; d <= ROUTE_LENGTH; d += 20) { // 1 block per tick
            points.add(RoutePoint.withRotation(from.add(d, 0, 0), Optional.empty(), rotation, d, level.dimension()));
        }
        routeId = new RouteId(UUID.randomUUID());
        Route route = new Route(routeId, "Self test", level.dimension(), points, ref, PlaybackMode.ONE_WAY,
                RouteStatus.RECORDED);
        PlaybackOperationResult<RouteId> result = AutomatedLogisticsServices.PLAYBACK.startPlayback(level, station, route);
        if (result.failure().isPresent()) {
            lastStart = "AAL says " + result.failure().get();
            return false;
        }
        TransitController.testObserver = from.add((B_FROM + B_TO) * 8, 0, 0);
        return true;
    }

    private static String fly(ServerLevel level) {
        TransitController.RouteState st = TransitController.stateForTest(routeId);
        Object raw = Playback.all().get(routeId);
        if (st == null || raw == null) {
            return ticks < 5 ? null : fail("route ended early", st);
        }
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        int ships = 0;
        for (ServerSubLevel s : container.getAllSubLevels()) {
            ships += s.isRemoved() ? 0 : 1;
        }
        if (ships > 1) {
            return fail(ships + " ships at the same time", st);
        }
        Playback p = new Playback(raw);
        if (!st.loaded && st.materializations == 0) {
            unloadedBefore = true;
        }
        caught |= p.isRestoring() && st.materializations > 0;
        if (st.materializations > 0 && Double.isNaN(restoredAt)) {
            restoredAt = p.restoreCatchPosition().x - ORIGIN.getX();
        }
        if (st.materializations > 0 && st.loaded && !p.isRestoring()) {
            flownLoaded = true;
            VehicleController controller = p.controller();
            maxDeviation = Math.max(maxDeviation, controller.position().distanceTo(p.restoreCatchPosition()));
        }
        boolean unloadedAgain = flownLoaded && !st.loaded && live(level) == null;
        if (ticks % 40 == 0) {
            System.out.println("[aeroghosttransit route test] tick " + ticks + " " + TransitController.statusLines());
        }
        if (unloadedAgain) {
            ShapeGrid shape = ShipShapes.get(level.getServer()).shape(ship);
            if (!unloadedBefore) {
                return fail("ship was never unloaded before the restore", st);
            }
            if (st.pendingRelease) {
                return fail("chunk lease still held", st);
            }
            if (st.materializations != 1) {
                return fail("restored " + st.materializations + " times", st);
            }
            if (maxDeviation > 8.0D) {
                return fail("ship was off the route", st);
            }
            if (shape == null || shape.nx() * shape.cell() < LENGTH || shape.quads(true).size() < 6) {
                return fail("no usable ship shape: " + (shape == null ? null : shape.nx() + "x" + shape.ny() + "x"
                        + shape.nz()), st);
            }
            return "real route ok: " + describe(st) + ", shape " + shape.nx() + "x" + shape.ny() + "x" + shape.nz()
                    + " cells, " + shape.quads(true).size() + " quads, " + shape.pack().length + " bytes";
        }
        return ticks > 1600 ? fail("timeout", st) : null;
    }

    private static String fail(String what, TransitController.RouteState st) {
        return "FAIL real route: " + what + " (" + describe(st) + ")";
    }

    private static String describe(TransitController.RouteState st) {
        return String.format(Locale.ROOT, "tick %d, phase %s, unloaded first %s, restored %s at %.0f of %d blocks, "
                + "flown loaded %s, off the route by at most %.1f blocks, lease held %s, blocked %s", ticks,
                st == null ? "-" : st.phase, unloadedBefore, caught, restoredAt, ROUTE_LENGTH, flownLoaded, maxDeviation,
                st == null ? "-" : st.pendingRelease, st == null ? "-" : st.blockedReason);
    }
}
