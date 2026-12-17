package io.github.blaublue1303.aeroghosttransit.mixin;

import java.util.Map;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.sprocketgames.create_aeronautics_automated_logistics.route.RouteId;
import net.sprocketgames.create_aeronautics_automated_logistics.service.VehicleRoutePlaybackService;

/** Read access to AAL's running playbacks. The values are {@code VehicleRoutePlaybackService$ActivePlayback}. */
@Mixin(value = VehicleRoutePlaybackService.class, remap = false)
public interface PlaybackServiceAccessor {
    @Accessor("activePlaybacks")
    Map<RouteId, Object> aeroghost$activePlaybacks();
}
