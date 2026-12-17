package io.github.blaublue1303.aeroghosttransit.aal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import io.github.blaublue1303.aeroghosttransit.logic.GhostBox;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Remembered ship sizes (box around the controller), measured while a ship was loaded. Own file
 * {@code data/aeroghosttransit_ship_sizes.dat}; nothing of Sable or AAL is written.
 */
public final class ShipSizes extends SavedData {
    private static final String NAME = "aeroghosttransit_ship_sizes";
    private final Map<UUID, GhostBox> sizes = new HashMap<>();

    public static ShipSizes get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(ShipSizes::new, ShipSizes::load, null), NAME);
    }

    static ShipSizes load(CompoundTag tag, HolderLookup.Provider registries) {
        ShipSizes data = new ShipSizes();
        CompoundTag ships = tag.getCompound("ships");
        for (String key : ships.getAllKeys()) {
            try {
                CompoundTag s = ships.getCompound(key);
                if (s.contains("minX", Tag.TAG_DOUBLE)) {
                    GhostBox box = new GhostBox(s.getDouble("minX"), s.getDouble("minY"), s.getDouble("minZ"),
                            s.getDouble("maxX"), s.getDouble("maxY"), s.getDouble("maxZ"));
                    if (box.isSane()) {
                        data.sizes.put(UUID.fromString(key), box);
                    }
                }
            } catch (IllegalArgumentException ignored) {
                // broken key, skip
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag ships = new CompoundTag();
        sizes.forEach((id, box) -> {
            CompoundTag s = new CompoundTag();
            s.putDouble("minX", box.minX());
            s.putDouble("minY", box.minY());
            s.putDouble("minZ", box.minZ());
            s.putDouble("maxX", box.maxX());
            s.putDouble("maxY", box.maxY());
            s.putDouble("maxZ", box.maxZ());
            ships.put(id.toString(), s);
        });
        tag.put("ships", ships);
        return tag;
    }

    /** The remembered box, or {@link GhostBox#DEFAULT}. */
    public GhostBox box(UUID vehicleId) {
        GhostBox box = vehicleId == null ? null : sizes.get(vehicleId);
        return box == null ? GhostBox.DEFAULT : box;
    }

    public boolean known(UUID vehicleId) {
        return vehicleId != null && sizes.containsKey(vehicleId);
    }

    public void put(UUID vehicleId, GhostBox box) {
        if (vehicleId == null || box == null || !box.isSane()) {
            return;
        }
        if (box.similar(sizes.get(vehicleId), 0.5D)) {
            return;
        }
        sizes.put(vehicleId, box);
        setDirty();
    }
}
