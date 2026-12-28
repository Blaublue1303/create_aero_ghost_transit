package io.github.blaublue1303.aeroghosttransit;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import io.github.blaublue1303.aeroghosttransit.aal.AalCompat;
import io.github.blaublue1303.aeroghosttransit.logic.ShapeGrid;
import io.github.blaublue1303.aeroghosttransit.logic.ShipPart;
import io.github.blaublue1303.aeroghosttransit.net.GhostPartsPayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostPayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostShapePayload;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * CI self test on a real dedicated server (system property {@code aeroghosttransit.selftest=true}). Expects the mod
 * to be active ({@code aeroghosttransit.selftest.expect=active}, AAL installed) or cleanly switched off
 * ({@code =off}, AAL missing). Writes {@code aeroghosttransit-selftest.txt} and stops the server.
 */
public final class SelfTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final boolean ENABLED = Boolean.getBoolean("aeroghosttransit.selftest");
    private static final String EXPECT = System.getProperty("aeroghosttransit.selftest.expect", "active");
    private static final List<String> fails = new ArrayList<>();
    private static final List<String> notes = new ArrayList<>();
    private static int ticks;
    private static boolean finished;

    private SelfTest() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
    }

    private static void tick(MinecraftServer server) {
        if (++ticks < 100 || finished) {
            return;
        }
        if (ticks > 100) {
            routeTest(server);
            return;
        }
        boolean active = AalCompat.active();
        notes.add("status: " + AalCompat.status());
        if ("active".equals(EXPECT) && !active) {
            fails.add("mod should be active but is " + AalCompat.status());
        }
        if ("off".equals(EXPECT) && active) {
            fails.add("mod should be off without Automated Logistics");
        }
        try {
            payloadRoundTrip();
        } catch (RuntimeException e) {
            fails.add("payload: " + e);
        }
        try {
            int result = server.getCommands().getDispatcher().execute("aeroghost status",
                    server.createCommandSourceStack());
            notes.add("/aeroghost status returned " + result);
        } catch (Exception e) {
            fails.add("/aeroghost status: " + e);
        }
        if (active) {
            try {
                String r = (String) Class.forName("io.github.blaublue1303.aeroghosttransit.aal.AalSelfTest")
                        .getMethod("run", MinecraftServer.class).invoke(null, server);
                if (r.startsWith("FAIL")) {
                    fails.add(r);
                } else {
                    notes.add(r);
                }
            } catch (ReflectiveOperationException | LinkageError e) {
                fails.add("AAL checks: " + e);
            }
        }
        if (!active || !fails.isEmpty()) {
            finish(server);
        }
    }

    /** Real ship on a real route, runs over many ticks. */
    private static void routeTest(MinecraftServer server) {
        String result;
        try {
            result = (String) Class.forName("io.github.blaublue1303.aeroghosttransit.aal.RouteSelfTest")
                    .getMethod("tick", MinecraftServer.class).invoke(null, server);
        } catch (InvocationTargetException e) {
            LOGGER.error("Aero Ghost Transit route test", e.getCause());
            result = "FAIL route test: " + e.getCause();
        } catch (ReflectiveOperationException | LinkageError e) {
            result = "FAIL route test: " + e;
        }
        if (result == null) {
            return;
        }
        (result.startsWith("FAIL") ? fails : notes).add(result);
        if (!AalCompat.active()) {
            fails.add("mod switched itself off: " + AalCompat.status());
        }
        finish(server);
    }

    private static void finish(MinecraftServer server) {
        finished = true;
        String text = (fails.isEmpty() ? "PASS" : "FAIL " + String.join("; ", fails)) + "\n" + String.join("\n", notes);
        LOGGER.info("Aero Ghost Transit self test:\n{}", text);
        try {
            Files.writeString(Path.of("aeroghosttransit-selftest.txt"), text + "\n");
        } catch (IOException e) {
            LOGGER.error("Aero Ghost Transit self test: could not write result", e);
        }
        server.halt(false);
    }

    private static void payloadRoundTrip() {
        GhostPayload in = new GhostPayload(UUID.randomUUID(), Optional.of(UUID.randomUUID()), 1.5, 70, -3, 0, 0.7071f,
                0, 0.7071f, -2, -1, -9, 2, 3, 11, 0.4f, -0.1f, 6.0f, 10);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        GhostPayload.CODEC.encode(buf, in);
        GhostPayload out = GhostPayload.CODEC.decode(buf);
        if (!in.equals(out)) {
            fails.add("payload round trip differs: " + in + " vs " + out);
        }
        ShapeGrid shape = new ShapeGrid(2, 1, 3, 4, -1.5f, 2, 3, new byte[] {1, 0, 5, 63, 0, 2});
        GhostShapePayload.CODEC.encode(buf, new GhostShapePayload(in.playbackId(), shape));
        GhostShapePayload shapeBack = GhostShapePayload.CODEC.decode(buf);
        if (!shape.sameAs(shapeBack.shape()) || !in.playbackId().equals(shapeBack.vehicleId())) {
            fails.add("shape payload round trip differs");
        }
        GhostPartsPayload parts = new GhostPartsPayload(in.playbackId(), List.of(
                new ShipPart(UUID.randomUUID(), 1, -2, 14.5f, 0, 0.7071f, 0, 0.7071f)));
        GhostPartsPayload.CODEC.encode(buf, parts);
        if (!parts.equals(GhostPartsPayload.CODEC.decode(buf))) {
            fails.add("parts payload round trip differs");
        }
    }
}
