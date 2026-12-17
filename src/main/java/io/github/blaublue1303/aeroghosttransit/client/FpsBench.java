package io.github.blaublue1303.aeroghosttransit.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;

import io.github.blaublue1303.aeroghosttransit.logic.GhostMotion;
import io.github.blaublue1303.aeroghosttransit.logic.GhostSendPolicy;
import io.github.blaublue1303.aeroghosttransit.net.GhostPayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostRemovePayload;
import io.github.blaublue1303.aeroghosttransit.net.Network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Client test only: a ship that bounces back and forth between two magnet walls, real ship versus black box.
 *
 * <p>Real ship: a Sable sub-level with a powered Redstone Magnet (Create Simulated) in both end walls, moving between
 * two powered magnet walls. It is moved by the physics engine only (velocity, never teleported while running): a
 * drive keeps the cruise speed in the middle, near the ends it coasts and the magnets push it back. If the magnets
 * cannot turn it in time (they are weak against a heavy, fast ship), a "buffer" reverses the velocity 2 blocks before
 * the wall; the result says how many turns the magnets did alone. Height and rotation are held (no gravity, no
 * spinning), like a maglev on its track.
 *
 * <p>Black box: the exact path the real ship took is replayed on the server and sent like the mod does (every 10
 * ticks plus an extra update when the ship does not move as the client expects). The client measures how far the
 * drawn box is from the real position, for the new drawing (ahead along the velocity) and, from the same packets, for
 * the plain smoothing of 0.1.0.
 */
final class FpsBench {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int WARMUP_TICKS = 60;
    private static final int SAMPLES = 10;
    /** Ship centre moves between -AMPLITUDE and +AMPLITUDE. */
    private static final double AMPLITUDE = 100.0D;
    /** Space between the ship's end at full amplitude and the magnet wall. */
    private static final double GAP = 4.0D;
    /** The last blocks before the end the ship coasts (no drive), the magnets work there. */
    private static final double COAST = 24.0D;
    private static final int INTERVAL = 10;
    private static final UUID GHOST = UUID.nameUUIDFromBytes("aeroghost-fpsbench".getBytes());

    record Size(String name, int length, int height, int width) {
    }

    static final Size[] SIZES = {
            new Size("S", 24, 5, 5), new Size("M", 64, 9, 7), new Size("L", 128, 11, 9), new Size("XL", 256, 13, 11)};
    /** Blocks per tick: 1 = 20 m/s, 6 = 120 m/s (Daniel's maglev). */
    static final double[] SPEEDS = {1.0D, 6.0D};

    // ---- state shared with the server thread ----
    private enum ServerMode { IDLE, HOLD, CALIBRATE, DRIVE, REPLAY }

    private static volatile ServerMode mode = ServerMode.IDLE;
    private static volatile ServerSubLevel ship;
    private static volatile Vector3d shipBase;
    private static volatile Vector3d boxCenter;
    private static volatile double speed;
    private static volatile int blocks;
    private static volatile boolean magnetsPlaced;
    private static volatile String serverError;
    private static volatile Size boxSize;
    private static volatile UUID playerId;
    /** Blocks per tick per unit of Sable velocity (measured). */
    private static volatile double unit = Double.NaN;
    private static volatile boolean velocityApiOk;
    /** Displacement of the ship (blocks along x) per tick of the current or last drive, per speed. */
    private static final List<List<Double>> PATHS = new ArrayList<>();
    private static volatile int runTick;
    private static volatile int driveIndex;
    private static volatile double truthNow;
    private static volatile int truthTick;
    private static int calibrateTick;
    private static double calibrateX1;
    private static int dir;
    private static boolean assisted;
    private static int magnetTurns;
    private static int bufferTurns;
    private static double minCoastSpeed;
    private static double topSpeed;
    private static double[] sentPos;
    private static double[] sentVel;
    private static int sentAt;
    private static int packets;
    private static final List<BlockPos> WALL = new ArrayList<>();

    // ---- client side ----
    private enum Step { BUILD, WAIT_BUILD, CALIBRATE, SHIP_RUN, REMOVE_SHIP, BOX_RUN, NEXT_SIZE, DONE }

    private static Step step = Step.BUILD;
    private static int sizeIndex;
    private static int speedIndex;
    private static int ticks;
    private static final List<Integer> fps = new ArrayList<>();
    private static final List<String> lines = new ArrayList<>();
    private static boolean registered;
    private static final GhostMotion OLD = new GhostMotion(false);
    private static double errorSum;
    private static double errorMax;
    private static double oldErrorSum;
    private static double oldErrorMax;
    private static int errorSamples;
    /** Per speed: fps ship, fps box, mspt ship, mspt box, avg err, max err, old avg, old max, packets/s, magnet turns,
     *  buffer turns, top speed, min coast speed. */
    private static final double[][] results = new double[SPEEDS.length][13];

    private FpsBench() {
    }

    static List<String> lines() {
        return lines;
    }

    /** @return true when all runs are done */
    static boolean tick(Minecraft mc) {
        if (!registered) {
            registered = true;
            NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> serverTick(e.getServer()));
            GhostClientState.testListener = p -> {
                if (p.playbackId().equals(GHOST)) {
                    OLD.update(p.x(), p.y(), p.z(), p.vx(), p.vy(), p.vz(), p.intervalTicks());
                }
            };
            playerId = mc.player.getUUID();
            lines.add("Bouncing between magnet walls, ship centre moves " + (int) (2 * AMPLITUDE) + " blocks");
            lines.add("size | blocks | speed m/s | top speed m/s | turns by magnets / by buffer | slowest m/s near end"
                    + " | FPS real ship | FPS box | MSPT real ship | MSPT box | box off (avg/max blocks)"
                    + " | box off with 0.1.0 smoothing (avg/max) | box packets/s");
        }
        if (serverError != null) {
            throw new IllegalStateException("server side: " + serverError);
        }
        if (step == Step.DONE) {
            return true;
        }
        mc.player.setYRot(0.0F);
        mc.player.setXRot(0.0F);
        ticks++;
        OLD.tick();
        IntegratedServer server = mc.getSingleplayerServer();
        Size size = SIZES[sizeIndex];
        switch (step) {
            case BUILD -> {
                blocks = 0;
                server.execute(() -> build(server, size));
                next(Step.WAIT_BUILD);
            }
            case WAIT_BUILD -> {
                if (blocks > 0 && ticks > 40) {
                    server.execute(() -> {
                        calibrateTick = 0;
                        mode = ServerMode.CALIBRATE;
                    });
                    next(Step.CALIBRATE);
                }
            }
            case CALIBRATE -> {
                if (mode == ServerMode.HOLD && ticks > 5) {
                    speedIndex = 0;
                    startDrive(server);
                    next(Step.SHIP_RUN);
                }
            }
            case SHIP_RUN -> {
                if (sample(mc)) {
                    double[] r = results[speedIndex];
                    r[0] = average();
                    r[2] = mspt(server);
                    r[9] = magnetTurns;
                    r[10] = bufferTurns;
                    r[11] = topSpeed * 20;
                    r[12] = minCoastSpeed == Double.MAX_VALUE ? Double.NaN : minCoastSpeed * 20;
                    if (speedIndex == SPEEDS.length - 1) {
                        Screenshot.grab(mc.gameDirectory, "bounce-" + size.name() + "-ship.png",
                                mc.getMainRenderTarget(), m -> {
                                });
                    }
                    if (++speedIndex < SPEEDS.length) {
                        startDrive(server);
                        next(Step.SHIP_RUN);
                    } else {
                        server.execute(() -> {
                            mode = ServerMode.IDLE;
                            removeShip();
                        });
                        next(Step.REMOVE_SHIP);
                    }
                }
            }
            case REMOVE_SHIP -> {
                if (ship == null && ticks > 40) {
                    speedIndex = 0;
                    boxSize = size;
                    startReplay(server);
                    next(Step.BOX_RUN);
                }
            }
            case BOX_RUN -> {
                measureBox();
                if (sample(mc)) {
                    double[] r = results[speedIndex];
                    r[1] = average();
                    r[3] = mspt(server);
                    r[4] = errorSum / Math.max(1, errorSamples);
                    r[5] = errorMax;
                    r[6] = oldErrorSum / Math.max(1, errorSamples);
                    r[7] = oldErrorMax;
                    r[8] = packets * 20.0D / Math.max(1, runTick);
                    if (speedIndex == SPEEDS.length - 1) {
                        Screenshot.grab(mc.gameDirectory, "bounce-" + size.name() + "-box.png",
                                mc.getMainRenderTarget(), m -> {
                                });
                    }
                    if (++speedIndex < SPEEDS.length) {
                        startReplay(server);
                        next(Step.BOX_RUN);
                    } else {
                        server.execute(() -> {
                            mode = ServerMode.IDLE;
                            ServerPlayer p = server.getPlayerList().getPlayer(playerId);
                            if (p != null) {
                                Network.send(p, new GhostRemovePayload(GHOST));
                            }
                            clearWalls(p == null ? null : p.serverLevel());
                        });
                        report(size);
                        next(Step.NEXT_SIZE);
                    }
                }
            }
            case NEXT_SIZE -> {
                if (ticks > 20) {
                    if (++sizeIndex < SIZES.length) {
                        next(Step.BUILD);
                    } else {
                        lines.add(String.format(Locale.ROOT, "magnets placed: %s, Sable velocity unit: %.4f blocks/tick,"
                                + " velocity read from Sable: %s", magnetsPlaced, unit, velocityApiOk));
                        next(Step.DONE);
                    }
                }
            }
            case DONE -> {
                return true;
            }
        }
        return false;
    }

    private static void report(Size size) {
        for (int i = 0; i < SPEEDS.length; i++) {
            double[] r = results[i];
            String line = String.format(Locale.ROOT,
                    "%s %dx%dx%d | %d | %.0f | %.0f | %.0f / %.0f | %.0f | %.1f | %.1f | %.2f | %.2f | %.1f / %.1f"
                            + " | %.1f / %.1f | %.1f",
                    size.name(), size.length(), size.height(), size.width(), blocks, SPEEDS[i] * 20, r[11], r[9],
                    r[10], r[12], r[0], r[1], r[2], r[3], r[4], r[5], r[6], r[7], r[8]);
            lines.add(line);
            LOGGER.info("[fpsbench] {}", line);
        }
    }

    private static void startDrive(IntegratedServer server) {
        double s = SPEEDS[speedIndex];
        int index = speedIndex;
        server.execute(() -> {
            speed = s;
            while (PATHS.size() <= index) {
                PATHS.add(new ArrayList<>());
            }
            PATHS.get(index).clear();
            driveIndex = index;
            runTick = 0;
            dir = 1;
            assisted = false;
            magnetTurns = 0;
            bufferTurns = 0;
            minCoastSpeed = Double.MAX_VALUE;
            topSpeed = 0;
            mode = ServerMode.DRIVE;
        });
    }

    private static void startReplay(IntegratedServer server) {
        int index = speedIndex;
        errorSum = 0;
        errorMax = 0;
        oldErrorSum = 0;
        oldErrorMax = 0;
        errorSamples = 0;
        server.execute(() -> {
            speed = SPEEDS[index];
            runTick = 0;
            truthTick = -1;
            sentPos = null;
            packets = 0;
            replayPath = PATHS.get(index);
            mode = ServerMode.REPLAY;
        });
    }

    private static volatile List<Double> replayPath;

    /** Client: how far the drawn box is from where the ship really is (1 tick of slack for client/server timing). */
    private static void measureBox() {
        if (ticks <= WARMUP_TICKS) {
            return;
        }
        GhostClientState.Ghost ghost = GhostClientState.get(GHOST);
        List<Double> path = replayPath;
        int t = truthTick;
        if (ghost == null || path == null || t < 1 || !OLD.hasPose()) {
            return;
        }
        double drawn = ghost.position(0.0F)[0] - boxCenter.x;
        double old = OLD.position(0.0D)[0] - boxCenter.x;
        double err = Double.MAX_VALUE;
        double oldErr = Double.MAX_VALUE;
        for (int k = -1; k <= 1; k++) {
            double truth = at(path, t + k);
            err = Math.min(err, Math.abs(drawn - truth));
            oldErr = Math.min(oldErr, Math.abs(old - truth));
        }
        errorSum += err;
        errorMax = Math.max(errorMax, err);
        oldErrorSum += oldErr;
        oldErrorMax = Math.max(oldErrorMax, oldErr);
        errorSamples++;
    }

    /** Path index that runs back and forth when the replay is longer than the recording. */
    private static double at(List<Double> path, int t) {
        int n = path.size();
        if (n == 0) {
            return 0;
        }
        int period = Math.max(1, 2 * (n - 1));
        int i = Math.floorMod(t, period);
        return path.get(i < n ? i : period - i);
    }

    private static boolean sample(Minecraft mc) {
        if (ticks == 1) {
            fps.clear();
        }
        if (ticks > WARMUP_TICKS && ticks % 20 == 0) {
            fps.add(mc.getFps());
        }
        return fps.size() >= SAMPLES;
    }

    private static double average() {
        return fps.stream().mapToInt(Integer::intValue).average().orElse(0);
    }

    private static double mspt(IntegratedServer server) {
        return server.getAverageTickTimeNanos() / 1_000_000.0D;
    }

    private static void next(Step s) {
        step = s;
        ticks = 0;
    }

    // ---- server thread ----

    private static void build(IntegratedServer server, Size size) {
        try {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            ServerLevel level = player.serverLevel();
            int distance = 40 + (int) (size.length() * 0.5);
            BlockPos origin = player.blockPosition().offset(-size.length() / 2, 3, distance);
            FpsShip.Built built = FpsShip.build(level, origin, size.length(), size.height(), size.width(), true);
            ship = built.ship();
            shipBase = new Vector3d(built.ship().logicalPose().position());
            boxCenter = new Vector3d(origin.getX() + size.length() / 2.0, origin.getY() + size.height() / 2.0,
                    origin.getZ() + size.width() / 2.0);
            magnetsPlaced = FpsShip.magnet(Direction.EAST) != null;
            if (magnetsPlaced) {
                // a 3x3 wall of powered magnets at both ends, facing the ship (same pole against same pole)
                int reach = (int) Math.round(AMPLITUDE + GAP + size.length() / 2.0);
                int cy = origin.getY() + size.height() / 2;
                int cz = origin.getZ() + size.width() / 2;
                int cx = (int) Math.floor(boxCenter.x);
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockPos east = new BlockPos(cx + reach, cy + dy, cz + dz);
                        BlockPos west = new BlockPos(cx - reach - 1, cy + dy, cz + dz);
                        FpsShip.placeMagnet(level, east, Direction.WEST, east.east(), null);
                        FpsShip.placeMagnet(level, west, Direction.EAST, west.west(), null);
                        WALL.add(east);
                        WALL.add(east.east());
                        WALL.add(west);
                        WALL.add(west.west());
                    }
                }
            }
            blocks = built.blocks();
            mode = ServerMode.HOLD;
        } catch (Exception | LinkageError e) {
            serverError = String.valueOf(e);
        }
    }

    private static void clearWalls(ServerLevel level) {
        if (level != null) {
            for (BlockPos pos : WALL) {
                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            }
        }
        WALL.clear();
    }

    private static void removeShip() {
        try {
            ServerSubLevel s = ship;
            if (s != null && !s.isRemoved()) {
                SubLevelContainer.getContainer((ServerLevel) s.getLevel()).removeSubLevel(s, SubLevelRemovalReason.REMOVED);
            }
            ship = null;
        } catch (Exception | LinkageError e) {
            serverError = String.valueOf(e);
        }
    }

    private static void serverTick(MinecraftServer server) {
        try {
            switch (mode) {
                case IDLE -> {
                }
                case HOLD -> hold();
                case CALIBRATE -> calibrate();
                case DRIVE -> drive();
                case REPLAY -> replay(server);
            }
        } catch (Exception | LinkageError e) {
            serverError = String.valueOf(e);
            mode = ServerMode.IDLE;
        }
    }

    private static PhysicsPipeline pipeline(ServerSubLevel s) {
        return SubLevelPhysicsSystem.require(s.getLevel()).getPipeline();
    }

    /** Parked: stays where it was built (setup only, not part of a measurement). */
    private static void hold() {
        ServerSubLevel s = ship;
        if (s != null && !s.isRemoved()) {
            PhysicsPipeline pipeline = pipeline(s);
            pipeline.resetVelocity(s);
            pipeline.teleport(s, shipBase, new Quaterniond());
        }
    }

    /** Measures how many blocks per tick one unit of Sable velocity is. */
    private static void calibrate() {
        ServerSubLevel s = ship;
        if (s == null || s.isRemoved()) {
            return;
        }
        PhysicsPipeline pipeline = pipeline(s);
        double x = s.logicalPose().position().x();
        switch (calibrateTick++) {
            case 0 -> {
                pipeline.resetVelocity(s);
                pipeline.teleport(s, shipBase, new Quaterniond());
            }
            case 1 -> pipeline.addLinearAndAngularVelocity(s, new Vector3d(1, 0, 0), new Vector3d());
            case 2 -> {
                calibrateX1 = x;
                Vector3d v = pipeline.getLinearVelocity(s, new Vector3d());
                velocityApiOk = Math.abs(v.x - 1.0D) < 0.25D;
            }
            case 3 -> {
                double measured = x - calibrateX1;
                unit = measured > 1.0E-4D && measured < 10.0D ? measured : 0.05D;
                LOGGER.info("[fpsbench] Sable velocity unit {} blocks/tick (measured {}), velocity api ok {}", unit,
                        measured, velocityApiOk);
                pipeline.resetVelocity(s);
                pipeline.teleport(s, shipBase, new Quaterniond());
                mode = ServerMode.HOLD;
            }
            default -> mode = ServerMode.HOLD;
        }
    }

    private static double lastD;

    /** One tick of the bounce, physics only. */
    private static void drive() {
        ServerSubLevel s = ship;
        if (s == null || s.isRemoved()) {
            return;
        }
        PhysicsPipeline pipeline = pipeline(s);
        Vector3d p = new Vector3d(s.logicalPose().position());
        double d = p.x - shipBase.x;
        if (runTick == 0) {
            pipeline.resetVelocity(s);
            pipeline.teleport(s, shipBase, new Quaterniond());
            pipeline.addLinearAndAngularVelocity(s, new Vector3d(speed / unit, 0, 0), new Vector3d());
            lastD = 0;
            runTick++;
            PATHS.get(driveIndex).add(0.0D);
            return;
        }
        Vector3d v;
        Vector3d w;
        if (velocityApiOk) {
            v = pipeline.getLinearVelocity(s, new Vector3d());
            w = pipeline.getAngularVelocity(s, new Vector3d());
        } else {
            v = new Vector3d((d - lastD) / unit, 0, 0);
            w = new Vector3d();
        }
        double vx = v.x * unit;
        lastD = d;
        topSpeed = Math.max(topSpeed, Math.abs(vx));
        int newDir = Math.abs(vx) > 0.2D * speed ? (int) Math.signum(vx) : dir;
        if (newDir != dir) {
            if (assisted) {
                bufferTurns++;
            } else {
                magnetTurns++;
            }
            assisted = false;
            dir = newDir;
        }
        double dvx = 0;
        double toWall = AMPLITUDE + GAP - d * dir;
        if (d * dir < AMPLITUDE - COAST) {
            dvx = (dir * speed - vx) / unit;
        } else {
            minCoastSpeed = Math.min(minCoastSpeed, Math.abs(vx));
            if (vx * dir > 0 && toWall - vx * dir < 2.0D) {
                // the magnets did not turn it in time: buffer
                dvx = -2 * v.x;
                assisted = true;
            }
        }
        double dvy = -v.y - (p.y - shipBase.y) * 0.3D / unit;
        double dvz = -v.z - (p.z - shipBase.z) * 0.3D / unit;
        pipeline.addLinearAndAngularVelocity(s, new Vector3d(dvx, dvy, dvz), new Vector3d(w).negate());
        PATHS.get(driveIndex).add(d);
        runTick++;
    }

    /** Replays the recorded path, sending like the mod does. */
    private static void replay(MinecraftServer server) {
        List<Double> path = replayPath;
        Size size = boxSize;
        if (path == null || size == null) {
            return;
        }
        int t = runTick++;
        double d = at(path, t);
        double v = d - at(path, t - 1);
        truthNow = d;
        Vector3d c = boxCenter;
        double[] pos = {c.x + d, c.y, c.z};
        double[] vel = {v, 0, 0};
        boolean send = t % INTERVAL == 0 || sentPos == null
                || GhostSendPolicy.sendEarly(sentPos, sentVel, t - sentAt, pos, INTERVAL);
        if (send) {
            ServerPlayer p = server.getPlayerList().getPlayer(playerId);
            if (p != null) {
                Network.send(p, new GhostPayload(GHOST, Optional.empty(), pos[0], pos[1], pos[2], 0, 0, 0, 1,
                        -size.length() / 2.0F, -size.height() / 2.0F, -size.width() / 2.0F, size.length() / 2.0F,
                        size.height() / 2.0F, size.width() / 2.0F, (float) v, 0, 0, INTERVAL));
                packets++;
            }
            sentPos = pos;
            sentVel = vel;
            sentAt = t;
        }
        truthTick = t;
    }
}
