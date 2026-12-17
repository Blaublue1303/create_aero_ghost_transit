package io.github.blaublue1303.aeroghosttransit.aal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;

import io.github.blaublue1303.aeroghosttransit.Config;

import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteId;

/**
 * Optional Redstone Link signal "Automated Logistics is flying this ship" ({@code driveActiveFrequency}). One virtual
 * transmitter per playback, placed at the ship's controller block (in the ship's own block space), so links on board
 * are in range. Blocks on the ship are never touched.
 */
final class DriveSignal {
    private static final Map<RouteId, Transmitter> TRANSMITTERS = new HashMap<>();
    private static List<? extends String> configured = List.of();
    private static Couple<Frequency> key;

    private DriveSignal() {
    }

    private static final class Transmitter implements IRedstoneLinkable {
        final ServerLevel level;
        final BlockPos location;
        final Couple<Frequency> networkKey;
        boolean powered;
        boolean alive = true;

        Transmitter(ServerLevel level, BlockPos location, Couple<Frequency> networkKey) {
            this.level = level;
            this.location = location;
            this.networkKey = networkKey;
        }

        @Override
        public int getTransmittedStrength() {
            return alive && powered ? 15 : 0;
        }

        @Override
        public void setReceivedStrength(int power) {
        }

        @Override
        public boolean isListening() {
            return false;
        }

        @Override
        public boolean isAlive() {
            return alive;
        }

        @Override
        public Couple<Frequency> getNetworkKey() {
            return networkKey;
        }

        @Override
        public BlockPos getLocation() {
            return location;
        }
    }

    /** The configured frequency, or null if off or invalid. */
    private static Couple<Frequency> frequency() {
        List<? extends String> now = Config.DRIVE_ACTIVE_FREQUENCY.get();
        if (!now.equals(configured)) {
            configured = List.copyOf(now);
            key = null;
            if (now.size() == 2) {
                ItemStack first = stack(now.get(0));
                ItemStack second = stack(now.get(1));
                if (first != null && second != null) {
                    key = Couple.create(Frequency.of(first), Frequency.of(second));
                }
            }
        }
        return key;
    }

    private static ItemStack stack(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id.trim());
        if (rl == null) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.get(rl);
        return item == Items.AIR && !"minecraft:air".equals(rl.toString()) ? null : new ItemStack(item);
    }

    /**
     * @param active      AAL is flying the loaded ship right now
     * @param controllerPos the controller block of the ship (ship block space), or null
     */
    static void update(ServerLevel level, RouteId routeId, boolean active, BlockPos controllerPos) {
        Couple<Frequency> freq = frequency();
        Transmitter t = TRANSMITTERS.get(routeId);
        if (t != null && (freq == null || !t.networkKey.equals(freq) || t.level != level
                || controllerPos == null || !t.location.equals(controllerPos))) {
            remove(routeId);
            t = null;
        }
        if (freq == null || controllerPos == null) {
            return;
        }
        if (t == null) {
            if (!active) {
                return;
            }
            t = new Transmitter(level, controllerPos.immutable(), freq);
            TRANSMITTERS.put(routeId, t);
            Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, t);
        }
        if (t.powered != active) {
            t.powered = active;
            Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, t);
        }
    }

    static void remove(RouteId routeId) {
        Transmitter t = TRANSMITTERS.remove(routeId);
        if (t != null) {
            // Create drops dead transmitters while updating and then recalculates the receivers without us
            t.powered = false;
            t.alive = false;
            Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(t.level, t);
        }
    }

    static boolean active(RouteId routeId) {
        Transmitter t = TRANSMITTERS.get(routeId);
        return t != null && t.powered;
    }

    static void clear() {
        TRANSMITTERS.clear();
        configured = List.of();
        key = null;
    }
}
