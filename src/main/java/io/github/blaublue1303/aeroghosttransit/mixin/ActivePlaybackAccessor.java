package io.github.blaublue1303.aeroghosttransit.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.world.phys.Vec3;
import net.sprocketgames.create_aeronautics_automated_logistics.route.Route;
import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteRotation;
import net.sprocketgames.create_aeronautics_automated_logistics.vehicle.VehicleController;

/**
 * Calls the private methods of AAL's {@code ActivePlayback}. Every name here was checked in the AAL source
 * (0.6.2, commit 6edb740, and 0.7.0); {@link io.github.blaublue1303.aeroghosttransit.aal.AalCompat} checks them
 * again at start.
 */
@Mixin(targets = "net.sprocketgames.create_aeronautics_automated_logistics.service.VehicleRoutePlaybackService$ActivePlayback", remap = false)
public interface ActivePlaybackAccessor {
    @Invoker("route")
    Route aeroghost$route();

    /** The cached controller (no refresh, no lookup). Check isLoaded and isAssembled before use. */
    @Invoker("controller")
    VehicleController aeroghost$controller();

    @Invoker("guidancePosition")
    Vec3 aeroghost$guidancePosition();

    @Invoker("guidanceRotation")
    Optional<RouteRotation> aeroghost$guidanceRotation();

    /** Guidance pose while flying, the target point while waiting at a stop. This is where AAL restores the ship. */
    @Invoker("restoreCatchPosition")
    Vec3 aeroghost$restoreCatchPosition();

    @Invoker("restoreCatchRotation")
    Optional<RouteRotation> aeroghost$restoreCatchRotation();

    @Invoker("isRestoring")
    boolean aeroghost$isRestoring();

    @Invoker("isUnloadedTransit")
    boolean aeroghost$isUnloadedTransit();

    @Invoker("isWaiting")
    boolean aeroghost$isWaiting();

    @Invoker("requiresStationContext")
    boolean aeroghost$requiresStationContext();

    @Invoker("requiresDockLock")
    boolean aeroghost$requiresDockLock();

    @Invoker("isDockQueueHeld")
    boolean aeroghost$isDockQueueHeld();

    @Invoker("isPaused")
    boolean aeroghost$isPaused();

    /** Setter. Our own retry calls must not leave this flag set when no restore is really running. */
    @Invoker("awaitingMaterialization")
    void aeroghost$awaitingMaterialization(boolean awaiting);

    @Invoker("targetIndex")
    int aeroghost$targetIndex();
}
