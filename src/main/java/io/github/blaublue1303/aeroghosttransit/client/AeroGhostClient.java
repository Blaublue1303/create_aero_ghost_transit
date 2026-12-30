package io.github.blaublue1303.aeroghosttransit.client;

import com.mojang.blaze3d.platform.InputConstants;

import io.github.blaublue1303.aeroghosttransit.AeroGhostTransit;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;

/** Client setup. Called only on the physical client. */
public final class AeroGhostClient {
    /** Opens the settings window; not bound by default. */
    private static final KeyMapping OPEN_SETTINGS = new KeyMapping("key." + AeroGhostTransit.MOD_ID + ".settings",
            KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories." + AeroGhostTransit.MOD_ID);

    private AeroGhostClient() {
    }

    public static void init(IEventBus modBus, ModContainer container) {
        // "Config" button in the mod list
        container.registerExtensionPoint(IConfigScreenFactory.class, GhostConfigScreen::new);
        modBus.addListener((RegisterKeyMappingsEvent e) -> e.register(OPEN_SETTINGS));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            Minecraft mc = Minecraft.getInstance();
            while (OPEN_SETTINGS.consumeClick()) {
                if (mc.screen == null && mc.player != null) {
                    mc.setScreen(new GhostConfigScreen(container, null));
                }
            }
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> GhostClientState.tick());
        NeoForge.EVENT_BUS.addListener(GhostRenderer::render);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            GhostClientState.clear();
            GhostShapes.clear();
        });
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.Clone e) -> GhostClientState.clear());
        if (ClientSelfTest.ENABLED) {
            ClientSelfTest.register();
        }
    }

}
