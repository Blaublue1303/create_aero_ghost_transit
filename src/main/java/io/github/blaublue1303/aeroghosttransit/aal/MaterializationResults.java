package io.github.blaublue1303.aeroghosttransit.aal;

import net.sprocketgames.create_aeronautics_automated_logistics.service.ShipMaterializationService;

/**
 * The result type of the last materialization AAL ran. Filled by the mixin in {@code tryMaterializeUnloadedShip},
 * because that method itself only says materialized / pending / failed. Server thread only: cleared right before
 * our own call and read right after it.
 */
public final class MaterializationResults {
    private static ShipMaterializationService.MaterializationResultType last;

    private MaterializationResults() {
    }

    public static void recordLast(ShipMaterializationService.MaterializationResult result) {
        last = result == null ? null : result.type();
    }

    public static void clearLast() {
        last = null;
    }

    /** The type recorded since {@link #clearLast()}, or null if AAL did not get that far (cooldown, checks). */
    public static ShipMaterializationService.MaterializationResultType takeLast() {
        ShipMaterializationService.MaterializationResultType type = last;
        last = null;
        return type;
    }

    public static void clear() {
        last = null;
    }
}
