package io.github.blaublue1303.aeroghosttransit;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import io.github.blaublue1303.aeroghosttransit.aal.AalMixinPlugin;
import io.github.blaublue1303.aeroghosttransit.aal.ServerHooks;
import io.github.blaublue1303.aeroghosttransit.command.AeroGhostCommand;
import io.github.blaublue1303.aeroghosttransit.net.Network;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@Mod(AeroGhostTransit.MOD_ID)
public final class AeroGhostTransit {
    public static final String MOD_ID = "aeroghosttransit";
    private static final Logger LOGGER = LogUtils.getLogger();

    public AeroGhostTransit(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, Config.SPEC);
        if (FMLEnvironment.dist.isClient()) {
            container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        }
        modBus.addListener(Network::register);
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> AeroGhostCommand.register(e.getDispatcher()));
        if (ModList.get().isLoaded(AalMixinPlugin.AAL_MOD_ID)) {
            ServerHooks.register();
        } else {
            LOGGER.error("Aero Ghost Transit is switched off: Create Aeronautics: Automated Logistics is not installed.");
        }
        if (SelfTest.ENABLED) {
            SelfTest.register();
        }
        if (FMLEnvironment.dist.isClient()) {
            io.github.blaublue1303.aeroghosttransit.client.AeroGhostClient.init(modBus, container);
        }
    }
}
