package io.github.blaublue1303.aeroghosttransit.aal;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;

/**
 * Decides once whether the mod can work with the installed Automated Logistics. Checks the version and then every
 * AAL name this mod uses (methods, field, both mixin hooks). If anything is missing the mod switches itself off and
 * says why in the log; the game keeps running with plain AAL behaviour.
 */
public final class AalCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String MIN_VERSION = "0.6.2";
    /** Versions whose source was checked by hand. Newer ones are used if every name check passes. */
    public static final List<String> CHECKED_VERSIONS = List.of("0.6.2", "0.7.0");

    private static Boolean active;
    private static String status = "not checked yet";
    private static String aalVersion = "-";

    private AalCompat() {
    }

    public static boolean active() {
        if (active == null) {
            check();
        }
        return active;
    }

    public static String status() {
        active();
        return status;
    }

    public static String aalVersion() {
        return aalVersion;
    }

    private static synchronized void check() {
        if (active != null) {
            return;
        }
        Optional<String> version = ModList.get().getModContainerById(AalMixinPlugin.AAL_MOD_ID)
                .map(c -> c.getModInfo().getVersion().toString());
        if (version.isEmpty()) {
            off("Create Aeronautics: Automated Logistics is not installed");
            return;
        }
        aalVersion = version.get();
        ArtifactVersion installed = new DefaultArtifactVersion(aalVersion);
        if (installed.compareTo(new DefaultArtifactVersion(MIN_VERSION)) < 0) {
            off("Automated Logistics " + aalVersion + " is too old, " + MIN_VERSION + " or newer is needed");
            return;
        }
        List<String> missing = new ArrayList<>();
        try {
            checkNames(missing);
        } catch (Throwable t) {
            missing.add(t.toString());
        }
        if (!missing.isEmpty()) {
            off("Automated Logistics " + aalVersion + " does not match this mod (missing: " + String.join(", ", missing)
                    + ")");
            return;
        }
        active = true;
        if (CHECKED_VERSIONS.contains(aalVersion)) {
            status = "active (Automated Logistics " + aalVersion + ")";
            LOGGER.info("Aero Ghost Transit: {}", status);
        } else {
            status = "active (Automated Logistics " + aalVersion + ", not tested with this version, all names match)";
            LOGGER.warn("Aero Ghost Transit: {}", status);
        }
    }

    /** Switches off after an unexpected error while running (the game keeps going with plain AAL behaviour). */
    public static synchronized void disableAtRuntime(String reason) {
        if (Boolean.FALSE.equals(active)) {
            return;
        }
        off("unexpected error: " + reason);
    }

    private static void off(String reason) {
        active = false;
        status = "OFF: " + reason;
        LOGGER.error("Aero Ghost Transit is switched off: {}. Automated Logistics works as without this mod.", reason);
    }

    private static void checkNames(List<String> missing) throws ClassNotFoundException {
        String pkg = "net.sprocketgames.create_aeronautics_automated_logistics.";
        Class<?> service = Class.forName(pkg + "service.VehicleRoutePlaybackService");
        Class<?> playback = Class.forName(pkg + "service.VehicleRoutePlaybackService$ActivePlayback");
        method(service, "tickUnloadedTransit", missing, ServerLevel.class, Optional.class, playback);
        method(service, "tryMaterializeUnloadedShip", missing, ServerLevel.class, playback, boolean.class);
        try {
            service.getDeclaredField("activePlaybacks");
        } catch (NoSuchFieldException e) {
            missing.add("VehicleRoutePlaybackService.activePlaybacks");
        }
        for (String name : List.of("route", "controller", "guidancePosition", "guidanceRotation",
                "restoreCatchPosition", "restoreCatchRotation", "isRestoring", "isUnloadedTransit", "isWaiting",
                "requiresStationContext", "requiresDockLock", "isDockQueueHeld", "isPaused", "targetIndex")) {
            method(playback, name, missing);
        }
        method(playback, "awaitingMaterialization", missing, boolean.class);
        Class<?> forceLoad = Class.forName(pkg + "service.SableSubLevelForceLoadService");
        method(forceLoad, "releaseDockStop", missing, ServerLevel.class, Class.forName(pkg + "route.Route"), String.class);
        Class<?> resultType = Class.forName(pkg + "service.ShipMaterializationService$MaterializationResultType");
        for (String constant : List.of("STORED_BODY_AMBIGUOUS", "STORED_BODY_CORRUPT")) {
            boolean found = false;
            for (Object c : resultType.getEnumConstants()) {
                found |= ((Enum<?>) c).name().equals(constant);
            }
            if (!found) {
                missing.add("MaterializationResultType." + constant);
            }
        }
        if (!TransitController.serviceAccessorApplied()) {
            missing.add("mixin PlaybackServiceAccessor");
        }
        if (!AalMixinPlugin.unloadedTickHooked()) {
            missing.add("mixin hook in tickUnloadedTransit");
        }
        if (!AalMixinPlugin.resultHooked()) {
            // not fatal: without it AMBIGUOUS/CORRUPT cannot be told apart, so repeated failures block instead
            LOGGER.warn("Aero Ghost Transit: result hook in tryMaterializeUnloadedShip not found ({}); after {} failed "
                    + "restores in a row a route is left alone", AalMixinPlugin.resultDiagnostic(),
                    TransitController.MAX_FAILED_ATTEMPTS);
        }
        if (TransitController.tryMaterializeMethod() == null) {
            missing.add("VehicleRoutePlaybackService.tryMaterializeUnloadedShip (reflection)");
        }
    }

    private static void method(Class<?> owner, String name, List<String> missing, Class<?>... params) {
        try {
            Method m = owner.getDeclaredMethod(name, params);
            if (m == null) {
                missing.add(owner.getSimpleName() + "." + name);
            }
        } catch (NoSuchMethodException e) {
            missing.add(owner.getSimpleName() + "." + name);
        }
    }
}
