package io.github.blaublue1303.aeroghosttransit.aal;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.create_aeronautics_automated_logistics.route.Route;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteId;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteRotation;
import net.sprocketgames.create_aeronautics_automated_logistics.service.AutomatedLogisticsServices;
import net.sprocketgames.create_aeronautics_automated_logistics.service.VehicleRoutePlaybackService;
import net.sprocketgames.create_aeronautics_automated_logistics.vehicle.VehicleController;

/**
 * View of one private {@code ActivePlayback} of Automated Logistics. All access goes through reflection, so one jar
 * works with every AAL version that has the names below; {@link AalCompat} calls {@link #resolve} once at start and
 * switches the mod off if a required name is missing.
 *
 * <p>Checked in the AAL jars 0.5.0, 0.5.1, 0.5.2, 0.6.0, 0.6.1, 0.6.2 and 0.7.0. Differences: the "awaiting
 * materialization" flag exists since 0.6.2 and the transport mode (Simurail trains) since 0.6.0.
 */
final class Playback {
    private static final String PKG = "net.sprocketgames.create_aeronautics_automated_logistics.";
    private static final List<String> REQUIRED = List.of("route", "controller", "restoreCatchPosition",
            "restoreCatchRotation", "isRestoring", "isUnloadedTransit", "isWaiting", "requiresStationContext",
            "requiresDockLock", "isDockQueueHeld", "isPaused");

    private static final Map<String, Method> METHODS = new HashMap<>();
    private static Method setAwaiting;
    private static Method transportMode;
    private static Method tryMaterialize;
    private static Field cooldown;
    private static Field pendingPlaybacks;
    private static Field activePlaybacks;

    private final Object raw;

    Playback(Object raw) {
        this.raw = raw;
    }

    /** Looks up every name; adds the missing required ones to {@code missing}. */
    static void resolve(List<String> missing) throws ClassNotFoundException {
        Class<?> service = Class.forName(PKG + "service.VehicleRoutePlaybackService");
        Class<?> playback = Class.forName(PKG + "service.VehicleRoutePlaybackService$ActivePlayback");
        for (String name : REQUIRED) {
            Method m = find(playback, name);
            if (m == null) {
                missing.add("ActivePlayback." + name);
            } else {
                METHODS.put(name, m);
            }
        }
        setAwaiting = find(playback, "awaitingMaterialization", boolean.class);
        transportMode = find(Route.class, "transportMode");
        tryMaterialize = find(service, "tryMaterializeUnloadedShip", ServerLevel.class, playback, boolean.class);
        if (tryMaterialize == null) {
            missing.add("VehicleRoutePlaybackService.tryMaterializeUnloadedShip");
        }
        if (find(service, "tickUnloadedTransit", ServerLevel.class, Optional.class, playback) == null) {
            missing.add("VehicleRoutePlaybackService.tickUnloadedTransit");
        }
        try {
            cooldown = playback.getDeclaredField("unloadedMaterializeCooldownTicks");
            cooldown.setAccessible(true);
        } catch (NoSuchFieldException | RuntimeException e) {
            cooldown = null; // not needed, the ship only comes back a bit later
        }
        try {
            pendingPlaybacks = service.getDeclaredField("pendingRuntimePlaybacks");
            pendingPlaybacks.setAccessible(true);
        } catch (NoSuchFieldException | RuntimeException e) {
            pendingPlaybacks = null; // not needed, routes then wait after a restart as in AAL alone
        }
        try {
            activePlaybacks = service.getDeclaredField("activePlaybacks");
            activePlaybacks.setAccessible(true);
        } catch (NoSuchFieldException | RuntimeException e) {
            missing.add("VehicleRoutePlaybackService.activePlaybacks");
        }
    }

    private static Method find(Class<?> owner, String name, Class<?>... params) {
        try {
            Method m = owner.getDeclaredMethod(name, params);
            m.setAccessible(true);
            return m;
        } catch (NoSuchMethodException | RuntimeException e) {
            return null;
        }
    }

    /** AAL's live map of running playbacks, values are {@code ActivePlayback}. */
    @SuppressWarnings("unchecked")
    static Map<RouteId, Object> all() {
        try {
            return (Map<RouteId, Object>) activePlaybacks.get(AutomatedLogisticsServices.PLAYBACK);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("activePlaybacks not readable", e);
        }
    }

    /** Routes AAL has read from disk but whose ship is not live yet, with their saved data. Read only. */
    @SuppressWarnings("unchecked")
    static Map<RouteId, CompoundTag> pendingAfterRestart() {
        if (pendingPlaybacks == null) {
            return Map.of();
        }
        try {
            return (Map<RouteId, CompoundTag>) pendingPlaybacks.get(AutomatedLogisticsServices.PLAYBACK);
        } catch (IllegalAccessException e) {
            return Map.of();
        }
    }

    /** False for Simurail trains (AAL 0.6.0 and newer). Older versions only have airships. */
    static boolean isAirship(Route route) {
        if (transportMode == null) {
            return true;
        }
        return invoke(transportMode, route) instanceof Enum<?> mode && "AIRSHIP".equals(mode.name());
    }

    private static Object invoke(Method method, Object target, Object... args) {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(method.getName() + " failed: " + e.getCause(), e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(method.getName() + " not accessible", e);
        }
    }

    private Object get(String name) {
        return invoke(METHODS.get(name), raw);
    }

    private boolean is(String name) {
        return (Boolean) get(name);
    }

    /** Asks AAL to bring the ship back now. Result: name of AAL's private enum (MATERIALIZED, PENDING, FAILED). */
    String tryMaterialize(VehicleRoutePlaybackService service, ServerLevel level) {
        Object outcome = invoke(tryMaterialize, service, level, raw, false);
        return outcome instanceof Enum<?> e ? e.name() : String.valueOf(outcome);
    }

    /**
     * AAL tries at most every 20 calls, and counts calls instead of ticks: a counter left over from the last try long
     * ago would delay the ship. Only call this if the last try was at least 20 ticks ago.
     */
    void clearCooldown() {
        if (cooldown != null) {
            try {
                cooldown.setInt(raw, 0);
            } catch (IllegalAccessException e) {
                cooldown = null;
            }
        }
    }

    Route route() {
        return (Route) get("route");
    }

    /** The cached controller (no refresh, no lookup). Check isLoaded and isAssembled before use. */
    VehicleController controller() {
        return (VehicleController) get("controller");
    }

    /** Guidance pose while flying, the target point while waiting at a stop. This is where AAL restores the ship. */
    Vec3 restoreCatchPosition() {
        return (Vec3) get("restoreCatchPosition");
    }

    @SuppressWarnings("unchecked")
    Optional<RouteRotation> restoreCatchRotation() {
        return (Optional<RouteRotation>) get("restoreCatchRotation");
    }

    boolean isRestoring() {
        return is("isRestoring");
    }

    boolean isUnloadedTransit() {
        return is("isUnloadedTransit");
    }

    boolean isWaiting() {
        return is("isWaiting");
    }

    boolean requiresStationContext() {
        return is("requiresStationContext");
    }

    boolean requiresDockLock() {
        return is("requiresDockLock");
    }

    boolean isDockQueueHeld() {
        return is("isDockQueueHeld");
    }

    boolean isPaused() {
        return is("isPaused");
    }

    /** Clears AAL's saved "a restore is running" flag. Versions before 0.6.2 have no such flag, nothing to clear. */
    void clearAwaitingMaterialization() {
        if (setAwaiting != null) {
            invoke(setAwaiting, raw, false);
        }
    }
}
