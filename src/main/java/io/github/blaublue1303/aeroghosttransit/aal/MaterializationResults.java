package io.github.blaublue1303.aeroghosttransit.aal;

import java.util.HashMap;
import java.util.Map;

import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteId;
import net.sprocketgames.create_aeronautics_automated_logistics.service.ShipMaterializationService;

/**
 * The last result type of AAL's materialization per route. Filled by the mixin on {@code materializeStoredBodyAt},
 * because {@code tryMaterializeUnloadedShip} only says materialized / pending / failed. Server thread only.
 */
public final class MaterializationResults {
    private static final Map<RouteId, ShipMaterializationService.MaterializationResultType> LAST = new HashMap<>();

    private MaterializationResults() {
    }

    public static void record(ShipMaterializationService.MaterializationRequest request,
            ShipMaterializationService.MaterializationResult result) {
        if (request == null || result == null) {
            return;
        }
        request.routeId().ifPresent(id -> LAST.put(id, result.type()));
    }

    /** Takes (and forgets) the last result type for the route, or null if none was recorded. */
    public static ShipMaterializationService.MaterializationResultType take(RouteId routeId) {
        return LAST.remove(routeId);
    }

    public static void clear() {
        LAST.clear();
    }
}
