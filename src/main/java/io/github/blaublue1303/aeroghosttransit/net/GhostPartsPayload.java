package io.github.blaublue1303.aeroghosttransit.net;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import io.github.blaublue1303.aeroghosttransit.AeroGhostTransit;
import io.github.blaublue1303.aeroghosttransit.logic.ShipPart;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: the bodies attached to a ship and where they sit, sent once per player and ship (and again when
 * the arrangement changed). Own optional payload type since 0.4.0, older clients only draw the main body.
 */
public record GhostPartsPayload(UUID vehicleId, List<ShipPart> parts) implements CustomPacketPayload {
    public static final Type<GhostPartsPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeroGhostTransit.MOD_ID, "ghost_parts"));

    public static final StreamCodec<FriendlyByteBuf, GhostPartsPayload> CODEC = StreamCodec.of(
            GhostPartsPayload::write, GhostPartsPayload::read);

    private static void write(FriendlyByteBuf buf, GhostPartsPayload p) {
        UUIDUtil.STREAM_CODEC.encode(buf, p.vehicleId);
        buf.writeVarInt(p.parts.size());
        for (ShipPart part : p.parts) {
            UUIDUtil.STREAM_CODEC.encode(buf, part.id());
            buf.writeFloat(part.x());
            buf.writeFloat(part.y());
            buf.writeFloat(part.z());
            buf.writeFloat(part.qx());
            buf.writeFloat(part.qy());
            buf.writeFloat(part.qz());
            buf.writeFloat(part.qw());
        }
    }

    private static GhostPartsPayload read(FriendlyByteBuf buf) {
        UUID vehicle = UUIDUtil.STREAM_CODEC.decode(buf);
        int count = buf.readVarInt();
        if (count < 0 || count > ShipPart.MAX_PARTS) {
            throw new IllegalArgumentException("Too many ship parts: " + count);
        }
        List<ShipPart> parts = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ShipPart part = new ShipPart(UUIDUtil.STREAM_CODEC.decode(buf), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
            if (part.isSane()) {
                parts.add(part);
            }
        }
        return new GhostPartsPayload(vehicle, List.copyOf(parts));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
