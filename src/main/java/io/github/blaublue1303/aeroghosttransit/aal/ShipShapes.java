package io.github.blaublue1303.aeroghosttransit.aal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import io.github.blaublue1303.aeroghosttransit.logic.ShapeGrid;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Remembered coarse ship shapes, scanned while a ship was loaded (see {@link ShapeScanner}). Own file
 * {@code data/aeroghosttransit_ship_shapes.dat}, so distant ships keep their shape after a server restart.
 */
public final class ShipShapes extends SavedData {
    private static final String NAME = "aeroghosttransit_ship_shapes";
    private final Map<UUID, ShapeGrid> shapes = new HashMap<>();

    public static ShipShapes get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(ShipShapes::new, ShipShapes::load, null), NAME);
    }

    static ShipShapes load(CompoundTag tag, HolderLookup.Provider registries) {
        ShipShapes data = new ShipShapes();
        CompoundTag ships = tag.getCompound("ships");
        for (String key : ships.getAllKeys()) {
            try {
                CompoundTag s = ships.getCompound(key);
                data.shapes.put(UUID.fromString(key), ShapeGrid.unpack(s.getInt("nx"), s.getInt("ny"), s.getInt("nz"),
                        s.getInt("cell"), s.getFloat("x"), s.getFloat("y"), s.getFloat("z"), s.getByteArray("cells")));
            } catch (IllegalArgumentException ignored) {
                // broken entry: the ship is scanned again when it is loaded the next time
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag ships = new CompoundTag();
        shapes.forEach((id, g) -> {
            CompoundTag s = new CompoundTag();
            s.putInt("nx", g.nx());
            s.putInt("ny", g.ny());
            s.putInt("nz", g.nz());
            s.putInt("cell", g.cell());
            s.putFloat("x", g.originX());
            s.putFloat("y", g.originY());
            s.putFloat("z", g.originZ());
            s.putByteArray("cells", g.pack());
            ships.put(id.toString(), s);
        });
        tag.put("ships", ships);
        return tag;
    }

    /** The remembered shape or null. The same object is returned until the ship changes. */
    public ShapeGrid shape(UUID vehicleId) {
        return vehicleId == null ? null : shapes.get(vehicleId);
    }

    public void put(UUID vehicleId, ShapeGrid shape) {
        if (!shape.sameAs(shapes.get(vehicleId))) {
            shapes.put(vehicleId, shape);
            setDirty();
        }
    }
}
