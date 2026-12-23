package io.github.blaublue1303.aeroghosttransit.command;

import java.util.List;

import com.mojang.brigadier.CommandDispatcher;

import io.github.blaublue1303.aeroghosttransit.Config;
import io.github.blaublue1303.aeroghosttransit.aal.AalCompat;
import io.github.blaublue1303.aeroghosttransit.aal.TransitController;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** {@code /aeroghost status} and {@code /aeroghost retry} (operators only). */
public final class AeroGhostCommand {
    private AeroGhostCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("aeroghost")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("retry").executes(ctx -> retry(ctx.getSource()))));
    }

    private static int retry(CommandSourceStack source) {
        int count = AalCompat.active() ? TransitController.retryBlocked() : 0;
        source.sendSuccess(() -> Component.literal(count == 0 ? "No blocked ship." : count + " blocked ship(s) will be "
                + "tried again as soon as a player is near.").withStyle(ChatFormatting.GOLD), true);
        return count;
    }

    private static int status(CommandSourceStack source) {
        boolean active = AalCompat.active();
        source.sendSuccess(() -> Component.literal("Aero Ghost Transit: " + AalCompat.status()
                + (Config.ENABLED.get() ? "" : " (disabled in config)"))
                .withStyle(active ? ChatFormatting.GOLD : ChatFormatting.RED), false);
        if (!active) {
            return 0;
        }
        source.sendSuccess(() -> Component.literal(String.format(
                "restore < %d m (hysteresis %d), box < %d m%s, every %d ticks",
                Config.MATERIALIZE_DISTANCE.get(), Config.UNLOAD_HYSTERESIS.get(), Config.GHOST_DISTANCE.get(),
                Config.GHOST_ENABLED.get() ? "" : " (box off)", Config.UPDATE_INTERVAL_TICKS.get()))
                .withStyle(ChatFormatting.GRAY), false);
        List<String> lines = TransitController.statusLines();
        if (lines.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No automated airship is flying a route right now.")
                    .withStyle(ChatFormatting.GRAY), false);
        }
        for (String line : lines) {
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return lines.size();
    }
}
