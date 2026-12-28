package io.github.blaublue1303.aeroghosttransit.aal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.joml.Quaterniond;

import io.github.blaublue1303.aeroghosttransit.Config;
import io.github.blaublue1303.aeroghosttransit.logic.GhostBox;
import io.github.blaublue1303.aeroghosttransit.logic.LodPolicy;
import io.github.blaublue1303.aeroghosttransit.logic.ShapeGrid;
import io.github.blaublue1303.aeroghosttransit.logic.ShipPart;
import io.github.blaublue1303.aeroghosttransit.net.GhostPartsPayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostPayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostRemovePayload;
import io.github.blaublue1303.aeroghosttransit.net.GhostShapePayload;
import io.github.blaublue1303.aeroghosttransit.net.Network;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteId;

/**
 * Sends the distant ships to the players in range, once per update interval (plus an extra update when a ship does
 * not move the way the client expects, see {@code GhostSendPolicy}), and a remove packet to players that are no
 * longer in range (or in another dimension, or the route ended). With more ships in range than
 * {@code maxGhostsPerPlayer} a player gets the nearest ones.
 */
final class GhostBroadcaster {
    /** At most this many ship shapes per player and pass, so joining a huge network does not send them all at once. */
    private static final int SHAPES_PER_PASS = 4;

    /** One ship at one moment. */
    record Offer(ServerLevel level, RouteId routeId, Optional<UUID> vehicleId, Vec3 pos, Quaterniond rot, GhostBox box,
            Vec3 velocity, boolean loaded, int interval, TransitController.RouteState state) {
        GhostPayload payload() {
            return new GhostPayload(routeId.value(), vehicleId, pos.x, pos.y, pos.z, (float) rot.x, (float) rot.y,
                    (float) rot.z, (float) rot.w, (float) box.minX(), (float) box.minY(), (float) box.minZ(),
                    (float) box.maxX(), (float) box.maxY(), (float) box.maxZ(), (float) velocity.x,
                    (float) velocity.y, (float) velocity.z, interval);
        }
    }

    private Map<UUID, Set<RouteId>> sent = new HashMap<>();
    private final Map<UUID, Map<UUID, ShapeGrid>> sentShapes = new HashMap<>();
    private final Map<UUID, Map<UUID, List<ShipPart>>> sentParts = new HashMap<>();
    private final List<Offer> offers = new ArrayList<>();

    void beginPass() {
        offers.clear();
    }

    /** Collects one ship for this pass; it is sent in {@link #endPass}. */
    void offer(Offer offer) {
        offers.add(offer);
    }

    /** Extra update between two passes, only for players that already have this ship. */
    void sendNow(Offer offer) {
        GhostPayload payload = null;
        for (ServerPlayer player : offer.level.players()) {
            if (sent.getOrDefault(player.getUUID(), Set.of()).contains(offer.routeId)) {
                if (payload == null) {
                    payload = offer.payload();
                }
                Network.send(player, payload);
            }
        }
    }

    void endPass(MinecraftServer server) {
        double materialize = Config.MATERIALIZE_DISTANCE.get();
        double ghost = Config.GHOST_DISTANCE.get();
        int limit = Config.MAX_GHOSTS_PER_PLAYER.get();
        boolean shapes = Config.SHAPE_RESOLUTION.get() > 0;
        Map<UUID, Set<RouteId>> current = new HashMap<>();
        Map<Offer, GhostPayload> payloads = new HashMap<>();
        offers.forEach(o -> o.state.ghostRecipients = 0);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Set<RouteId> before = sent.getOrDefault(player.getUUID(), Set.of());
            Set<RouteId> now = new HashSet<>();
            if (!offers.isEmpty() && Network.canReceive(player, GhostPayload.TYPE)) {
                List<Offer> inRange = new ArrayList<>();
                for (Offer o : offers) {
                    if (o.level == player.level() && LodPolicy.ghostRecipient(Math.sqrt(player.distanceToSqr(o.pos)),
                            o.loaded, materialize, ghost)) {
                        inRange.add(o);
                    }
                }
                if (inRange.size() > limit) {
                    inRange.sort(Comparator.comparingDouble(o -> player.distanceToSqr(o.pos)));
                    inRange = inRange.subList(0, limit);
                }
                int newShapes = 0;
                for (Offer o : inRange) {
                    if (shapes && o.vehicleId.isPresent()) {
                        newShapes += sendShapes(server, player, o.vehicleId.get(), SHAPES_PER_PASS - newShapes);
                    }
                    Network.send(player, payloads.computeIfAbsent(o, Offer::payload));
                    o.state.ghostRecipients++;
                    now.add(o.routeId);
                }
            }
            for (RouteId id : before) {
                if (!now.contains(id)) {
                    Network.send(player, new GhostRemovePayload(id.value()));
                }
            }
            if (!now.isEmpty()) {
                current.put(player.getUUID(), now);
            }
        }
        sent = current;
        offers.clear();
    }

    /** Sends the shape of a ship and of everything attached to it. @return how many shapes were sent */
    private int sendShapes(MinecraftServer server, ServerPlayer player, UUID vehicle, int budget) {
        int count = budget > 0 && sendShape(server, player, vehicle) ? 1 : 0;
        List<ShipPart> parts = ShipShapes.get(server).parts(vehicle);
        if (!Network.canReceive(player, GhostPartsPayload.TYPE)) {
            return count;
        }
        Map<UUID, List<ShipPart>> known = sentParts.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
        if (known.getOrDefault(vehicle, List.of()) != parts) {
            known.put(vehicle, parts);
            Network.send(player, new GhostPartsPayload(vehicle, parts));
        }
        for (ShipPart part : parts) {
            if (count < budget && sendShape(server, player, part.id())) {
                count++;
            }
        }
        return count;
    }

    /** @return true if a shape was sent */
    private boolean sendShape(MinecraftServer server, ServerPlayer player, UUID vehicle) {
        ShapeGrid shape = ShipShapes.get(server).shape(vehicle);
        if (shape == null || !Network.canReceive(player, GhostShapePayload.TYPE)) {
            return false;
        }
        Map<UUID, ShapeGrid> known = sentShapes.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
        if (known.get(vehicle) == shape) {
            return false;
        }
        known.put(vehicle, shape);
        Network.send(player, new GhostShapePayload(vehicle, shape));
        return true;
    }

    void forget(UUID player) {
        sent.remove(player);
        sentShapes.remove(player);
        sentParts.remove(player);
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
        sentShapes.clear();
        sentParts.clear();
        offers.clear();
    }
}
