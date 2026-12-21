package io.github.blaublue1303.aeroghosttransit.aal;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.joml.Quaterniond;

import io.github.blaublue1303.aeroghosttransit.Config;
import io.github.blaublue1303.aeroghosttransit.logic.GhostBox;
import io.github.blaublue1303.aeroghosttransit.logic.LodPolicy;
import io.github.blaublue1303.aeroghosttransit.net.GhostPayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostRemovePayload;
import io.github.blaublue1303.aeroghosttransit.net.Network;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteId;

/**
 * Sends the black box to the players in range, once per update interval (plus an extra update when the ship does
 * not move the way the client expects, see {@code GhostSendPolicy}), and a remove packet to players that are no
 * longer in range (or in another dimension, or the route ended).
 */
final class GhostBroadcaster {
    private Map<UUID, Set<RouteId>> sent = new HashMap<>();
    private Map<UUID, Set<RouteId>> current = new HashMap<>();

    void beginPass() {
        current = new HashMap<>();
    }

    /** @return number of players that got the box */
    int offer(ServerLevel level, RouteId routeId, Optional<UUID> vehicleId, Vec3 pos, Quaterniond rot, GhostBox box,
            Vec3 velocity, boolean loaded, int interval) {
        double materialize = Config.MATERIALIZE_DISTANCE.get();
        double ghost = Config.GHOST_DISTANCE.get();
        GhostPayload payload = null;
        int count = 0;
        for (ServerPlayer player : level.players()) {
            double distance = Math.sqrt(player.distanceToSqr(pos));
            if (!LodPolicy.ghostRecipient(distance, loaded, materialize, ghost)) {
                continue;
            }
            Set<RouteId> already = current.get(player.getUUID());
            if (already != null && already.size() >= Config.MAX_GHOSTS_PER_PLAYER.get()) {
                continue;
            }
            if (payload == null) {
                payload = new GhostPayload(routeId.value(), vehicleId, pos.x, pos.y, pos.z, (float) rot.x,
                        (float) rot.y, (float) rot.z, (float) rot.w, (float) box.minX(), (float) box.minY(),
                        (float) box.minZ(), (float) box.maxX(), (float) box.maxY(), (float) box.maxZ(),
                        (float) velocity.x, (float) velocity.y, (float) velocity.z, interval);
            }
            Network.send(player, payload);
            current.computeIfAbsent(player.getUUID(), id -> new HashSet<>()).add(routeId);
            count++;
        }
        return count;
    }

    void endPass(MinecraftServer server) {
        for (Map.Entry<UUID, Set<RouteId>> before : sent.entrySet()) {
            Set<RouteId> now = current.getOrDefault(before.getKey(), Set.of());
            ServerPlayer player = server.getPlayerList().getPlayer(before.getKey());
            if (player == null) {
                continue;
            }
            for (RouteId id : before.getValue()) {
                if (!now.contains(id)) {
                    Network.send(player, new GhostRemovePayload(id.value()));
                }
            }
        }
        sent = current;
    }

    void forget(UUID player) {
        sent.remove(player);
        current.remove(player);
    }

    void removeAll(MinecraftServer server) {
        for (Map.Entry<UUID, Set<RouteId>> e : sent.entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
            if (player != null) {
                for (RouteId id : e.getValue()) {
                    Network.send(player, new GhostRemovePayload(id.value()));
                }
            }
        }
        clear();
    }

    void clear() {
        sent = new HashMap<>();
        current = new HashMap<>();
    }
}
