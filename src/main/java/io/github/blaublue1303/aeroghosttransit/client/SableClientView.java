package io.github.blaublue1303.aeroghosttransit.client;

import java.util.UUID;

import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.fml.ModList;

/** Asks Sable on the client whether the real ship is there. Only touched if Sable is installed. */
final class SableClientView {
    private static Boolean sable;

    private SableClientView() {
    }

    static boolean realShipVisible(ClientLevel level, UUID vehicleId) {
        if (level == null || vehicleId == null) {
            return false;
        }
        if (sable == null) {
            sable = ModList.get().isLoaded("sable");
        }
        if (!sable) {
            return false;
        }
        try {
            ClientSubLevelContainer container = SubLevelContainer.getContainer(level);
            return container != null && container.getSubLevel(vehicleId) != null;
        } catch (LinkageError | RuntimeException e) {
            sable = false;
            return false;
        }
    }
}
