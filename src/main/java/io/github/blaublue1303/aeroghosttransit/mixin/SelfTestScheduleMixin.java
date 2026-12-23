package io.github.blaublue1303.aeroghosttransit.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.sprocketgames.create_aeronautics_automated_logistics.service.VehicleRoutePlaybackService;

/**
 * Only applied in the CI self test ({@code -Daeroghosttransit.selftest=true}, see {@code AalMixinPlugin}): AAL pauses
 * routes that do not belong to a schedule. The test starts its route directly, so that check is skipped there.
 */
@Mixin(value = VehicleRoutePlaybackService.class, remap = false)
public abstract class SelfTestScheduleMixin {
    @Inject(method = "holdUnscheduledPlaybacks", at = @At("HEAD"), cancellable = true)
    private void aeroghost$keepTestRoute(CallbackInfo ci) {
        ci.cancel();
    }
}
