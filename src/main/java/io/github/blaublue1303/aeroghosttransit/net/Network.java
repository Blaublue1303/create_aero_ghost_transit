package io.github.blaublue1303.aeroghosttransit.net;

import io.github.blaublue1303.aeroghosttransit.client.ClientPayloads;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Payload registration. Optional, so players without this mod can still join (they just see no box). The client
 * handlers sit in {@link ClientPayloads}, which is only loaded on a client when a packet arrives.
 */
public final class Network {
    public static final String VERSION = "2";

    private Network() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION).optional();
        registrar.playToClient(GhostPayload.TYPE, GhostPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientPayloads.ghost(payload)));
        registrar.playToClient(GhostRemovePayload.TYPE, GhostRemovePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientPayloads.remove(payload)));
        // since 0.3.0; optional like the others, so 0.2.0 on the other side still works (plain box)
        registrar.playToClient(GhostShapePayload.TYPE, GhostShapePayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientPayloads.shape(payload)));
        // since 0.4.0
        registrar.playToClient(GhostPartsPayload.TYPE, GhostPartsPayload.CODEC,
                (payload, context) -> context.enqueueWork(() -> ClientPayloads.parts(payload)));
    }

    public static boolean canReceive(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return player.connection != null && player.connection.hasChannel(type);
    }

    /** Sends only if the player's client has this mod. */
    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (canReceive(player, payload.type())) {
            player.connection.send(payload);
        }
    }
}
