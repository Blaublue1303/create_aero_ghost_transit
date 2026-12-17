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

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;

import io.github.blaublue1303.aeroghosttransit.net.GhostPayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostRemovePayload;
import io.github.blaublue1303.aeroghosttransit.net.Network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Client test only: FPS (and integrated-server MSPT) for a real moving ship versus the black box, for several ship
 * sizes and speeds. The ship goes back and forth sideways in front of the player; the real ship is moved by teleporting
 * its Sable body every tick, the box gets a packet every 10 ticks through the mod's channel and is interpolated on the
 * client, exactly like on a server.
 */
final class FpsBench {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int WARMUP_TICKS = 60;
    private static final int SAMPLES = 10;
    private static final double AMPLITUDE = 40.0D;
    private static final UUID GHOST = UUID.nameUUIDFromBytes("aeroghost-fpsbench".getBytes());

    record Size(String name, int length, int height, int width) {
    }

    static final Size[] SIZES = {
            new Size("S", 24, 5, 5), new Size("M", 64, 9, 7), new Size("L", 128, 11, 9), new Size("XL", 256, 13, 11)};
    /** Blocks per tick (x20 = blocks per second). */
    static final double[] SPEEDS = {0.0D, 0.5D, 2.0D};

    // ---- state shared with the server thread ----
    private static volatile ServerSubLevel ship;
    private static volatile Vector3d shipBase;
    private static volatile Vector3d boxCenter;
    private static volatile double speed;
    private static volatile boolean moveShip;
    private static volatile boolean sendBox;
    private static volatile int blocks;
    private static volatile String serverError;
    private static volatile Size boxSize;
    private static volatile UUID playerId;
    private static long serverTicks;

    // ---- client side ----
    private enum Step { BUILD, WAIT_BUILD, SHIP_RUN, REMOVE_SHIP, BOX_RUN, NEXT_SIZE, DONE }

    private static Step step = Step.BUILD;
    private static int sizeIndex;
    private static int speedIndex;
    private static int ticks;
    private static final List<Integer> fps = new ArrayList<>();
    private static final List<String> lines = new ArrayList<>();
    private static boolean registered;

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
            playerId = mc.player.getUUID();
            lines.add("size | blocks | speed (blocks/s) | FPS real ship | FPS black box | server MSPT real ship | server MSPT box");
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
                    speedIndex = 0;
                    startRun(true);
                    next(Step.SHIP_RUN);
                }
            }
            case SHIP_RUN -> {
                if (sample(mc)) {
                    results[speedIndex][0] = average();
                    results[speedIndex][1] = mspt(server);
                    if (speedIndex == 1) {
                        Screenshot.grab(mc.gameDirectory, "fps-" + size.name() + "-ship.png", mc.getMainRenderTarget(), m -> {
                        });
                    }
                    if (++speedIndex < SPEEDS.length) {
                        startRun(true);
                        next(Step.SHIP_RUN);
                    } else {
                        moveShip = false;
                        server.execute(FpsBench::removeShip);
                        next(Step.REMOVE_SHIP);
                    }
                }
            }
            case REMOVE_SHIP -> {
                if (ship == null && ticks > 40) {
                    speedIndex = 0;
                    boxSize = size;
                    startRun(false);
                    next(Step.BOX_RUN);
                }
            }
            case BOX_RUN -> {
                if (sample(mc)) {
                    results[speedIndex][2] = average();
                    results[speedIndex][3] = mspt(server);
                    if (speedIndex == 1) {
                        Screenshot.grab(mc.gameDirectory, "fps-" + size.name() + "-box.png", mc.getMainRenderTarget(), m -> {
                        });
                    }
                    if (++speedIndex < SPEEDS.length) {
                        startRun(false);
                        next(Step.BOX_RUN);
                    } else {
                        sendBox = false;
                        server.execute(() -> {
                            ServerPlayer p = server.getPlayerList().getPlayer(playerId);
                            if (p != null) {
                                Network.send(p, new GhostRemovePayload(GHOST));
                            }
                        });
                        for (int i = 0; i < SPEEDS.length; i++) {
                            String line = String.format(Locale.ROOT, "%s %dx%dx%d | %d | %.0f | %.1f | %.1f | %.2f | %.2f",
                                    size.name(), size.length(), size.height(), size.width(), blocks, SPEEDS[i] * 20,
                                    results[i][0], results[i][2], results[i][1], results[i][3]);
                            lines.add(line);
                            LOGGER.info("[fpsbench] {}", line);
                        }
                        next(Step.NEXT_SIZE);
                    }
                }
            }
            case NEXT_SIZE -> {
                if (ticks > 20) {
                    if (++sizeIndex < SIZES.length) {
                        next(Step.BUILD);
                    } else {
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

    private static final double[][] results = new double[SPEEDS.length][4];

    private static void startRun(boolean realShip) {
        speed = SPEEDS[speedIndex];
        serverTicks = 0;
        moveShip = realShip;
        sendBox = !realShip;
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

    /** Triangle wave between -AMPLITUDE and +AMPLITUDE, {@code s} blocks travelled. */
    static double offset(double s) {
        double period = 4 * AMPLITUDE;
        double f = ((s % period) + period) % period;
        if (f < AMPLITUDE) {
            return f;
        }
        if (f < 3 * AMPLITUDE) {
            return 2 * AMPLITUDE - f;
        }
        return f - 4 * AMPLITUDE;
    }

    // ---- server thread ----

    private static void build(IntegratedServer server, Size size) {
        try {
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            ServerLevel level = player.serverLevel();
            int distance = 40 + (int) (size.length() * 0.5);
            BlockPos origin = player.blockPosition().offset(-size.length() / 2, 3, distance);
            FpsShip.Built built = FpsShip.build(level, origin, size.length(), size.height(), size.width());
            ship = built.ship();
            shipBase = new Vector3d(built.ship().logicalPose().position());
            boxCenter = new Vector3d(origin.getX() + size.length() / 2.0, origin.getY() + size.height() / 2.0,
                    origin.getZ() + size.width() / 2.0);
            blocks = built.blocks();
        } catch (Exception | LinkageError e) {
            serverError = String.valueOf(e);
        }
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

    private static void serverTick(net.minecraft.server.MinecraftServer server) {
        try {
            serverTicks++;
            double dx = offset(serverTicks * speed);
            ServerSubLevel s = ship;
            if (moveShip && s != null && !s.isRemoved()) {
                var pipeline = SubLevelPhysicsSystem.require(s.getLevel()).getPipeline();
                pipeline.resetVelocity(s);
                pipeline.teleport(s, new Vector3d(shipBase).add(dx, 0, 0), new Quaterniond());
            }
            Size size = boxSize;
            if (sendBox && size != null && serverTicks % 10 == 0) {
                ServerPlayer p = server.getPlayerList().getPlayer(playerId);
                if (p != null) {
                    Vector3d c = boxCenter;
                    Network.send(p, new GhostPayload(GHOST, Optional.empty(), c.x + dx, c.y, c.z, 0, 0, 0, 1,
                            -size.length() / 2.0F, -size.height() / 2.0F, -size.width() / 2.0F, size.length() / 2.0F,
                            size.height() / 2.0F, size.width() / 2.0F, (float) speed, 10));
                }
            }
        } catch (Exception | LinkageError e) {
            serverError = String.valueOf(e);
        }
    }
}
