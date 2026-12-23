package io.github.blaublue1303.aeroghosttransit.logic;

import java.util.Locale;
import java.util.regex.Pattern;

/** The distance rules, without any Minecraft or AAL types (unit tested). */
public final class LodPolicy {
    private LodPolicy() {
    }

    /**
     * Distance below which a player brings the ship back. After the ship was unloaded again while a player was near,
     * the player has to come {@code hysteresis} blocks closer.
     */
    public static double materializeLimit(double materializeDistance, double hysteresis, boolean nearAfterUnload) {
        return nearAfterUnload ? Math.max(0.0D, materializeDistance - hysteresis) : materializeDistance;
    }

    /**
     * New value of the "unloaded again while a player was near" flag.
     *
     * @param wasLoaded     the ship was loaded at the last check
     * @param loaded        the ship is loaded now
     * @param nearest       distance of the nearest player, {@code Double.POSITIVE_INFINITY} if none
     */
    public static boolean nearAfterUnload(boolean current, boolean wasLoaded, boolean loaded, double nearest,
            double materializeDistance, double hysteresis) {
        if (nearest >= materializeDistance + hysteresis) {
            return false;
        }
        if (wasLoaded && !loaded) {
            return true;
        }
        return current;
    }

    /**
     * Whether a player at {@code distance} gets the black box. Players close to a loaded ship see the real one; the
     * client also hides the box itself as soon as it knows the real sub-level.
     */
    public static boolean ghostRecipient(double distance, boolean shipLoaded, double materializeDistance,
            double ghostDistance) {
        if (distance > ghostDistance) {
            return false;
        }
        return !(shipLoaded && distance < materializeDistance);
    }

    /**
     * Closest distance between a player and the ship if the ship flies on for {@code ticks} ticks at its current
     * velocity (blocks per tick). With 0 ticks this is the plain distance.
     */
    public static double approachDistance(double px, double py, double pz, double x, double y, double z, double vx,
            double vy, double vz, double ticks) {
        double dx = px - x;
        double dy = py - y;
        double dz = pz - z;
        double speedSq = vx * vx + vy * vy + vz * vz;
        double t = speedSq < 1.0E-9D ? 0.0D : (dx * vx + dy * vy + dz * vz) / speedSq;
        t = Math.max(0.0D, Math.min(Math.max(0.0D, ticks), t));
        dx -= vx * t;
        dy -= vy * t;
        dz -= vz * t;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Whether an unloaded ship should be brought back now. A ship that was just unloaded near a player only counts the
     * real distance (minus the hysteresis); otherwise a ship flying towards a player is brought back a bit earlier.
     */
    public static boolean wantRestore(double nearest, double approach, boolean nearAfterUnload, boolean justUnloaded,
            double materializeDistance, double hysteresis) {
        if (nearest < materializeLimit(materializeDistance, hysteresis, nearAfterUnload)) {
            return true;
        }
        return !nearAfterUnload && !justUnloaded && approach < materializeDistance;
    }

    /** Route name check for the {@code excludedRoutes} list: upper/lower case is ignored, {@code *} matches anything. */
    public static boolean nameMatches(String name, Iterable<? extends String> patterns) {
        String n = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        for (String pattern : patterns) {
            String[] parts = pattern.trim().toLowerCase(Locale.ROOT).split("\\*", -1);
            StringBuilder regex = new StringBuilder();
            for (int i = 0; i < parts.length; i++) {
                regex.append(i == 0 ? "" : ".*").append(Pattern.quote(parts[i]));
            }
            if (n.matches(regex.toString())) {
                return true;
            }
        }
        return false;
    }
}
