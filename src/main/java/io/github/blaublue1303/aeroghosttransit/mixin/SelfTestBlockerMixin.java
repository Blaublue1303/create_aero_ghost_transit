package io.github.blaublue1303.aeroghosttransit.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.sprocketgames.create_aeronautics_automated_logistics.service.AirshipScheduleExecutionService;

/**
 * Only applied in the CI self test, like {@link SelfTestScheduleMixin}: after a restart AAL pauses a route without a
 * schedule. The test route has none.
 */
@Mixin(value = AirshipScheduleExecutionService.class, remap = false)
public abstract class SelfTestBlockerMixin {
    @Inject(method = "playbackBlocker", at = @At("HEAD"), cancellable = true)
    private void aeroghost$testRouteNeedsNoSchedule(CallbackInfoReturnable<Optional<?>> cir) {
        cir.setReturnValue(Optional.empty());
    }
}
