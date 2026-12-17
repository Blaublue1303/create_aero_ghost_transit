package io.github.blaublue1303.aeroghosttransit.net;

import java.util.UUID;

import io.github.blaublue1303.aeroghosttransit.AeroGhostTransit;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: stop drawing the box of this playback. */
public record GhostRemovePayload(UUID playbackId) implements CustomPacketPayload {
    public static final Type<GhostRemovePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(AeroGhostTransit.MOD_ID, "ghost_remove"));

    public static final StreamCodec<FriendlyByteBuf, GhostRemovePayload> CODEC = StreamCodec.of(
            (buf, p) -> UUIDUtil.STREAM_CODEC.encode(buf, p.playbackId),
            buf -> new GhostRemovePayload(UUIDUtil.STREAM_CODEC.decode(buf)));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
