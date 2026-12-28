package io.github.blaublue1303.aeroghosttransit.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import io.github.blaublue1303.aeroghosttransit.aal.TransitController;

/**
 * AAL waits 20 ticks after it first notices that Sable holds a stored ship, so that Sable can finish unloading it. It
 * only notices when it is asked to bring the ship back, and a ship at 120 m/s flies 120 blocks in that time. Ships that
 * were unloaded more than 20 ticks before do not need to wait again.
 */
@Mixin(targets = "net.sprocketgames.create_aeronautics_automated_logistics.service.ShipMaterializationService$MaterializationLifecycle", remap = false)
public abstract class MaterializationLifecycleMixin {
    @Inject(method = "shouldDelayHeldBodyConsumption", at = @At("HEAD"), cancellable = true)
    private void aeroghost$alreadyWaited(CallbackInfoReturnable<Boolean> cir) {
        if (TransitController.restoringLongUnloadedShip()) {
            cir.setReturnValue(false);
        }
    }
}
