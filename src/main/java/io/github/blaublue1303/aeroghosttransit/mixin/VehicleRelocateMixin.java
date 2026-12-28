package io.github.blaublue1303.aeroghosttransit.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;

import io.github.blaublue1303.aeroghosttransit.aal.AttachedShips;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.create_aeronautics_automated_logistics.vehicle.SableSubLevelVehicleController;

/** AAL teleports a ship: bodies attached to it (coupled cars, bearings) go with it, see {@link AttachedShips}. */
@Mixin(value = SableSubLevelVehicleController.class, remap = false)
public abstract class VehicleRelocateMixin {
    @Shadow
    @Final
    private ServerSubLevel subLevel;

    @Unique
    private AttachedShips.Pending aeroghost$pending;

    @Inject(method = "relocate", at = @At("HEAD"))
    private void aeroghost$beforeRelocate(ServerLevel level, Vec3 target, Optional<?> rotation, CallbackInfo ci) {
        aeroghost$pending = AttachedShips.beforeRelocate(subLevel);
    }

    @Inject(method = "relocate", at = @At("RETURN"))
    private void aeroghost$afterRelocate(ServerLevel level, Vec3 target, Optional<?> rotation, CallbackInfo ci) {
        AttachedShips.Pending pending = aeroghost$pending;
        aeroghost$pending = null;
        if (pending != null) {
            AttachedShips.afterRelocate(pending);
        }
    }
}
