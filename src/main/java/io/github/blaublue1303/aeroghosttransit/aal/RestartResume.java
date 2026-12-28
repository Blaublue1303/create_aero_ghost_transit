package io.github.blaublue1303.aeroghosttransit.aal;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import io.github.blaublue1303.aeroghosttransit.Config;
import io.github.blaublue1303.aeroghosttransit.logic.LodPolicy;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Unit;
import net.minecraft.world.level.ChunkPos;
import net.sprocketgames.create_aeronautics_automated_logistics.route.Route;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteId;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteNbtSerializer;
import net.sprocketgames.create_aeronautics_automated_logistics.service.StationChunkLoadingService;

/**
 * After a server restart AAL keeps a route waiting until the ship is live again, and it only brings the ship back when
 * the chunk of its next route point is loaded. A ship that was in the middle of nowhere would stand still until a
 * player happens to come by exactly there. This loads that chunk for a few seconds; AAL does the rest itself, the ship
 * is unloaded again when it leaves the chunk, and the route goes on.
 */
final class RestartResume {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int CHECK_EVERY_TICKS = 20;
    /** The chunk is let go by Minecraft itself this long after the last request, nothing is saved. */
    private static final TicketType<Unit> TICKET = TicketType.create("aeroghosttransit_resume",
            Comparator.comparingInt(Unit::ordinal), 5 * CHECK_EVERY_TICKS);
    /** Ticket radius: the ship's chunk and its neighbours tick entities, so that longer ships fit. */
    private static final int RADIUS = 3;
    private static final int ROUTES_AT_ONCE = 4;
    private static final int GIVE_UP_TICKS = 600;
    private static final int TRY_AGAIN_TICKS = 6000;

    private record Target(Route route, BlockPos pos) {
    }

    private static final class Try {
        final Optional<Target> target;
        long since;

        Try(Optional<Target> target, long since) {
            this.target = target;
            this.since = since;
        }
    }

    private final Map<RouteId, Try> tries = new HashMap<>();

    void tick(MinecraftServer server, long serverTick) {
        if (serverTick % CHECK_EVERY_TICKS != 0 || !Config.RESUME_AFTER_RESTART.get()) {
            return;
        }
        Map<RouteId, CompoundTag> pending = Playback.pendingAfterRestart();
        tries.keySet().retainAll(pending.keySet());
        if (pending.isEmpty() || !StationChunkLoadingService.isStartupRestoreReady()) {
            return;
        }
        int active = 0;
        for (Map.Entry<RouteId, CompoundTag> e : List.copyOf(pending.entrySet())) {
            if (active >= ROUTES_AT_ONCE) {
                return;
            }
            Try t = tries.get(e.getKey());
            if (t == null) {
                t = new Try(target(e.getValue()), serverTick);
                tries.put(e.getKey(), t);
                t.target.ifPresent(target -> LOGGER.info("Aero Ghost Transit: route {} waits since the restart, "
                        + "loading the chunk at {} for a moment", target.route.name(), target.pos.toShortString()));
            }
            long age = serverTick - t.since;
            if (age > TRY_AGAIN_TICKS) {
                t.since = serverTick;
                age = 0;
            }
            if (t.target.isEmpty() || age > GIVE_UP_TICKS) {
                continue;
            }
            Target target = t.target.get();
            ServerLevel level = server.getLevel(target.route.dimension());
            if (level != null) {
                level.getChunkSource().addRegionTicket(TICKET, new ChunkPos(target.pos), RADIUS, Unit.INSTANCE);
                active++;
            }
        }
    }

    /** The place where AAL will bring the ship back: the next point of its route. */
    private static Optional<Target> target(CompoundTag playback) {
        Optional<Route> route = RouteNbtSerializer.read(playback.getCompound("route"));
        int index = playback.getInt("targetIndex");
        if (route.isEmpty() || !Playback.isAirship(route.get()) || index < 0 || index >= route.get().points().size()
                || LodPolicy.nameMatches(route.get().name(), Config.EXCLUDED_ROUTES.get())) {
            return Optional.empty();
        }
        return Optional.of(new Target(route.get(), BlockPos.containing(route.get().points().get(index).position())));
    }

    /** Routes that wait for their ship since the restart. */
    static int waiting() {
        return Playback.pendingAfterRestart().size();
    }

    void clear() {
        tries.clear();
    }
}
