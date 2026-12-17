package io.github.blaublue1303.aeroghosttransit;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import io.github.blaublue1303.aeroghosttransit.aal.AalCompat;
import io.github.blaublue1303.aeroghosttransit.net.GhostPayload;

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
    private static int ticks;

    private SelfTest() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
    }

    private static void tick(MinecraftServer server) {
        if (++ticks != 100) {
            return;
        }
        List<String> fails = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        boolean active = AalCompat.active();
        notes.add("status: " + AalCompat.status());
        if ("active".equals(EXPECT) && !active) {
            fails.add("mod should be active but is " + AalCompat.status());
        }
        if ("off".equals(EXPECT) && active) {
            fails.add("mod should be off without Automated Logistics");
        }
        try {
            payloadRoundTrip(fails);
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
        String text = (fails.isEmpty() ? "PASS" : "FAIL " + String.join("; ", fails)) + "\n" + String.join("\n", notes);
        LOGGER.info("Aero Ghost Transit self test:\n{}", text);
        try {
            Files.writeString(Path.of("aeroghosttransit-selftest.txt"), text + "\n");
        } catch (IOException e) {
            LOGGER.error("Aero Ghost Transit self test: could not write result", e);
        }
        server.halt(false);
    }

    private static void payloadRoundTrip(List<String> fails) {
        GhostPayload in = new GhostPayload(UUID.randomUUID(), Optional.of(UUID.randomUUID()), 1.5, 70, -3, 0, 0.7071f,
                0, 0.7071f, -2, -1, -9, 2, 3, 11, 0.4f, -0.1f, 6.0f, 10);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        GhostPayload.CODEC.encode(buf, in);
        GhostPayload out = GhostPayload.CODEC.decode(buf);
        if (!in.equals(out)) {
            fails.add("payload round trip differs: " + in + " vs " + out);
        }
    }
}
