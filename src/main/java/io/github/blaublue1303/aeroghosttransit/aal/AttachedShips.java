package io.github.blaublue1303.aeroghosttransit.aal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;

import io.github.blaublue1303.aeroghosttransit.Config;
import io.github.blaublue1303.aeroghosttransit.logic.RigidMove;
import io.github.blaublue1303.aeroghosttransit.logic.ShipPart;

import net.minecraft.world.phys.Vec3;

/**
 * Bodies attached to a ship: coupled cars, turning parts of bearings, bodies on ropes and springs. Sable stores each as
 * its own sub-level and loads them together, at the place where the ship was unloaded. AAL then teleports only the body
 * with the transponder to its place on the route ({@code SableSubLevelVehicleController.relocate}), so everything
 * attached would stay behind, possibly thousands of blocks away. {@code VehicleRelocateMixin} calls
 * {@link #beforeRelocate} and {@link #afterRelocate} to move them along.
 */
public final class AttachedShips {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Smaller corrections are left to the joints, as in AAL alone. */
    private static final double MIN_MOVE = 1.0D;
    private static final double MIN_DEGREES = 10.0D;

    /** Sub-levels that were loaded before the restore that is running right now, else null. */
    private static Set<UUID> loadedBefore;
    /** For the self test: bodies moved along so far and how far the last one would have been left behind. */
    static int movedForTest;
    static double lastDistanceForTest;

    private AttachedShips() {
    }

    /** State between the two halves of one relocate call. */
    public record Pending(ServerSubLevel ship, Vector3d position, Quaterniond rotation, List<ServerSubLevel> attached) {
    }

    static void beginRestore(ServerSubLevelContainer container) {
        loadedBefore = new HashSet<>();
        for (ServerSubLevel s : container.getAllSubLevels()) {
            loadedBefore.add(s.getUniqueId());
        }
    }

    static void endRestore() {
        loadedBefore = null;
    }

    /** @return what {@link #afterRelocate} needs, or null if nothing is attached */
    public static Pending beforeRelocate(ServerSubLevel ship) {
        if (!Config.MOVE_ATTACHED_SHIPS.get() || !AalCompat.active()) {
            return null;
        }
        try {
            List<ServerSubLevel> attached = attached(ship);
            if (loadedBefore != null) {
                // whatever Sable just loaded together with the ship, e.g. cargo lying in it
                for (ServerSubLevel s : SubLevelContainer.getContainer(ship.getLevel()).getAllSubLevels()) {
                    if (s != ship && !s.isRemoved() && !loadedBefore.contains(s.getUniqueId()) && !attached.contains(s)
                            && !TransitController.isRouteVehicle(s.getUniqueId())) {
                        attached.add(s);
                    }
                }
            }
            if (attached.isEmpty()) {
                return null;
            }
            Pose3dc pose = ship.logicalPose();
            return new Pending(ship, new Vector3d(pose.position()), new Quaterniond(pose.orientation()), attached);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("Aero Ghost Transit: could not look up what is attached to ship {}", ship.getUniqueId(), e);
            return null;
        }
    }

    public static void afterRelocate(Pending before) {
        try {
            Pose3dc now = before.ship.logicalPose();
            RigidMove move = new RigidMove(before.position, before.rotation, now.position(), now.orientation());
            if (move.distance() < MIN_MOVE && move.degrees() < MIN_DEGREES) {
                return;
            }
            for (ServerSubLevel s : before.attached) {
                RigidBodyHandle handle = RigidBodyHandle.of(s);
                if (handle == null || !handle.isValid()) {
                    continue;
                }
                Pose3dc pose = s.logicalPose();
                // like AAL for the ship itself: stop, then teleport
                handle.addLinearAndAngularVelocity(handle.getLinearVelocity(new Vector3d()).negate(),
                        handle.getAngularVelocity(new Vector3d()).negate());
                handle.teleport(move.position(pose.position()), move.rotation(pose.orientation()));
                movedForTest++;
                lastDistanceForTest = move.distance();
            }
            LOGGER.debug("Aero Ghost Transit: moved {} attached bodies along with ship {} ({} blocks)",
                    before.attached.size(), before.ship.getUniqueId(), Math.round(move.distance()));
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("Aero Ghost Transit: could not move what is attached to ship {}", before.ship.getUniqueId(), e);
        }
    }

    /** Everything joined to this ship, without ships that fly their own route. */
    static List<ServerSubLevel> attached(ServerSubLevel ship) {
        List<ServerSubLevel> out = new ArrayList<>();
        for (SubLevel s : SubLevelHelper.getConnectedChain(ship)) {
            if (s != ship && s instanceof ServerSubLevel body && !body.isRemoved()
                    && !TransitController.isRouteVehicle(body.getUniqueId())) {
                out.add(body);
            }
        }
        return out;
    }

    /** Corner of the plot, the centre of the part frame (it does not move when blocks are added inside). */
    static Vec3 partAnchor(BoundingBox3ic plot) {
        return new Vec3(plot.minX(), plot.minY(), plot.minZ());
    }

    /** Where the attached bodies sit in the frame of the ship, sorted by id. */
    static List<ShipPart> arrangement(ServerSubLevel ship, Vec3 anchor, List<ServerSubLevel> attached) {
        List<ShipPart> parts = new ArrayList<>();
        Pose3dc shipPose = ship.logicalPose();
        for (ServerSubLevel s : attached) {
            BoundingBox3ic plot = s.getPlot() == null ? null : s.getPlot().getBoundingBox();
            if (plot == null) {
                continue;
            }
            Pose3dc pose = s.logicalPose();
            Vec3 at = shipPose.transformPositionInverse(pose.transformPosition(partAnchor(plot))).subtract(anchor);
            Quaterniond q = new Quaterniond(shipPose.orientation()).conjugate().mul(pose.orientation()).normalize();
            ShipPart part = new ShipPart(s.getUniqueId(), (float) at.x, (float) at.y, (float) at.z, (float) q.x,
                    (float) q.y, (float) q.z, (float) q.w);
            if (part.isSane()) {
                parts.add(part);
            }
        }
        parts.sort(Comparator.comparing(ShipPart::id));
        return List.copyOf(parts.subList(0, Math.min(parts.size(), ShipPart.MAX_PARTS)));
    }
}
