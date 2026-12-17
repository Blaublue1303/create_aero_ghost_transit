package io.github.blaublue1303.aeroghosttransit.client;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.joml.Quaterniond;

import io.github.blaublue1303.aeroghosttransit.logic.GhostBox;
import io.github.blaublue1303.aeroghosttransit.logic.GhostMotion;
import io.github.blaublue1303.aeroghosttransit.net.GhostPayload;

/** Boxes the client currently knows. Position: {@link GhostMotion}; rotation: glides to the newest one. */
public final class GhostClientState {
    /** Without a packet for this long, the box is removed. */
    public static final int TIMEOUT_TICKS = 40;

    private static final Map<UUID, Ghost> GHOSTS = new HashMap<>();
    /** Client test only: sees every update. */
    static Consumer<GhostPayload> testListener;

    private GhostClientState() {
    }

    public static final class Ghost {
        final UUID playbackId;
        final GhostMotion motion = new GhostMotion(true);
        Optional<UUID> vehicleId = Optional.empty();
        Quaterniond fromRot = new Quaterniond();
        Quaterniond toRot = new Quaterniond();
        GhostBox box = GhostBox.DEFAULT;
        int age;

        Ghost(UUID playbackId) {
            this.playbackId = playbackId;
        }

        public double[] position(float partialTick) {
            return motion.position(partialTick);
        }

        public Quaterniond rotation(float partialTick) {
            return new Quaterniond(fromRot).slerp(toRot, 1.0D - motion.blend(partialTick));
        }

        public GhostBox box() {
            return box;
        }

        public Optional<UUID> vehicleId() {
            return vehicleId;
        }
    }

    static void update(GhostPayload p) {
        Ghost g = GHOSTS.computeIfAbsent(p.playbackId(), Ghost::new);
        Quaterniond rot = new Quaterniond(p.qx(), p.qy(), p.qz(), p.qw());
        if (rot.lengthSquared() < 1.0E-8D) {
            rot.identity();
        }
        rot.normalize();
        // continue from the rotation drawn right now, so there is no jump
        g.fromRot = g.motion.hasPose() ? g.rotation(0.0F) : new Quaterniond(rot);
        g.toRot = rot;
        g.motion.update(p.x(), p.y(), p.z(), p.vx(), p.vy(), p.vz(), p.intervalTicks());
        GhostBox box = new GhostBox(p.minX(), p.minY(), p.minZ(), p.maxX(), p.maxY(), p.maxZ());
        g.box = box.isSane() ? box : GhostBox.DEFAULT;
        g.vehicleId = p.vehicleId();
        g.age = 0;
        Consumer<GhostPayload> listener = testListener;
        if (listener != null) {
            listener.accept(p);
        }
    }

    static void remove(UUID playbackId) {
        GHOSTS.remove(playbackId);
    }

    public static void clear() {
        GHOSTS.clear();
    }

    static Ghost get(UUID playbackId) {
        return GHOSTS.get(playbackId);
    }

    /** Client tick: move the boxes on and drop the ones without updates. */
    public static void tick() {
        GHOSTS.values().removeIf(g -> {
            g.motion.tick();
            return ++g.age > TIMEOUT_TICKS;
        });
    }

    public static Collection<Ghost> ghosts() {
        return GHOSTS.values();
    }
}
