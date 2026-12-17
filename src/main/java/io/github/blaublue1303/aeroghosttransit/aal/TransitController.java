package io.github.blaublue1303.aeroghosttransit.aal;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.joml.Quaterniond;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;

import io.github.blaublue1303.aeroghosttransit.Config;
import io.github.blaublue1303.aeroghosttransit.logic.GhostBox;
import io.github.blaublue1303.aeroghosttransit.logic.GhostSendPolicy;
import io.github.blaublue1303.aeroghosttransit.logic.LodPolicy;
import io.github.blaublue1303.aeroghosttransit.mixin.ActivePlaybackAccessor;
import io.github.blaublue1303.aeroghosttransit.mixin.PlaybackServiceAccessor;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.create_aeronautics_automated_logistics.route.Route;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteId;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteRotation;
import net.sprocketgames.create_aeronautics_automated_logistics.route.TransportMode;
import net.sprocketgames.create_aeronautics_automated_logistics.service.AutomatedLogisticsServices;
import net.sprocketgames.create_aeronautics_automated_logistics.service.SableSubLevelForceLoadService;
import net.sprocketgames.create_aeronautics_automated_logistics.service.ShipMaterializationService.MaterializationResultType;
import net.sprocketgames.create_aeronautics_automated_logistics.service.VehicleRoutePlaybackService;
import net.sprocketgames.create_aeronautics_automated_logistics.vehicle.VehicleController;

/**
 * The level-of-detail logic. Never loads, moves or teleports a ship itself: bringing a ship back is always AAL's own
 * {@code tryMaterializeUnloadedShip}; unloading is Sable's normal chunk unloading. Only airship routes
 * ({@link TransportMode#AIRSHIP}) are touched, {@code TRAIN} (Simurail) stays as it is.
 */
public final class TransitController {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Ships that we brought back keep AAL's Sable lease at most this long if the catch never finishes. */
    private static final int MAX_LEASE_TICKS = 1200;
    /** If the ship is unloaded again during the catch, we drop our lease after this many ticks. */
    private static final int LOST_CATCH_TICKS = 200;
    /** Ship size is measured again at most this often while the ship is loaded. */
    private static final int MEASURE_EVERY_TICKS = 600;
    /** Failed (not pending) restores in a row after which a route is left alone until its ship is loaded again. */
    static final int MAX_FAILED_ATTEMPTS = 5;

    private static final Map<RouteId, RouteState> STATES = new HashMap<>();
    private static final GhostBroadcaster GHOSTS = new GhostBroadcaster();
    /** Ticks the box velocity is averaged over. */
    static final int VELOCITY_TICKS = 4;
    /** Faster than this (blocks per tick) is a jump, not movement. */
    private static final double MAX_GHOST_SPEED = 40.0D;
    private static Method tryMaterialize;
    private static boolean tryMaterializeLooked;
    private static long serverTick;

    private TransitController() {
    }

    /** What the status command shows. */
    public enum Phase {
        LOADED, CATCHING, UNLOADED, WAITING_FOR_CHUNK, WAITING_FOR_SPACE, BLOCKED, PAUSED, DOCK_STOP
    }

    static final class RouteState {
        Route route;
        Phase phase = Phase.UNLOADED;
        boolean loaded;
        boolean wasLoaded;
        boolean nearAfterUnload;
        boolean wantMaterialize;
        boolean pendingRelease;
        long materializedAt;
        long lastMeasured = Long.MIN_VALUE;
        String blockedReason;
        double nearestDistance = Double.POSITIVE_INFINITY;
        String nearestName = "-";
        Vec3 position = Vec3.ZERO;
        /** Positions of the last {@link #VELOCITY_TICKS} ticks, for the velocity sent with the box. */
        final Vec3[] history = new Vec3[VELOCITY_TICKS];
        int historyCount;
        double[] sentPosition;
        double[] sentVelocity;
        long sentTick;
        int materializations;
        int failedInARow;
        int ghostRecipients;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Called from the mixin, inside AAL's tick of one playback whose ship is not loaded.
    // ------------------------------------------------------------------------------------------------------------

    /**
     * @return true if AAL has just materialized the ship; AAL's unloaded tick is then skipped for this tick (it would
     *         otherwise cancel the restore catch that AAL started)
     */
    public static boolean beforeUnloadedTick(VehicleRoutePlaybackService service, ServerLevel level, Object playback) {
        if (!Config.ENABLED.get() || !AalCompat.active()) {
            return false;
        }
        try {
            return beforeUnloadedTickUnsafe(service, level, (ActivePlaybackAccessor) playback);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("Aero Ghost Transit: unexpected error, switching the mid-route restore off for this run", e);
            AalCompat.disableAtRuntime(e.toString());
            return false;
        }
    }

    private static boolean beforeUnloadedTickUnsafe(VehicleRoutePlaybackService service, ServerLevel level,
            ActivePlaybackAccessor p) throws RuntimeException {
        Route route = p.aeroghost$route();
        if (route.transportMode() != TransportMode.AIRSHIP) {
            return false;
        }
        RouteState st = STATES.computeIfAbsent(route.id(), id -> new RouteState());
        st.route = route;
        if (!st.wantMaterialize || st.blockedReason != null) {
            return false;
        }
        // AAL handles dock stops itself; paused, queued or already catching playbacks are left alone
        if (p.aeroghost$isPaused() || p.aeroghost$isDockQueueHeld() || p.aeroghost$isRestoring()) {
            return false;
        }
        if (p.aeroghost$isWaiting()) {
            if (p.aeroghost$requiresStationContext()) {
                return false;
            }
        } else if (!p.aeroghost$isUnloadedTransit()) {
            return false;
        }
        Optional<UUID> vehicleId = route.linkedController().vehicleId();
        if (vehicleId.isEmpty()) {
            return false;
        }
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return false;
        }
        SubLevel live = container.getSubLevel(vehicleId.get());
        if (live != null && !live.isRemoved()) {
            // the ship is live already: never create a second one
            return false;
        }
        Vec3 target = p.aeroghost$restoreCatchPosition();
        BlockPos block = BlockPos.containing(target);
        if (!level.isLoaded(block) || !level.isPositionEntityTicking(block)) {
            st.phase = Phase.WAITING_FOR_CHUNK;
            return false;
        }
        if (otherSubLevelInTheWay(level, container, vehicleId.get(), target, p.aeroghost$restoreCatchRotation())) {
            if (st.phase != Phase.WAITING_FOR_SPACE) {
                LOGGER.debug("Aero Ghost Transit: route {} waits, another sub-level is where the ship would appear",
                        route.id().value());
            }
            st.phase = Phase.WAITING_FOR_SPACE;
            return false;
        }

        Method method = tryMaterializeMethod();
        Object outcome;
        MaterializationResults.clearLast();
        try {
            outcome = method.invoke(service, level, p, false);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("tryMaterializeUnloadedShip failed", e);
        }
        MaterializationResultType type = MaterializationResults.takeLast();
        String name = outcome instanceof Enum<?> e ? e.name() : String.valueOf(outcome);
        if ("MATERIALIZED".equals(name)) {
            st.pendingRelease = true;
            st.materializedAt = serverTick;
            st.materializations++;
            st.failedInARow = 0;
            st.phase = Phase.CATCHING;
            LOGGER.debug("Aero Ghost Transit: route {} restored mid-route at {} for player {}", route.id().value(),
                    target, st.nearestName);
            return true;
        }
        if (type == MaterializationResultType.CONTROLLER_REGISTRATION_WAITING) {
            // AAL already took its Sable lease for this attempt, so we have to give it back later
            st.pendingRelease = true;
            st.materializedAt = serverTick;
        }
        if (type == MaterializationResultType.STORED_BODY_AMBIGUOUS || type == MaterializationResultType.STORED_BODY_CORRUPT) {
            st.blockedReason = type.name();
            st.phase = Phase.BLOCKED;
            LOGGER.warn("Aero Ghost Transit: route {} (ship {}) was not brought back: Automated Logistics reports {}. "
                    + "Nothing is forced, the route keeps running unloaded.", route.id().value(), vehicleId.get(), type);
        }
        if ("FAILED".equals(name) && st.blockedReason == null && ++st.failedInARow >= MAX_FAILED_ATTEMPTS) {
            st.blockedReason = type != null ? type.name() : "FAILED " + MAX_FAILED_ATTEMPTS + "x";
            st.phase = Phase.BLOCKED;
            LOGGER.warn("Aero Ghost Transit: route {} (ship {}) could not be brought back {} times in a row ({}). "
                    + "Nothing is forced, the route keeps running unloaded.", route.id().value(), vehicleId.get(),
                    MAX_FAILED_ATTEMPTS, st.blockedReason);
        }
        boolean sableStillWorking = type == MaterializationResultType.SABLE_HOLDING_BODY_WAITING
                || type == MaterializationResultType.CONTROLLER_REGISTRATION_WAITING;
        if (!sableStillWorking) {
            // our retries must not leave AAL thinking a restore is running (that flag is saved with the playback)
            p.aeroghost$awaitingMaterialization(false);
        }
        return false;
    }

    private static boolean otherSubLevelInTheWay(ServerLevel level, ServerSubLevelContainer container, UUID vehicleId,
            Vec3 target, Optional<RouteRotation> rotation) {
        GhostBox box = ShipSizes.get(level.getServer()).box(vehicleId);
        double[] b = box.worldBounds(target.x, target.y, target.z, rotation.map(RouteRotation::toQuaterniond).orElse(null));
        BoundingBox3d query = new BoundingBox3d(b[0], b[1], b[2], b[3], b[4], b[5]);
        for (SubLevel other : container.queryIntersecting(query)) {
            if (other != null && !other.isRemoved() && !vehicleId.equals(other.getUniqueId())) {
                return true;
            }
        }
        return false;
    }

    static Method tryMaterializeMethod() {
        if (!tryMaterializeLooked) {
            tryMaterializeLooked = true;
            try {
                Class<?> playback = Class.forName(
                        "net.sprocketgames.create_aeronautics_automated_logistics.service.VehicleRoutePlaybackService$ActivePlayback");
                Method m = VehicleRoutePlaybackService.class.getDeclaredMethod("tryMaterializeUnloadedShip",
                        ServerLevel.class, playback, boolean.class);
                m.setAccessible(true);
                tryMaterialize = m;
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOGGER.error("Aero Ghost Transit: tryMaterializeUnloadedShip not usable", e);
                tryMaterialize = null;
            }
        }
        return tryMaterialize;
    }

    static boolean serviceAccessorApplied() {
        return ((Object) AutomatedLogisticsServices.PLAYBACK) instanceof PlaybackServiceAccessor;
    }

    // ------------------------------------------------------------------------------------------------------------
    // Server tick (after AAL's own tick).
    // ------------------------------------------------------------------------------------------------------------

    public static void tick(MinecraftServer server) {
        serverTick++;
        if (!Config.ENABLED.get() || !AalCompat.active()) {
            if (!STATES.isEmpty()) {
                shutdown(server, "disabled");
            }
            return;
        }
        try {
            tickUnsafe(server);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("Aero Ghost Transit: unexpected error, switching off for this run", e);
            AalCompat.disableAtRuntime(e.toString());
            shutdown(server, "error");
        }
    }

    private static void tickUnsafe(MinecraftServer server) {
        int interval = Config.UPDATE_INTERVAL_TICKS.get();
        boolean intervalTick = serverTick % interval == 0;
        Map<RouteId, Object> playbacks = ((PlaybackServiceAccessor) (Object) AutomatedLogisticsServices.PLAYBACK)
                .aeroghost$activePlaybacks();
        Set<RouteId> seen = new HashSet<>();
        if (intervalTick) {
            GHOSTS.beginPass();
        }
        for (Map.Entry<RouteId, Object> entry : List.copyOf(playbacks.entrySet())) {
            ActivePlaybackAccessor p = (ActivePlaybackAccessor) entry.getValue();
            Route route = p.aeroghost$route();
            if (route.transportMode() != TransportMode.AIRSHIP) {
                continue;
            }
            ServerLevel level = server.getLevel(route.dimension());
            if (level == null) {
                continue;
            }
            seen.add(entry.getKey());
            RouteState st = STATES.computeIfAbsent(entry.getKey(), id -> new RouteState());
            st.route = route;
            VehicleController controller = p.aeroghost$controller();
            boolean loaded = controller != null && controller.isLoaded(level) && controller.isAssembled();
            st.loaded = loaded;
            if (loaded) {
                st.blockedReason = null;
                st.failedInARow = 0;
            }
            if (st.pendingRelease) {
                handleLeaseRelease(level, p, st, loaded);
            }
            DriveSignal.update(level, entry.getKey(), loaded && !p.aeroghost$isPaused(),
                    route.linkedController().controllerPos().orElse(null));
            Vec3 pos;
            Optional<RouteRotation> rot;
            if (loaded) {
                pos = controller.position();
                rot = controller.routeRotation();
            } else {
                pos = p.aeroghost$restoreCatchPosition();
                rot = p.aeroghost$restoreCatchRotation();
            }
            Vec3 velocity = velocity(st, pos);
            Optional<UUID> vehicleId = route.linkedController().vehicleId();
            if (!intervalTick) {
                if (Config.GHOST_ENABLED.get() && st.ghostRecipients > 0 && st.sentPosition != null
                        && GhostSendPolicy.sendEarly(st.sentPosition, st.sentVelocity, serverTick - st.sentTick,
                                new double[] {pos.x, pos.y, pos.z}, interval)) {
                    sendGhost(server, level, entry.getKey(), vehicleId, st, pos, rot, velocity, loaded, interval);
                }
                continue;
            }

            st.position = pos;
            ServerPlayer nearest = nearestPlayer(level, pos);
            st.nearestDistance = nearest == null ? Double.POSITIVE_INFINITY : Math.sqrt(nearest.distanceToSqr(pos));
            st.nearestName = nearest == null ? "-" : nearest.getGameProfile().getName();

            double d = Config.MATERIALIZE_DISTANCE.get();
            double h = Config.UNLOAD_HYSTERESIS.get();
            st.nearAfterUnload = LodPolicy.nearAfterUnload(st.nearAfterUnload, st.wasLoaded, loaded,
                    st.nearestDistance, d, h);
            st.wasLoaded = loaded;
            st.wantMaterialize = !loaded && st.nearestDistance < LodPolicy.materializeLimit(d, h, st.nearAfterUnload);
            st.phase = phase(p, st, loaded);

            if (loaded && vehicleId.isPresent()
                    && (st.lastMeasured == Long.MIN_VALUE || serverTick - st.lastMeasured >= MEASURE_EVERY_TICKS)) {
                st.lastMeasured = serverTick;
                measure(level, vehicleId.get(), controller);
            }

            if (Config.GHOST_ENABLED.get()) {
                sendGhost(server, level, entry.getKey(), vehicleId, st, pos, rot, velocity, loaded, interval);
            } else {
                st.ghostRecipients = 0;
            }
        }
        if (intervalTick) {
            GHOSTS.endPass(server);
        }
        // playbacks that ended: AAL released its own leases ("playback_completed" / "playback_failed")
        STATES.keySet().removeIf(id -> {
            if (seen.contains(id)) {
                return false;
            }
            DriveSignal.remove(id);
            return true;
        });
    }

    private static Phase phase(ActivePlaybackAccessor p, RouteState st, boolean loaded) {
        if (p.aeroghost$isPaused()) {
            return Phase.PAUSED;
        }
        if (st.blockedReason != null) {
            return Phase.BLOCKED;
        }
        if (p.aeroghost$isRestoring()) {
            return Phase.CATCHING;
        }
        if (loaded) {
            return Phase.LOADED;
        }
        if (p.aeroghost$isWaiting() && p.aeroghost$requiresStationContext()) {
            return Phase.DOCK_STOP;
        }
        if (st.phase == Phase.WAITING_FOR_CHUNK || st.phase == Phase.WAITING_FOR_SPACE) {
            return st.wantMaterialize ? st.phase : Phase.UNLOADED;
        }
        return Phase.UNLOADED;
    }

    /**
     * After AAL materialized the ship for us it holds a Sable lease ({@code holdForDockStop}). Once the catch is
     * finished mid-route the lease has to go, or the ship would stay loaded forever. At a real dock stop the lease
     * belongs to AAL and is not touched.
     */
    private static void handleLeaseRelease(ServerLevel level, ActivePlaybackAccessor p, RouteState st, boolean loaded) {
        if (p.aeroghost$isWaiting() && p.aeroghost$requiresDockLock()) {
            st.pendingRelease = false; // AAL's dock stop owns the lease now
            return;
        }
        long age = serverTick - st.materializedAt;
        boolean release;
        String reason;
        if (p.aeroghost$isRestoring()) {
            release = age > MAX_LEASE_TICKS;
            reason = "aeroghosttransit_catch_timeout";
        } else if (loaded && !p.aeroghost$isUnloadedTransit()) {
            release = true;
            reason = "aeroghosttransit_catch_finished";
        } else if (!loaded) {
            release = age > LOST_CATCH_TICKS;
            reason = "aeroghosttransit_catch_lost";
        } else {
            release = age > MAX_LEASE_TICKS;
            reason = "aeroghosttransit_catch_timeout";
        }
        if (release) {
            SableSubLevelForceLoadService.releaseDockStop(level, st.route, reason);
            st.pendingRelease = false;
            LOGGER.debug("Aero Ghost Transit: released Sable lease of route {} ({})", st.route.id().value(), reason);
        }
    }

    private static ServerPlayer nearestPlayer(ServerLevel level, Vec3 pos) {
        ServerPlayer best = null;
        double bestSq = Double.MAX_VALUE;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) {
                continue;
            }
            double sq = player.distanceToSqr(pos);
            if (sq < bestSq) {
                bestSq = sq;
                best = player;
            }
        }
        return best;
    }

    /** Remembers the ship size as a box around the controller, in the ship's own frame. */
    private static void measure(ServerLevel level, UUID vehicleId, VehicleController controller) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(vehicleId) instanceof ServerSubLevel ship) || ship.isRemoved()) {
            return;
        }
        Pose3dc pose = ship.logicalPose();
        Vec3 anchor = pose.transformPositionInverse(controller.position());
        GhostBox box = null;
        BoundingBox3ic plot = ship.getPlot() == null ? null : ship.getPlot().getBoundingBox();
        if (plot != null && plot.contains(new org.joml.Vector3d(anchor.x, anchor.y, anchor.z))) {
            box = new GhostBox(plot.minX() - anchor.x, plot.minY() - anchor.y, plot.minZ() - anchor.z,
                    plot.maxX() + 1 - anchor.x, plot.maxY() + 1 - anchor.y, plot.maxZ() + 1 - anchor.z);
        }
        if (box == null || !box.isSane()) {
            // fallback: world bounds turned back into the ship frame (a bit too big if the ship is rotated)
            BoundingBox3d local = ship.boundingBox().transformInverse(pose, new BoundingBox3d());
            box = new GhostBox(local.minX - anchor.x, local.minY - anchor.y, local.minZ - anchor.z,
                    local.maxX - anchor.x, local.maxY - anchor.y, local.maxZ - anchor.z);
        }
        ShipSizes.get(level.getServer()).put(vehicleId, box);
    }

    // ------------------------------------------------------------------------------------------------------------

    public static void onPlayerLogout(ServerPlayer player) {
        GHOSTS.forget(player.getUUID());
    }

    public static void shutdown(MinecraftServer server, String reason) {
        for (RouteId id : List.copyOf(STATES.keySet())) {
            DriveSignal.remove(id);
        }
        if (server != null) {
            GHOSTS.removeAll(server);
        }
        STATES.clear();
        MaterializationResults.clear();
        LOGGER.debug("Aero Ghost Transit: state cleared ({})", reason);
    }

    public static void serverStopped() {
        STATES.clear();
        GHOSTS.clear();
        DriveSignal.clear();
        MaterializationResults.clear();
        serverTick = 0;
    }

    /** Lines for {@code /aeroghost status}. */
    public static List<String> statusLines() {
        List<String> lines = new ArrayList<>();
        STATES.forEach((id, st) -> {
            Vec3 p = st.position;
            String state = st.phase == Phase.BLOCKED && st.blockedReason != null
                    ? "BLOCKED (" + st.blockedReason + ")" : st.phase.name();
            lines.add(String.format(Locale.ROOT,
                    "%s %s | %s | %.0f %.0f %.0f | nearest %s (%s) | box to %d | restored %dx%s%s",
                    id.value().toString().substring(0, 8),
                    st.route == null ? "" : st.route.name(),
                    state, p.x, p.y, p.z, st.nearestName,
                    Double.isInfinite(st.nearestDistance) ? "-" : String.format(Locale.ROOT, "%.0f m", st.nearestDistance),
                    st.ghostRecipients, st.materializations,
                    st.pendingRelease ? " | lease held" : "",
                    DriveSignal.active(id) ? " | drive signal on" : ""));
        });
        return lines;
    }

    /** Velocity in blocks per tick, averaged over the last few ticks; a jump (ship loaded or unloaded) counts as 0. */
    private static Vec3 velocity(RouteState st, Vec3 pos) {
        int n = Math.min(st.historyCount, VELOCITY_TICKS);
        Vec3 oldest = n == 0 ? null : st.history[(st.historyCount - n) % VELOCITY_TICKS];
        st.history[st.historyCount % VELOCITY_TICKS] = pos;
        st.historyCount++;
        if (oldest == null) {
            return Vec3.ZERO;
        }
        Vec3 v = pos.subtract(oldest).scale(1.0D / n);
        if (v.lengthSqr() > MAX_GHOST_SPEED * MAX_GHOST_SPEED) {
            st.history[0] = pos;
            st.historyCount = 1;
            return Vec3.ZERO;
        }
        return v;
    }

    private static void sendGhost(MinecraftServer server, ServerLevel level, RouteId id, Optional<UUID> vehicleId,
            RouteState st, Vec3 pos, Optional<RouteRotation> rot, Vec3 velocity, boolean loaded, int interval) {
        GhostBox box = ShipSizes.get(server).box(vehicleId.orElse(null));
        st.ghostRecipients = GHOSTS.offer(level, id, vehicleId, pos,
                rot.map(RouteRotation::toQuaterniond).orElse(new Quaterniond()), box, velocity, loaded, interval);
        st.sentPosition = new double[] {pos.x, pos.y, pos.z};
        st.sentVelocity = new double[] {velocity.x, velocity.y, velocity.z};
        st.sentTick = serverTick;
    }

}
