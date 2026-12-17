package io.github.blaublue1303.aeroghosttransit.net;

import java.util.Optional;
import java.util.UUID;

import io.github.blaublue1303.aeroghosttransit.AeroGhostTransit;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to client: where an automated ship is, for the black box. Position is the controller anchor, rotation the
 * ship rotation (quaternion), the box is relative to the anchor (see {@code GhostBox}). Velocity in blocks per tick
 * (the client draws the box ahead along it), interval = ticks until the next regular update.
 */
public record GhostPayload(UUID playbackId, Optional<UUID> vehicleId, double x, double y, double z, float qx, float qy,
        float qz, float qw, float minX, float minY, float minZ, float maxX, float maxY, float maxZ, float vx,
        float vy, float vz, int intervalTicks) implements CustomPacketPayload {
    public static final Type<GhostPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeroGhostTransit.MOD_ID, "ghost"));

    public static final StreamCodec<FriendlyByteBuf, GhostPayload> CODEC = StreamCodec.of(GhostPayload::write,
            GhostPayload::read);

    private static void write(FriendlyByteBuf buf, GhostPayload p) {
        UUIDUtil.STREAM_CODEC.encode(buf, p.playbackId);
        buf.writeBoolean(p.vehicleId.isPresent());
        p.vehicleId.ifPresent(id -> UUIDUtil.STREAM_CODEC.encode(buf, id));
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeFloat(p.qx);
        buf.writeFloat(p.qy);
        buf.writeFloat(p.qz);
        buf.writeFloat(p.qw);
        buf.writeFloat(p.minX);
        buf.writeFloat(p.minY);
        buf.writeFloat(p.minZ);
        buf.writeFloat(p.maxX);
        buf.writeFloat(p.maxY);
        buf.writeFloat(p.maxZ);
        buf.writeFloat(p.vx);
        buf.writeFloat(p.vy);
        buf.writeFloat(p.vz);
        buf.writeVarInt(p.intervalTicks);
    }

    private static GhostPayload read(FriendlyByteBuf buf) {
        UUID playback = UUIDUtil.STREAM_CODEC.decode(buf);
        Optional<UUID> vehicle = buf.readBoolean() ? Optional.of(UUIDUtil.STREAM_CODEC.decode(buf)) : Optional.empty();
        return new GhostPayload(playback, vehicle, buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
