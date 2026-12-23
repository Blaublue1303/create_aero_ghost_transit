package io.github.blaublue1303.aeroghosttransit.net;

import java.util.UUID;

import io.github.blaublue1303.aeroghosttransit.AeroGhostTransit;
import io.github.blaublue1303.aeroghosttransit.logic.ShapeGrid;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: coarse shape of a ship, sent once per player and ship (and again after the ship was rebuilt).
 * Own optional payload type: clients with 0.2.0 do not know it and keep drawing the plain box.
 */
public record GhostShapePayload(UUID vehicleId, ShapeGrid shape) implements CustomPacketPayload {
    public static final Type<GhostShapePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeroGhostTransit.MOD_ID, "ghost_shape"));
    /** More than any shape can need, protects the client against broken packets. */
    private static final int MAX_BYTES = 512 * 1024;

    public static final StreamCodec<FriendlyByteBuf, GhostShapePayload> CODEC = StreamCodec.of(
            GhostShapePayload::write, GhostShapePayload::read);

    private static void write(FriendlyByteBuf buf, GhostShapePayload p) {
        ShapeGrid s = p.shape;
        UUIDUtil.STREAM_CODEC.encode(buf, p.vehicleId);
        buf.writeVarInt(s.nx());
        buf.writeVarInt(s.ny());
        buf.writeVarInt(s.nz());
        buf.writeVarInt(s.cell());
        buf.writeFloat(s.originX());
        buf.writeFloat(s.originY());
        buf.writeFloat(s.originZ());
        buf.writeByteArray(s.pack());
    }

    private static GhostShapePayload read(FriendlyByteBuf buf) {
        UUID vehicle = UUIDUtil.STREAM_CODEC.decode(buf);
        return new GhostShapePayload(vehicle, ShapeGrid.unpack(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readByteArray(MAX_BYTES)));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
