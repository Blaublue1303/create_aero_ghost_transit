package io.github.blaublue1303.aeroghosttransit.aal;

import java.util.List;
import java.util.UUID;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;

import io.github.blaublue1303.aeroghosttransit.Config;
import io.github.blaublue1303.aeroghosttransit.logic.GhostBox;

import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteId;

/** The part of the CI self test that needs Automated Logistics and Create (see SelfTest). */
public final class AalSelfTest {
    private AalSelfTest() {
    }

    public static String run(MinecraftServer server) {
        StringBuilder out = new StringBuilder();
        // 1. ship sizes survive save/load
        UUID ship = UUID.randomUUID();
        GhostBox box = new GhostBox(-3, -2, -12, 4, 6, 15);
        ShipSizes sizes = ShipSizes.get(server);
        sizes.put(ship, box);
        CompoundTag tag = sizes.save(new CompoundTag(), server.registryAccess());
        GhostBox back = ShipSizes.load(tag, server.registryAccess()).box(ship);
        if (!box.similar(back, 1.0E-6)) {
            return "FAIL ship size save/load: " + back;
        }
        out.append("ship sizes ok; ");

        // 2. drive signal reaches the Redstone Link network and goes away again
        List<? extends String> before = Config.DRIVE_ACTIVE_FREQUENCY.get();
        try {
            Config.DRIVE_ACTIVE_FREQUENCY.set(List.of("minecraft:redstone", "minecraft:lever"));
            Couple<Frequency> key = Couple.create(Frequency.of(new ItemStack(Items.REDSTONE)),
                    Frequency.of(new ItemStack(Items.LEVER)));
            RouteId route = new RouteId(UUID.randomUUID());
            DriveSignal.update(server.overworld(), route, true, new BlockPos(0, 64, 0));
            boolean on = Create.REDSTONE_LINK_NETWORK_HANDLER.hasAnyLoadedPower(key);
            DriveSignal.update(server.overworld(), route, false, new BlockPos(0, 64, 0));
            boolean offAgain = !Create.REDSTONE_LINK_NETWORK_HANDLER.hasAnyLoadedPower(key);
            DriveSignal.remove(route);
            if (!on || !offAgain) {
                return "FAIL drive signal on=" + on + " offAgain=" + offAgain;
            }
            out.append("drive signal ok; ");
        } finally {
            Config.DRIVE_ACTIVE_FREQUENCY.set(before);
        }

        // 3. hooks and reflection
        out.append("result hook ").append(AalMixinPlugin.resultHooked() ? "ok" : "MISSING")
                .append(" [").append(AalMixinPlugin.resultDiagnostic()).append("]; ");
        if (!AalMixinPlugin.unloadedTickHooked()
                || TransitController.tryMaterializeMethod() == null || !TransitController.serviceAccessorApplied()) {
            return "FAIL hooks: tick=" + AalMixinPlugin.unloadedTickHooked() + " result=" + AalMixinPlugin.resultHooked();
        }
        out.append("mixin hooks ok (AAL ").append(AalCompat.aalVersion()).append(")");
        TransitController.tick(server);
        return out.toString();
    }
}
