package io.github.blaublue1303.aeroghosttransit.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;

import io.github.blaublue1303.aeroghosttransit.AeroGhostTransit;
import io.github.blaublue1303.aeroghosttransit.ClientConfig;
import io.github.blaublue1303.aeroghosttransit.Config;
import io.github.blaublue1303.aeroghosttransit.logic.ShapeGrid;
import io.github.blaublue1303.aeroghosttransit.logic.ShipPart;
import io.github.blaublue1303.aeroghosttransit.net.GhostPartsPayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostPayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostRemovePayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostShapePayload;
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
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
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

    private static final UUID SHIP = UUID.nameUUIDFromBytes("aeroghost-ship".getBytes(StandardCharsets.UTF_8));

    private static final UUID PART = UUID.nameUUIDFromBytes("aeroghost-part".getBytes(StandardCharsets.UTF_8));
    private static final UUID CAR = UUID.nameUUIDFromBytes("aeroghost-car".getBytes(StandardCharsets.UTF_8));

    private enum Phase { WAIT_TITLE, LOADING, SEND, WAIT_BOX, SHOT, SHAPE, WAIT_SHAPE, SHAPE_SHOT, COLOR_SHOT, PARTS_SHOT, MENU, MENU_LOOKS, MENU_INPUT, MENU_CLOSE, REMOVE, WAIT_GONE, FPS_EMPTY, BENCH, DONE }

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
            if (total > 20 * 60 * 25 && phase != Phase.DONE) {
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
                sendGhost(mc);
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
                next(Phase.SHAPE);
            }
            case SHAPE -> {
                // the same ship now with a shape: a hull with a big hole right where the player looks
                UUID playerId = mc.player.getUUID();
                ShapeGrid shape = testShape();
                mc.getSingleplayerServer().execute(() -> {
                    ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(playerId);
                    if (player != null) {
                        Network.send(player, new GhostShapePayload(SHIP, shape));
                    }
                });
                sendGhost(mc);
                next(Phase.WAIT_SHAPE);
            }
            case WAIT_SHAPE -> {
                if (!GhostShapes.has(SHIP) || ticks < 5) {
                    return;
                }
                pass("ship shape arrived on the client");
                next(Phase.SHAPE_SHOT);
            }
            case SHAPE_SHOT -> {
                if (ticks == 1) {
                    sendGhost(mc);
                }
                if (ticks < 5) {
                    return;
                }
                int center = centerPixel(mc);
                int wall = shapeWallPixel(mc);
                check(!isBlack(center), "hole of the ship shape is open (" + Integer.toHexString(center) + ")");
                check(isBlack(wall), "hull of the ship shape is dark (" + Integer.toHexString(wall) + ")");
                Screenshot.grab(mc.gameDirectory, "aeroghost-silhouette.png", mc.getMainRenderTarget(), message -> {
                });
                ClientConfig.GHOST_LOOK.set(ClientConfig.GhostLook.COLORED);
                next(Phase.COLOR_SHOT);
            }
            case COLOR_SHOT -> {
                if (ticks == 1) {
                    sendGhost(mc);
                }
                if (ticks < 5) {
                    return;
                }
                int wall = shapeWallPixel(mc);
                int r = wall & 255;
                int g = wall >> 8 & 255;
                int b = wall >> 16 & 255;
                check(r > 60 && r > 2 * g && r > 2 * b, "coloured ship shape is red (" + Integer.toHexString(wall) + ")");
                Screenshot.grab(mc.gameDirectory, "aeroghost-colored.png", mc.getMainRenderTarget(), message -> {
                });
                next(Phase.PARTS_SHOT);
            }
            case PARTS_SHOT -> {
                // two attached bodies: a green block in the hole and a second car next to the ship
                if (ticks == 1) {
                    UUID playerId = mc.player.getUUID();
                    mc.getSingleplayerServer().execute(() -> {
                        ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(playerId);
                        if (player != null) {
                            ShapeGrid.Builder block = new ShapeGrid.Builder(1, 1, 1, 1);
                            block.add(0, 0, 0, (byte) MapColor.EMERALD.id);
                            Network.send(player, new GhostShapePayload(PART, block.build(-0.5F, -0.5F, -0.5F)));
                            Network.send(player, new GhostShapePayload(CAR, testShape()));
                            Network.send(player, new GhostPartsPayload(SHIP, List.of(
                                    new ShipPart(PART, 0, 0, -1, 0, 0, 0, 1), new ShipPart(CAR, 14, 0, 4, 0, 0.3827F, 0,
                                            0.9239F))));
                        }
                    });
                    sendGhost(mc);
                }
                if (ticks < 8) {
                    return;
                }
                int center = centerPixel(mc);
                int r = center & 255;
                int g = center >> 8 & 255;
                int b = center >> 16 & 255;
                check(g > 40 && g > 1.3 * r && g > 1.3 * b,
                        "attached body is drawn with the ship (" + Integer.toHexString(center) + ")");
                Screenshot.grab(mc.gameDirectory, "aeroghost-parts.png", mc.getMainRenderTarget(), message -> {
                });
                ClientConfig.GHOST_LOOK.set(ClientConfig.GhostLook.SILHOUETTE);
                next(Phase.MENU);
            }
            case MENU -> {
                // through the "Config" button's factory, like a player
                if (ticks == 1) {
                    mc.options.guiScale().set(3);
                    mc.resizeDisplay();
                    ModContainer mod = ModList.get().getModContainerById(AeroGhostTransit.MOD_ID).orElseThrow();
                    mc.setScreen(IConfigScreenFactory.getForMod(mod.getModInfo()).orElseThrow().createScreen(mod, null));
                    check(mc.screen instanceof GhostConfigScreen, "settings window opens");
                }
                if (ticks == 1) {
                    ((GhostConfigScreen) mc.screen).holdForTest(64);
                }
                if (ticks >= 30) {
                    menuShot(mc, "own-ship");
                    next(Phase.MENU_LOOKS);
                }
            }
            case MENU_LOOKS -> {
                GhostConfigScreen menu = (GhostConfigScreen) mc.screen;
                if (ticks == 1) {
                    GhostClientState.clear(); // the built-in ship from here on
                    mc.setScreen(menu = new GhostConfigScreen(
                            ModList.get().getModContainerById(AeroGhostTransit.MOD_ID).orElseThrow(), null));
                    menu.holdForTest(64);
                }
                if (ticks == 30) {
                    real = menuPixel(mc, menu.shipForTest());
                    menuShot(mc, "real");
                    menu.holdForTest(300);
                }
                if (ticks == 60) {
                    int silhouette = menuPixel(mc, menu.shipForTest());
                    check(isBlack(silhouette) && !isBlack(real), "preview: real ship near, silhouette far away ("
                            + Integer.toHexString(real) + ", " + Integer.toHexString(silhouette) + ")");
                    menuShot(mc, "silhouette");
                    menu.holdForTest(2000);
                }
                if (ticks == 90) {
                    int gone = menuPixel(mc, menu.shipForTest());
                    check(!isBlack(gone) && gone != real, "preview: nothing to see beyond the range ("
                            + Integer.toHexString(gone) + ")");
                    menuShot(mc, "nothing");
                    next(Phase.MENU_INPUT);
                }
            }
            case MENU_INPUT -> {
                GhostConfigScreen menu = (GhostConfigScreen) mc.screen;
                if (ticks == 1) {
                    int[] from = menu.barForTest(Config.MATERIALIZE_DISTANCE.get());
                    int[] to = menu.barForTest(256);
                    menu.mouseClicked(from[0], from[1], 0);
                    menu.mouseDragged(to[0], to[1], 0, to[0] - from[0], 0);
                    menu.mouseReleased(to[0], to[1], 0);
                    int distance = Config.MATERIALIZE_DISTANCE.get();
                    check(Math.abs(distance - 256) <= 16, "dragging the mark changes the bring-back distance (" + distance
                            + ")");
                    menu.mouseClicked(to[0], to[1], 0);
                    int[] far = menu.barForTest(4000);
                    menu.mouseDragged(far[0], far[1], 0, 0, 0);
                    menu.mouseReleased(far[0], far[1], 0);
                    check(Config.MATERIALIZE_DISTANCE.get().equals(Config.GHOST_DISTANCE.get()),
                            "the bring-back distance stops at the range of the distant ships");
                    menu.holdForTest(300);
                    int[] look = menu.controlForTest("ghostLook");
                    menu.mouseClicked(look[0], look[1], 0);
                    check(ClientConfig.GHOST_LOOK.get() == ClientConfig.GhostLook.COLORED, "click changes the look");
                    Config.MATERIALIZE_DISTANCE.set(128);
                    int[] shading = menu.controlForTest("faceShading");
                    menu.mouseClicked(shading[0], shading[1], 0);
                    check(!ClientConfig.FACE_SHADING.get(), "click switches a setting off");
                    menu.mouseClicked(shading[0], shading[1], 0);
                    int[] color = menu.controlForTest("ghostColor");
                    menu.mouseClicked(color[0], color[1], 0);
                    for (char c : "24344F".toCharArray()) {
                        menu.charTyped(c, 0);
                    }
                    menu.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                    check(ClientConfig.GHOST_COLOR.get().equals("#24344F"), "typed colour is used ("
                            + ClientConfig.GHOST_COLOR.get() + ")");
                }
                if (ticks == 30) {
                    menuShot(mc, "colored");
                    int[] look = menu.controlForTest("ghostLook");
                    menu.mouseScrolled(look[0], look[1], 0, -1);
                    check(ClientConfig.GHOST_LOOK.get() == ClientConfig.GhostLook.BOX, "mouse wheel changes the look");
                }
                if (ticks == 60) {
                    menuShot(mc, "box");
                    int[] max = menu.controlForTest("shapeResolution");
                    menu.mouseScrolled(max[0], max[1], 0, 1);
                    check(Config.SHAPE_RESOLUTION.get() == 48, "mouse wheel changes a number ("
                            + Config.SHAPE_RESOLUTION.get() + ")");
                }
                if (ticks == 75) {
                    menuShot(mc, "server");
                    menu.onClose();
                    next(Phase.MENU_CLOSE);
                }
            }
            case MENU_CLOSE -> {
                if (ticks < 5) {
                    return;
                }
                try {
                    String saved = Files.readString(net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get()
                            .resolve("aeroghosttransit-client.toml"));
                    check(mc.screen == null && saved.contains("#24344F"), "closing saves the settings");
                } catch (IOException e) {
                    fail("client config not readable: " + e);
                }
                ClientConfig.GHOST_LOOK.set(ClientConfig.GhostLook.SILHOUETTE);
                ClientConfig.GHOST_COLOR.set(ClientConfig.GHOST_COLOR.getDefault());
                Config.SHAPE_RESOLUTION.set(Config.SHAPE_RESOLUTION.getDefault());
                sendGhost(mc);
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
                mc.options.renderDistance().set(16);
                fps.clear();
                next(Phase.FPS_EMPTY);
            }
            case FPS_EMPTY -> {
                if (measure(mc)) {
                    fpsEmpty = average();
                    RESULTS.add(String.format(java.util.Locale.ROOT, "INFO FPS with nothing in view: %.1f", fpsEmpty));
                    next(Phase.BENCH);
                }
            }
            case BENCH -> {
                if (FpsBench.tick(mc)) {
                    for (String line : FpsBench.lines()) {
                        RESULTS.add("INFO " + line);
                    }
                    pass("FPS benchmark finished (" + FpsBench.SIZES.length + " sizes x " + FpsBench.SPEEDS.length
                            + " speeds)");
                    finish(mc);
                }
            }
            case DONE -> {
            }
        }
    }

    private static int real;

    private static void menuShot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, "aeroghost-menu-" + name + ".png", mc.getMainRenderTarget(), message -> {
        });
    }

    /** @param at GUI position */
    private static int menuPixel(Minecraft mc, int[] at) {
        double scale = mc.getWindow().getGuiScale();
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            return image.getPixelRGBA((int) (at[0] * scale), (int) (at[1] * scale));
        }
    }

    private static final int SAMPLES = 15;
    private static final List<Integer> fps = new ArrayList<>();
    private static double fpsEmpty;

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

    /** Sends the test ship from the server thread, through the registered channel, like the real broadcaster. */
    private static void sendGhost(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition();
        UUID playerId = mc.player.getUUID();
        mc.getSingleplayerServer().execute(() -> {
            ServerPlayer player = mc.getSingleplayerServer().getPlayerList().getPlayer(playerId);
            if (player != null) {
                Network.send(player, new GhostPayload(PLAYBACK, Optional.of(SHIP), eye.x, eye.y, eye.z + 30, 0, 0, 0,
                        1, -2.5F, -2.5F, -10, 2.5F, 2.5F, 10, 0, 0, 0, 10));
            }
        });
    }

    /** 12 x 12 blocks, 4 deep, 2 thick walls, hole of 8 x 8 blocks in the middle; red. */
    private static ShapeGrid testShape() {
        ShapeGrid.Builder builder = new ShapeGrid.Builder(12, 12, 4, 2);
        for (int x = 0; x < 12; x++) {
            for (int y = 0; y < 12; y++) {
                for (int z = 0; z < 4; z++) {
                    if (x < 2 || x > 9 || y < 2 || y > 9) {
                        builder.add(x, y, z, (byte) MapColor.COLOR_RED.id);
                    }
                }
            }
        }
        return builder.build(-6, -6, -2);
    }

    private static int centerPixel(Minecraft mc) {
        return pixel(mc, 0.0D);
    }

    /** Middle of the upper wall of {@link #testShape}: 5 blocks up, front face 28 blocks away. */
    private static int shapeWallPixel(Minecraft mc) {
        double halfHeight = Math.tan(Math.toRadians(mc.options.fov().get() / 2.0D));
        return pixel(mc, 5.0D / 28.0D / halfHeight);
    }

    /** @param up 0 = middle of the screen, 1 = upper edge */
    private static int pixel(Minecraft mc, double up) {
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            return image.getPixelRGBA(image.getWidth() / 2, (int) (image.getHeight() / 2 * (1.0D - up)));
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
