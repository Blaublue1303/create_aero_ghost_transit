package io.github.blaublue1303.aeroghosttransit.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;

import io.github.blaublue1303.aeroghosttransit.net.GhostPayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostRemovePayload;
import io.github.blaublue1303.aeroghosttransit.net.Network;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * CI client test (system property {@code aeroghosttransit.clientselftest=true}): starts the real client, creates a flat
 * world, lets the integrated server send a box packet through the mod's network channel, checks that the pixel in
 * the middle of the screen is black, takes a screenshot, removes the box again and checks that it is gone.
 * Result in {@code aeroghosttransit-clienttest.txt}.
 */
public final class ClientSelfTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final boolean ENABLED = Boolean.getBoolean("aeroghosttransit.clientselftest");
    private static final List<String> RESULTS = new ArrayList<>();
    private static final UUID PLAYBACK = UUID.nameUUIDFromBytes("aeroghost-clienttest".getBytes(StandardCharsets.UTF_8));

    private enum Phase { WAIT_TITLE, LOADING, SEND, WAIT_BOX, SHOT, REMOVE, WAIT_GONE, FPS_EMPTY, FPS_BOX, BUILD_SHIP, FPS_SHIP, DONE }

    private static Phase phase = Phase.WAIT_TITLE;
    private static int ticks;
    private static int total;

    private ClientSelfTest() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        total++;
        try {
            if (total > 20 * 60 * 8 && phase != Phase.DONE) {
                fail("timeout in phase " + phase);
                finish(mc);
                return;
            }
            step(mc);
        } catch (Exception | LinkageError e) {
            LOGGER.error("[clienttest] error in phase {}", phase, e);
            fail("exception in phase " + phase + ": " + e);
            finish(mc);
        }
    }

    private static void step(Minecraft mc) {
        switch (phase) {
            case WAIT_TITLE -> {
                boolean menu = mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen;
                if (menu && mc.getOverlay() == null && ticks > 20) {
                    pass("client started");
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    String name = "aeroghost-clienttest-" + System.currentTimeMillis();
                    LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL,
                            true, new GameRules(), WorldDataConfiguration.DEFAULT);
                    mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(0L, false, false),
                            access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                    .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                            mc.screen);
                    next(Phase.LOADING);
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.screen == null && mc.getSingleplayerServer() != null && ticks > 100) {
                    mc.options.hideGui = true;
                    mc.player.setYRot(0.0F); // looking south (+z)
                    mc.player.setXRot(0.0F);
                    mc.player.getAbilities().flying = true;
                    next(Phase.SEND);
                }
            }
            case SEND -> {
                if (ticks < 20) {
                    return;
                }
                Vec3 eye = mc.player.getEyePosition();
                UUID playerId = mc.player.getUUID();
                // send from the server thread, through the registered channel, like the real broadcaster
                mc.getSingleplayerServer().execute(() -> {
                    ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(playerId);
                    if (player != null) {
                        Network.send(player, new GhostPayload(PLAYBACK, Optional.of(UUID.randomUUID()), eye.x,
                                eye.y, eye.z + 30, 0, 0, 0, 1, -2.5F, -2.5F, -10, 2.5F, 2.5F, 10, 0, 10));
                    }
                });
                next(Phase.WAIT_BOX);
            }
            case WAIT_BOX -> {
                if (GhostClientState.ghosts().isEmpty() || ticks < 10) {
                    return;
                }
                pass("box packet arrived on the client (" + GhostClientState.ghosts().size() + ")");
                next(Phase.SHOT);
            }
            case SHOT -> {
                if (ticks < 3) {
                    return;
                }
                int center = centerPixel(mc);
                check(isBlack(center), "middle of the screen is black with the box (" + Integer.toHexString(center) + ")");
                Screenshot.grab(mc.gameDirectory, "aeroghost-box.png", mc.getMainRenderTarget(), message -> {
                });
                pass("screenshot screenshots/aeroghost-box.png");
                next(Phase.REMOVE);
            }
            case REMOVE -> {
                UUID playerId = mc.player.getUUID();
                mc.getSingleplayerServer().execute(() -> {
                    ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(playerId);
                    if (player != null) {
                        Network.send(player, new GhostRemovePayload(PLAYBACK));
                    }
                });
                next(Phase.WAIT_GONE);
            }
            case WAIT_GONE -> {
                if (!GhostClientState.ghosts().isEmpty() || ticks < 5) {
                    return;
                }
                int center = centerPixel(mc);
                check(!isBlack(center), "box gone after the remove packet (" + Integer.toHexString(center) + ")");
                Screenshot.grab(mc.gameDirectory, "aeroghost-removed.png", mc.getMainRenderTarget(), message -> {
                });
                mc.options.framerateLimit().set(260);
                mc.options.enableVsync().set(false);
                mc.options.renderDistance().set(12);
                fps.clear();
                next(Phase.FPS_EMPTY);
            }
            case FPS_EMPTY -> {
                if (measure(mc)) {
                    fpsEmpty = average();
                    sendShipBox(mc, true);
                    next(Phase.FPS_BOX);
                }
            }
            case FPS_BOX -> {
                if (ticks < 5) {
                    return;
                }
                if (measure(mc)) {
                    fpsBox = average();
                    Screenshot.grab(mc.gameDirectory, "aeroghost-fps-box.png", mc.getMainRenderTarget(), message -> {
                    });
                    sendShipBox(mc, false);
                    FpsShip.build(mc.getSingleplayerServer(), mc.player.getUUID(), SHIP_X, SHIP_Z);
                    next(Phase.BUILD_SHIP);
                }
            }
            case BUILD_SHIP -> {
                if (FpsShip.error != null) {
                    fail("could not build the test ship: " + FpsShip.error);
                    finish(mc);
                } else if (FpsShip.blocks > 0 && ticks > 100) {
                    pass("test ship built as a real Sable sub-level (" + FpsShip.blocks + " blocks)");
                    next(Phase.FPS_SHIP);
                }
            }
            case FPS_SHIP -> {
                if (measure(mc)) {
                    fpsShip = average();
                    Screenshot.grab(mc.gameDirectory, "aeroghost-fps-ship.png", mc.getMainRenderTarget(), message -> {
                    });
                    String text = String.format(java.util.Locale.ROOT,
                            "FPS (average of %d seconds, software rendering): nothing %.1f | black box %.1f | real ship %.1f",
                            SAMPLES, fpsEmpty, fpsBox, fpsShip);
                    RESULTS.add("INFO " + text);
                    LOGGER.info("[clienttest] {}", text);
                    check(fpsEmpty > 0 && fpsBox > 0 && fpsShip > 0, "FPS measured");
                    finish(mc);
                }
            }
            case DONE -> {
            }
        }
    }

    private static final int SAMPLES = 15;
    private static final int SHIP_X = -32;
    private static final int SHIP_Z = 50;
    private static final List<Integer> fps = new ArrayList<>();
    private static double fpsEmpty;
    private static double fpsBox;
    private static double fpsShip;

    /** Samples Minecraft's FPS counter once a second after 3 seconds of warm-up; true when done. */
    private static boolean measure(Minecraft mc) {
        mc.player.setYRot(0.0F);
        mc.player.setXRot(0.0F);
        if (ticks == 1) {
            fps.clear();
        }
        if (ticks > 60 && ticks % 20 == 0) {
            fps.add(mc.getFps());
        }
        return fps.size() >= SAMPLES;
    }

    private static double average() {
        return fps.stream().mapToInt(Integer::intValue).average().orElse(0);
    }

    /** A box of the same size and place as the test ship, through the real channel. */
    private static void sendShipBox(Minecraft mc, boolean show) {
        UUID playerId = mc.player.getUUID();
        mc.getSingleplayerServer().execute(() -> {
            ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(playerId);
            if (player == null) {
                return;
            }
            if (show) {
                double x = player.getBlockX() + SHIP_X + FpsShip.LENGTH / 2.0;
                double y = player.getBlockY() + FpsShip.HEIGHT / 2.0;
                double z = player.getBlockZ() + SHIP_Z + FpsShip.WIDTH / 2.0;
                Network.send(player, new GhostPayload(PLAYBACK, Optional.empty(), x, y, z, 0, 0, 0, 1,
                        -FpsShip.LENGTH / 2.0F, -FpsShip.HEIGHT / 2.0F, -FpsShip.WIDTH / 2.0F, FpsShip.LENGTH / 2.0F,
                        FpsShip.HEIGHT / 2.0F, FpsShip.WIDTH / 2.0F, 0, 10));
            } else {
                Network.send(player, new GhostRemovePayload(PLAYBACK));
            }
        });
    }

    private static int centerPixel(Minecraft mc) {
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            return image.getPixelRGBA(image.getWidth() / 2, image.getHeight() / 2);
        }
    }

    private static boolean isBlack(int abgr) {
        int r = abgr & 255;
        int g = abgr >> 8 & 255;
        int b = abgr >> 16 & 255;
        return r < 24 && g < 24 && b < 24;
    }

    private static void next(Phase p) {
        LOGGER.info("[clienttest] {} -> {} after {} ticks", phase, p, ticks);
        phase = p;
        ticks = 0;
    }

    private static void pass(String text) {
        RESULTS.add("PASS " + text);
        LOGGER.info("[clienttest] PASS {}", text);
    }

    private static void fail(String text) {
        RESULTS.add("FAIL " + text);
        LOGGER.error("[clienttest] FAIL {}", text);
    }

    private static void check(boolean ok, String text) {
        if (ok) {
            pass(text);
        } else {
            fail(text);
        }
    }

    private static void finish(Minecraft mc) {
        if (phase == Phase.DONE) {
            return;
        }
        phase = Phase.DONE;
        boolean failed = RESULTS.stream().anyMatch(r -> r.startsWith("FAIL"));
        RESULTS.add(failed ? "RESULT FAIL" : "RESULT PASS");
        try {
            Files.write(mc.gameDirectory.toPath().resolve("aeroghosttransit-clienttest.txt"), RESULTS,
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.error("[clienttest] could not write the result file", e);
        }
        mc.stop();
    }
}
