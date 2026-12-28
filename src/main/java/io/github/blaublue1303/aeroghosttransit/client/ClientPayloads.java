package io.github.blaublue1303.aeroghosttransit.client;

import io.github.blaublue1303.aeroghosttransit.net.GhostPartsPayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostPayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostRemovePayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostShapePayload;

/** Client side of the payloads. Only loaded on a client. */
public final class ClientPayloads {
    private ClientPayloads() {
    }

    public static void ghost(GhostPayload payload) {
        GhostClientState.update(payload);
    }

    public static void shape(GhostShapePayload payload) {
        GhostShapes.put(payload.vehicleId(), payload.shape());
    }

    public static void parts(GhostPartsPayload payload) {
        GhostShapes.putParts(payload.vehicleId(), payload.parts());
    }

    public static void remove(GhostRemovePayload payload) {
        GhostClientState.remove(payload.playbackId());
    }
}
