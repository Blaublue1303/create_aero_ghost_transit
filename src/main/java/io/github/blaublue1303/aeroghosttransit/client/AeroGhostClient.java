package io.github.blaublue1303.aeroghosttransit.client;

import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/** Client setup. Called only on the physical client. */
public final class AeroGhostClient {
    private AeroGhostClient() {
    }

    public static void init(ModContainer container) {
        // "Config" button in the mod list
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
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
