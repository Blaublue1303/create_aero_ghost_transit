package io.github.blaublue1303.aeroghosttransit.aal;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Server events that need Automated Logistics. Only registered if it is installed. */
public final class ServerHooks {
    private ServerHooks() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> AalCompat.active());
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> TransitController.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer player) {
                TransitController.onPlayerLogout(player);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> TransitController.serverStopped());
    }
}
