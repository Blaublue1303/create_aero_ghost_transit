package io.github.blaublue1303.aeroghosttransit.logic;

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
}
