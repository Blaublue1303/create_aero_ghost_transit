package io.github.blaublue1303.aeroghosttransit.client;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.joml.Quaterniond;

import io.github.blaublue1303.aeroghosttransit.logic.GhostBox;
import io.github.blaublue1303.aeroghosttransit.logic.Interpolation;
import io.github.blaublue1303.aeroghosttransit.net.GhostPayload;

/** Boxes the client currently knows, with the last two poses for smooth movement. */
public final class GhostClientState {
    /** Without a packet for this long, the box is removed. */
    public static final int TIMEOUT_TICKS = 40;

    private static final Map<UUID, Ghost> GHOSTS = new HashMap<>();

    private GhostClientState() {
    }

    public static final class Ghost {
        final UUID playbackId;
        Optional<UUID> vehicleId = Optional.empty();
        double fromX, fromY, fromZ, toX, toY, toZ;
        Quaterniond fromRot = new Quaterniond();
        Quaterniond toRot = new Quaterniond();
        GhostBox box = GhostBox.DEFAULT;
        int interval = 10;
        int age;
        boolean hasPose;

        Ghost(UUID playbackId) {
            this.playbackId = playbackId;
        }

        double t(float partialTick) {
            return Interpolation.progress(age + partialTick, interval);
        }

        public double x(float partialTick) {
            return Interpolation.lerp(fromX, toX, t(partialTick));
        }

        public double y(float partialTick) {
            return Interpolation.lerp(fromY, toY, t(partialTick));
        }

        public double z(float partialTick) {
            return Interpolation.lerp(fromZ, toZ, t(partialTick));
        }

        public Quaterniond rotation(float partialTick) {
            return new Quaterniond(fromRot).slerp(toRot, t(partialTick));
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
        if (g.hasPose) {
            // continue from where the box is drawn right now, so there is no jump
            double t = g.t(0.0F);
            g.fromX = Interpolation.lerp(g.fromX, g.toX, t);
            g.fromY = Interpolation.lerp(g.fromY, g.toY, t);
            g.fromZ = Interpolation.lerp(g.fromZ, g.toZ, t);
            g.fromRot = new Quaterniond(g.fromRot).slerp(g.toRot, t);
        } else {
            g.fromX = p.x();
            g.fromY = p.y();
            g.fromZ = p.z();
            g.fromRot = new Quaterniond(rot);
        }
        g.toX = p.x();
        g.toY = p.y();
        g.toZ = p.z();
        g.toRot = rot;
        GhostBox box = new GhostBox(p.minX(), p.minY(), p.minZ(), p.maxX(), p.maxY(), p.maxZ());
        g.box = box.isSane() ? box : GhostBox.DEFAULT;
        g.vehicleId = p.vehicleId();
        g.interval = Math.max(1, p.intervalTicks());
        g.age = 0;
        g.hasPose = true;
    }

    static void remove(UUID playbackId) {
        GHOSTS.remove(playbackId);
    }

    public static void clear() {
        GHOSTS.clear();
    }

    /** Client tick: age the boxes and drop the ones without updates. */
    public static void tick() {
        GHOSTS.values().removeIf(g -> ++g.age > TIMEOUT_TICKS);
    }

    public static Collection<Ghost> ghosts() {
        return GHOSTS.values();
    }
}
