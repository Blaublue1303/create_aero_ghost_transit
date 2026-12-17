package io.github.blaublue1303.aeroghosttransit.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import io.github.blaublue1303.aeroghosttransit.aal.MaterializationResults;
import io.github.blaublue1303.aeroghosttransit.aal.TransitController;

import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.create_aeronautics_automated_logistics.service.ShipMaterializationService;
import net.sprocketgames.create_aeronautics_automated_logistics.service.VehicleRoutePlaybackService;

/**
 * Hooks into AAL's playback.
 * <ul>
 * <li>{@code tickUnloadedTransit}: AAL runs this every tick while the ship's Sable sub-level is not loaded. Before it,
 * {@link TransitController} may ask AAL itself ({@code tryMaterializeUnloadedShip}) to bring the ship back because a
 * player is close. If that worked, AAL's unloaded tick is skipped for this one tick, because it would otherwise
 * cancel the restore catch AAL has just started.</li>
 * <li>{@code materializeStoredBodyAt} inside {@code tryMaterializeUnloadedShip}: remembers the exact result type
 * (AAL's method only returns materialized / pending / failed), so AMBIGUOUS and CORRUPT can be told apart.</li>
 * </ul>
 */
@Mixin(value = VehicleRoutePlaybackService.class, remap = false)
public abstract class PlaybackServiceMixin {
    @Inject(method = "tickUnloadedTransit", at = @At("HEAD"), cancellable = true)
    private void aeroghost$beforeUnloadedTransit(ServerLevel level, Optional<?> station, @Coerce Object activePlayback,
            CallbackInfoReturnable<Object> cir) {
        if (TransitController.beforeUnloadedTick((VehicleRoutePlaybackService) (Object) this, level, activePlayback)) {
            cir.setReturnValue(null);
        }
    }

    @WrapOperation(method = "tryMaterializeUnloadedShip", at = @At(value = "INVOKE",
            target = "Lnet/sprocketgames/create_aeronautics_automated_logistics/service/ShipMaterializationService;materializeStoredBodyAt(Lnet/sprocketgames/create_aeronautics_automated_logistics/service/ShipMaterializationService$MaterializationRequest;)Lnet/sprocketgames/create_aeronautics_automated_logistics/service/ShipMaterializationService$MaterializationResult;"))
    private ShipMaterializationService.MaterializationResult aeroghost$rememberResult(ShipMaterializationService service,
            ShipMaterializationService.MaterializationRequest request,
            Operation<ShipMaterializationService.MaterializationResult> original) {
        ShipMaterializationService.MaterializationResult result = original.call(service, request);
        MaterializationResults.record(request, result);
        return result;
    }
}
