package io.github.blaublue1303.aeroghosttransit.aal;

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
import org.joml.Vector3d;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.HoldingSubLevel;

import io.github.blaublue1303.aeroghosttransit.Config;
import io.github.blaublue1303.aeroghosttransit.logic.GhostBox;
import io.github.blaublue1303.aeroghosttransit.logic.GhostSendPolicy;
import io.github.blaublue1303.aeroghosttransit.logic.LodPolicy;
import io.github.blaublue1303.aeroghosttransit.logic.ShipPart;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.create_aeronautics_automated_logistics.route.Route;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteId;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteRotation;
import net.sprocketgames.create_aeronautics_automated_logistics.service.SableSubLevelForceLoadService;
import net.sprocketgames.create_aeronautics_automated_logistics.service.ShipMaterializationService.MaterializationResultType;
import net.sprocketgames.create_aeronautics_automated_logistics.service.VehicleRoutePlaybackService;
import net.sprocketgames.create_aeronautics_automated_logistics.vehicle.VehicleController;

/**
 * The level-of-detail logic. Never loads, moves or teleports a ship itself: bringing a ship back is always AAL's own
 * {@code tryMaterializeUnloadedShip}; unloading is Sable's normal chunk unloading. Only airship routes
 * are touched, trains (Simurail) stay as they are.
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
    private static final ShapeScanner SCANNER = new ShapeScanner();
    /** After a ship was unloaded only the real distance counts for this long, so it does not flicker. */
    private static final int LOOKAHEAD_PAUSE_TICKS = 200;
    /** Self test only: counts as one more player at this position. */
    static Vec3 testObserver;
    private static long serverTick;
    /** A ship that Sable has never saved asks for a save; five minutes later the normal autosave has run anyway. */
    private static final int SAVE_AGAIN_TICKS = 6000;
    /** AAL's own waiting times when it brings back a ship. */
    private static final int AAL_WAIT_TICKS = 20;
    private static boolean restoringLongUnloaded;
    private static final RestartResume RESUME = new RestartResume();
    /** Levels to save at the end of this tick, see {@link #neverSaved}. */
    private static final Set<ServerLevel> LEVELS_TO_SAVE = new HashSet<>();

    private TransitController() {
    }

    /** What the status command shows. */
    public enum Phase {
        LOADED, CATCHING, UNLOADED, WAITING_FOR_CHUNK, WAITING_FOR_SPACE, WAITING_FOR_SAVE, BLOCKED, PAUSED, DOCK_STOP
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
        long lastAttached = Long.MIN_VALUE;
        String blockedReason;
        /** When a blocked route is tried again, in {@link #serverTick}. */
        long retryAt = Long.MAX_VALUE;
        long unloadedAt = -LOOKAHEAD_PAUSE_TICKS;
        /** No further world save is asked for this ship before this tick. */
        long nextSaveAt = Long.MIN_VALUE;
        long lastAttempt = -AAL_WAIT_TICKS;
        /** The last tick the ship was seen loaded. */
        long unloadedSince = Long.MIN_VALUE / 2;
        ServerLevel level;
        double nearestDistance = Double.POSITIVE_INFINITY;
        /** Closest distance to any player within the next {@code restoreLookaheadTicks}. */
        double approachDistance = Double.POSITIVE_INFINITY;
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
            return beforeUnloadedTickUnsafe(service, level, new Playback(playback));
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("Aero Ghost Transit: unexpected error, switching the mid-route restore off for this run", e);
            AalCompat.disableAtRuntime(e.toString());
            return false;
        }
    }

    private static boolean beforeUnloadedTickUnsafe(VehicleRoutePlaybackService service, ServerLevel level,
            Playback p) {
        Route route = p.route();
        if (!Playback.isAirship(route)) {
            return false;
        }
        RouteState st = STATES.computeIfAbsent(route.id(), id -> new RouteState());
        st.route = route;
        if (!st.wantMaterialize || st.blockedReason != null) {
            if (serverTick >= st.nextSaveAt && p.isUnloadedTransit()
                    && !LodPolicy.nameMatches(route.name(), Config.EXCLUDED_ROUTES.get())) {
                // early, so that a fast ship does not have to wait for it when a player is near
                saveIfNeverSaved(st, level, route.linkedController().vehicleId());
            }
            return false;
        }
        // AAL handles dock stops itself; paused, queued or already catching playbacks are left alone
        if (p.isPaused() || p.isDockQueueHeld() || p.isRestoring()) {
            return false;
        }
        if (p.isWaiting()) {
            if (p.requiresStationContext()) {
                return false;
            }
        } else if (!p.isUnloadedTransit()) {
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
        Vec3 target = p.restoreCatchPosition();
        BlockPos block = BlockPos.containing(target);
        if (!level.isLoaded(block) || !level.isPositionEntityTicking(block)) {
            st.phase = Phase.WAITING_FOR_CHUNK;
            return false;
        }
        if (!attachedChunksReady(level, vehicleId.get(), target, p.restoreCatchRotation())) {
            st.phase = Phase.WAITING_FOR_CHUNK;
            return false;
        }
        if (otherSubLevelInTheWay(level, container, vehicleId.get(), target, p.restoreCatchRotation())) {
            if (st.phase != Phase.WAITING_FOR_SPACE) {
                LOGGER.debug("Aero Ghost Transit: route {} waits, another sub-level is where the ship would appear",
                        route.id().value());
            }
            st.phase = Phase.WAITING_FOR_SPACE;
            return false;
        }

        if (saveIfNeverSaved(st, level, vehicleId)) {
            st.phase = Phase.WAITING_FOR_SAVE;
            return false;
        }
        if (serverTick - st.lastAttempt >= AAL_WAIT_TICKS) {
            st.lastAttempt = serverTick;
            p.clearCooldown();
        }

        MaterializationResults.clearLast();
        String name;
        AttachedShips.beginRestore(container);
        restoringLongUnloaded = serverTick - st.unloadedSince > 2 * AAL_WAIT_TICKS;
        try {
            name = p.tryMaterialize(service, level);
        } catch (RuntimeException e) {
            // a problem with one ship must not stop the others
            block(st, "ERROR");
            p.clearAwaitingMaterialization();
            LOGGER.error("Aero Ghost Transit: Automated Logistics failed to bring back route {} (ship {}). "
                    + "The route keeps running unloaded.", route.id().value(), vehicleId.get(), e);
            return false;
        } finally {
            AttachedShips.endRestore();
            restoringLongUnloaded = false;
        }
        MaterializationResultType type = MaterializationResults.takeLast();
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
            st.retryAt = Long.MAX_VALUE;
            st.phase = Phase.BLOCKED;
            LOGGER.warn("Aero Ghost Transit: route {} (ship {}) was not brought back: Automated Logistics reports {}. "
                    + "Nothing is forced, the route keeps running unloaded.", route.id().value(), vehicleId.get(), type);
        }
        if ("FAILED".equals(name) && st.blockedReason == null && ++st.failedInARow >= MAX_FAILED_ATTEMPTS) {
            block(st, type != null ? type.name() : "FAILED " + MAX_FAILED_ATTEMPTS + "x");
            LOGGER.warn("Aero Ghost Transit: route {} (ship {}) could not be brought back {} times in a row ({}). "
                    + "Nothing is forced, the route keeps running unloaded.", route.id().value(), vehicleId.get(),
                    MAX_FAILED_ATTEMPTS, st.blockedReason);
        }
        boolean sableStillWorking = type == MaterializationResultType.SABLE_HOLDING_BODY_WAITING
                || type == MaterializationResultType.CONTROLLER_REGISTRATION_WAITING;
        if (!sableStillWorking) {
            // our retries must not leave AAL thinking a restore is running (that flag is saved with the playback)
            p.clearAwaitingMaterialization();
        }
        return false;
    }

    private static void block(RouteState st, String reason) {
        st.blockedReason = reason;
        int retry = Config.RETRY_BLOCKED_SECONDS.get();
        st.retryAt = retry == 0 ? Long.MAX_VALUE : serverTick + retry * 20L;
        st.phase = Phase.BLOCKED;
    }

    /**
     * A ship that was unloaded before the first world save since it was built exists only in Sable's memory, without
     * a storage pointer. AAL needs that pointer and throws a NullPointerException without it.
     */
    private static boolean neverSaved(ServerSubLevelContainer container, UUID vehicleId) {
        HoldingSubLevel holding = container.getHoldingChunkMap().getHoldingSubLevel(vehicleId);
        return holding != null && holding.pointer() == null;
    }

    /** Asks for one world save if the ship needs it. @return true if the ship has to wait for that save */
    private static boolean saveIfNeverSaved(RouteState st, ServerLevel level, Optional<UUID> vehicleId) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || vehicleId.isEmpty() || !neverSaved(container, vehicleId.get())) {
            return false;
        }
        if (serverTick >= st.nextSaveAt && !level.noSave()) {
            st.nextSaveAt = serverTick + SAVE_AGAIN_TICKS;
            LEVELS_TO_SAVE.add(level);
        }
        return true;
    }

    /** True while AAL brings back a ship that Sable has finished unloading long ago, see the lifecycle mixin. */
    public static boolean restoringLongUnloadedShip() {
        return restoringLongUnloaded;
    }

    /** The same save as Minecraft's autosave, so ship and world stay consistent on disk. */
    private static void saveLevels() {
        if (LEVELS_TO_SAVE.isEmpty()) {
            return;
        }
        List<ServerLevel> levels = List.copyOf(LEVELS_TO_SAVE);
        LEVELS_TO_SAVE.clear();
        for (ServerLevel level : levels) {
            LOGGER.info("Aero Ghost Transit: saving {} once, because a ship on a route was never saved before",
                    level.dimension().location());
            level.save(null, false, false);
        }
    }

    /** A coupled car that would land in an unloaded chunk makes Sable unload the whole ship again at once. */
    private static boolean attachedChunksReady(ServerLevel level, UUID vehicleId, Vec3 target,
            Optional<RouteRotation> rotation) {
        if (!Config.MOVE_ATTACHED_SHIPS.get()) {
            return true;
        }
        Quaterniond q = rotation.map(RouteRotation::toQuaterniond).orElseGet(Quaterniond::new);
        for (ShipPart part : ShipShapes.get(level.getServer()).parts(vehicleId)) {
            Vector3d at = q.transform(new Vector3d(part.x(), part.y(), part.z()));
            BlockPos pos = BlockPos.containing(target.x + at.x, target.y + at.y, target.z + at.z);
            if (!level.isLoaded(pos) || !level.isPositionEntityTicking(pos)) {
                return false;
            }
        }
        return true;
    }

    /** Whether this sub-level flies an automated route of its own. */
    static boolean isRouteVehicle(UUID vehicleId) {
        for (RouteState st : STATES.values()) {
            if (st.route != null && st.route.linkedController().vehicleId().filter(vehicleId::equals).isPresent()) {
                return true;
            }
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
        Map<RouteId, Object> playbacks = Playback.all();
        SCANNER.tick();
        saveLevels();
        RESUME.tick(server, serverTick);
        Set<RouteId> seen = new HashSet<>();
        if (intervalTick) {
            GHOSTS.beginPass();
        }
        for (Map.Entry<RouteId, Object> entry : List.copyOf(playbacks.entrySet())) {
            Playback p = new Playback(entry.getValue());
            Route route = p.route();
            if (!Playback.isAirship(route)) {
                continue;
            }
            ServerLevel level = server.getLevel(route.dimension());
            if (level == null) {
                continue;
            }
            RouteState st = STATES.get(entry.getKey());
            if (LodPolicy.nameMatches(route.name(), Config.EXCLUDED_ROUTES.get())
                    && (st == null || !st.pendingRelease)) {
                continue;
            }
            if (st == null) {
                st = new RouteState();
                STATES.put(entry.getKey(), st);
            }
            seen.add(entry.getKey());
            st.route = route;
            st.level = level;
            VehicleController controller = p.controller();
            boolean loaded = controller != null && controller.isLoaded(level) && controller.isAssembled();
            st.loaded = loaded;
            if (loaded) {
                st.unloadedSince = serverTick;
                st.blockedReason = null;
                st.failedInARow = 0;
            } else if (st.blockedReason != null && serverTick >= st.retryAt) {
                unblock(st);
            }
            if (st.pendingRelease) {
                handleLeaseRelease(p, st, loaded);
            }
            DriveSignal.update(level, entry.getKey(), loaded && !p.isPaused(),
                    route.linkedController().controllerPos().orElse(null));
            Vec3 pos;
            Optional<RouteRotation> rot;
            if (loaded) {
                pos = controller.position();
                rot = controller.routeRotation();
            } else {
                pos = p.restoreCatchPosition();
                rot = p.restoreCatchRotation();
            }
            Vec3 velocity = velocity(st, pos);
            Optional<UUID> vehicleId = route.linkedController().vehicleId();
            if (!intervalTick) {
                if (!loaded && !st.wantMaterialize && velocity.lengthSqr() > 1.0D) {
                    // more than 20 m/s: half a second until the next regular check is too long
                    updateNearest(level, st, pos, velocity);
                    st.wantMaterialize = wantRestore(st);
                }
                if (Config.GHOST_ENABLED.get() && st.ghostRecipients > 0 && st.sentPosition != null
                        && GhostSendPolicy.sendEarly(st.sentPosition, st.sentVelocity, serverTick - st.sentTick,
                                new double[] {pos.x, pos.y, pos.z}, interval)) {
                    GHOSTS.sendNow(ghost(server, level, entry.getKey(), vehicleId, st, pos, rot, velocity, loaded, interval));
                }
                continue;
            }

            st.position = pos;
            updateNearest(level, st, pos, velocity);

            double d = Config.MATERIALIZE_DISTANCE.get();
            double h = Config.UNLOAD_HYSTERESIS.get();
            st.nearAfterUnload = LodPolicy.nearAfterUnload(st.nearAfterUnload, st.wasLoaded, loaded,
                    st.nearestDistance, d, h);
            if (st.wasLoaded && !loaded) {
                st.unloadedAt = serverTick;
            }
            st.wasLoaded = loaded;
            st.wantMaterialize = !loaded && wantRestore(st);
            st.phase = phase(p, st, loaded);

            if (loaded && vehicleId.isPresent()
                    && (st.lastMeasured == Long.MIN_VALUE || serverTick - st.lastMeasured >= MEASURE_EVERY_TICKS)) {
                st.lastMeasured = serverTick;
                measure(level, vehicleId.get(), controller);
            }

            // at a dock the ship may be joined to the station, which is not a part of it
            if (loaded && vehicleId.isPresent() && !p.isWaiting() && !p.isRestoring()
                    && (st.lastAttached == Long.MIN_VALUE || serverTick - st.lastAttached >= MEASURE_EVERY_TICKS)) {
                st.lastAttached = serverTick;
                measureAttached(level, vehicleId.get(), controller);
            }

            if (Config.GHOST_ENABLED.get()) {
                GHOSTS.offer(ghost(server, level, entry.getKey(), vehicleId, st, pos, rot, velocity, loaded, interval));
            } else {
                st.ghostRecipients = 0;
            }
        }
        if (intervalTick) {
            GHOSTS.endPass(server);
        }
        STATES.entrySet().removeIf(e -> {
            if (seen.contains(e.getKey())) {
                return false;
            }
            // AAL releases its lease when a route completes or fails, but not when it is stopped by hand
            releaseLease(e.getValue(), "aeroghosttransit_route_gone");
            DriveSignal.remove(e.getKey());
            return true;
        });
    }

    private static boolean wantRestore(RouteState st) {
        return LodPolicy.wantRestore(st.nearestDistance, st.approachDistance, st.nearAfterUnload,
                serverTick - st.unloadedAt < LOOKAHEAD_PAUSE_TICKS, Config.MATERIALIZE_DISTANCE.get(),
                Config.UNLOAD_HYSTERESIS.get());
    }

    private static Phase phase(Playback p, RouteState st, boolean loaded) {
        if (p.isPaused()) {
            return Phase.PAUSED;
        }
        if (st.blockedReason != null) {
            return Phase.BLOCKED;
        }
        if (p.isRestoring()) {
            return Phase.CATCHING;
        }
        if (loaded) {
            return Phase.LOADED;
        }
        if (p.isWaiting() && p.requiresStationContext()) {
            return Phase.DOCK_STOP;
        }
        if (st.phase == Phase.WAITING_FOR_CHUNK || st.phase == Phase.WAITING_FOR_SPACE
                || st.phase == Phase.WAITING_FOR_SAVE) {
            return st.wantMaterialize ? st.phase : Phase.UNLOADED;
        }
        return Phase.UNLOADED;
    }

    /**
     * After AAL materialized the ship for us it holds a Sable lease ({@code holdForDockStop}). Once the catch is
     * finished mid-route the lease has to go, or the ship would stay loaded forever. At a real dock stop the lease
     * belongs to AAL and is not touched.
     */
    private static void handleLeaseRelease(Playback p, RouteState st, boolean loaded) {
        if (p.isWaiting() && p.requiresDockLock()) {
            st.pendingRelease = false; // AAL's dock stop owns the lease now
            return;
        }
        long age = serverTick - st.materializedAt;
        boolean release;
        String reason;
        if (p.isRestoring()) {
            release = age > MAX_LEASE_TICKS;
            reason = "aeroghosttransit_catch_timeout";
        } else if (loaded && !p.isUnloadedTransit()) {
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
            releaseLease(st, reason);
        }
    }

    /** Gives back the lease AAL took for a restore of ours, if there is one. */
    private static void releaseLease(RouteState st, String reason) {
        if (!st.pendingRelease || st.level == null) {
            return;
        }
        st.pendingRelease = false;
        SableSubLevelForceLoadService.releaseDockStop(st.level, st.route, reason);
        LOGGER.debug("Aero Ghost Transit: released Sable lease of route {} ({})", st.route.id().value(), reason);
    }

    private static void unblock(RouteState st) {
        st.blockedReason = null;
        st.failedInARow = 0;
        st.retryAt = Long.MAX_VALUE;
        st.phase = Phase.UNLOADED;
    }

    /** {@code /aeroghost retry}: tries all blocked ships again. Returns how many there were. */
    public static int retryBlocked() {
        int count = 0;
        for (RouteState st : STATES.values()) {
            if (st.blockedReason != null) {
                unblock(st);
                count++;
            }
        }
        return count;
    }

    /** Nearest player now, and how close the ship comes to any player if it flies on for a moment. */
    private static void updateNearest(ServerLevel level, RouteState st, Vec3 pos, Vec3 velocity) {
        st.nearestDistance = Double.POSITIVE_INFINITY;
        st.approachDistance = Double.POSITIVE_INFINITY;
        st.nearestName = "-";
        for (ServerPlayer player : level.players()) {
            if (!player.isSpectator()) {
                consider(st, pos, velocity, player.position(), player.getGameProfile().getName());
            }
        }
        if (testObserver != null) {
            consider(st, pos, velocity, testObserver, "self test");
        }
    }

    private static void consider(RouteState st, Vec3 pos, Vec3 velocity, Vec3 player, String name) {
        double distance = player.distanceTo(pos);
        if (distance < st.nearestDistance) {
            st.nearestDistance = distance;
            st.nearestName = name;
        }
        st.approachDistance = Math.min(st.approachDistance, LodPolicy.approachDistance(player.x, player.y, player.z,
                pos.x, pos.y, pos.z, velocity.x, velocity.y, velocity.z, Config.RESTORE_LOOKAHEAD_TICKS.get()));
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
            int resolution = Config.SHAPE_RESOLUTION.get();
            if (resolution > 0 && Config.GHOST_ENABLED.get() && box.isSane()) {
                SCANNER.request(ship, anchor, plot, resolution);
            }
        }
        if (box == null || !box.isSane()) {
            // fallback: world bounds turned back into the ship frame (a bit too big if the ship is rotated)
            BoundingBox3d local = ship.boundingBox().transformInverse(pose, new BoundingBox3d());
            box = new GhostBox(local.minX - anchor.x, local.minY - anchor.y, local.minZ - anchor.z,
                    local.maxX - anchor.x, local.maxY - anchor.y, local.maxZ - anchor.z);
        }
        ShipSizes.get(level.getServer()).put(vehicleId, box);
    }

    /** Remembers coupled cars and other attached bodies: where they sit and what they look like. */
    private static void measureAttached(ServerLevel level, UUID vehicleId, VehicleController controller) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null || !(container.getSubLevel(vehicleId) instanceof ServerSubLevel ship) || ship.isRemoved()) {
            return;
        }
        int resolution = Config.SHAPE_RESOLUTION.get();
        Vec3 anchor = ship.logicalPose().transformPositionInverse(controller.position());
        List<ServerSubLevel> attached = AttachedShips.attached(ship);
        List<ShipPart> parts = AttachedShips.arrangement(ship, anchor, attached);
        ShipShapes.get(level.getServer()).putParts(ship.getUniqueId(), parts);
        for (ServerSubLevel body : attached) {
            if (resolution > 0 && Config.GHOST_ENABLED.get()
                    && parts.stream().anyMatch(part -> part.id().equals(body.getUniqueId()))) {
                BoundingBox3ic plot = body.getPlot().getBoundingBox();
                SCANNER.request(body, AttachedShips.partAnchor(plot), plot, resolution);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------

    public static void onPlayerLogout(ServerPlayer player) {
        GHOSTS.forget(player.getUUID());
    }

    public static void shutdown(MinecraftServer server, String reason) {
        for (Map.Entry<RouteId, RouteState> e : List.copyOf(STATES.entrySet())) {
            DriveSignal.remove(e.getKey());
            try {
                releaseLease(e.getValue(), "aeroghosttransit_off");
            } catch (RuntimeException | LinkageError error) {
                LOGGER.warn("Aero Ghost Transit: could not release the lease of route {}", e.getKey().value(), error);
            }
        }
        SCANNER.clear();
        if (server != null) {
            GHOSTS.removeAll(server);
        }
        STATES.clear();
        LEVELS_TO_SAVE.clear();
        RESUME.clear();
        MaterializationResults.clear();
        LOGGER.debug("Aero Ghost Transit: state cleared ({})", reason);
    }

    public static void serverStopped() {
        STATES.clear();
        LEVELS_TO_SAVE.clear();
        RESUME.clear();
        SCANNER.clear();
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
                    "%s %s | %s | %.0f %.0f %.0f | nearest %s (%s) | sent to %d | restored %dx%s%s",
                    id.value().toString().substring(0, 8),
                    st.route == null ? "" : st.route.name(),
                    state, p.x, p.y, p.z, st.nearestName,
                    Double.isInfinite(st.nearestDistance) ? "-" : String.format(Locale.ROOT, "%.0f m", st.nearestDistance),
                    st.ghostRecipients, st.materializations,
                    st.pendingRelease ? " | lease held" : "",
                    DriveSignal.active(id) ? " | drive signal on" : ""));
        });
        int waiting = AalCompat.active() ? RestartResume.waiting() : 0;
        if (waiting > 0) {
            lines.add(waiting + " more routes wait for their ship since the server start");
        }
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

    /** The ship as it is now for the distant view; remembers what was sent for {@link GhostSendPolicy}. */
    private static GhostBroadcaster.Offer ghost(MinecraftServer server, ServerLevel level, RouteId id,
            Optional<UUID> vehicleId, RouteState st, Vec3 pos, Optional<RouteRotation> rot, Vec3 velocity,
            boolean loaded, int interval) {
        st.sentPosition = new double[] {pos.x, pos.y, pos.z};
        st.sentVelocity = new double[] {velocity.x, velocity.y, velocity.z};
        st.sentTick = serverTick;
        return new GhostBroadcaster.Offer(level, id, vehicleId, pos,
                rot.map(RouteRotation::toQuaterniond).orElse(new Quaterniond()),
                ShipSizes.get(server).box(vehicleId.orElse(null)), velocity, loaded, interval, st);
    }

    /** Self test only. */
    static RouteState stateForTest(RouteId id) {
        return STATES.get(id);
    }
}
