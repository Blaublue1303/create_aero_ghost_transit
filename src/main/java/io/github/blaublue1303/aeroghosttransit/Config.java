package io.github.blaublue1303.aeroghosttransit;

import java.util.List;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config ({@code serverconfig/aeroghosttransit-server.toml} in the world folder). */
public final class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue ENABLED = BUILDER
            .comment("Switches the whole mod on or off.")
            .define("enabled", true);

    public static final ModConfigSpec.IntValue MATERIALIZE_DISTANCE = BUILDER
            .comment("A player closer than this (blocks) to an unloaded automated airship brings the real ship back,",
                    "also in the middle of its route.")
            .defineInRange("materializeDistance", 128, 16, 1024);

    public static final ModConfigSpec.IntValue UNLOAD_HYSTERESIS = BUILDER
            .comment("Against flickering at the border: after the ship was unloaded again while a player was near,",
                    "the player has to come this many blocks closer than materializeDistance before it is brought back.")
            .defineInRange("unloadHysteresis", 32, 0, 512);

    public static final ModConfigSpec.IntValue RESTORE_LOOKAHEAD_TICKS = BUILDER
            .comment("Fast ships are brought back earlier: a ship that will be closer than materializeDistance within",
                    "this many ticks (20 = 1 second) already counts as near. 0 = only the current distance counts.")
            .defineInRange("restoreLookaheadTicks", 20, 0, 200);

    public static final ModConfigSpec.IntValue RETRY_BLOCKED_SECONDS = BUILDER
            .comment("A ship that could not be brought back several times in a row is left alone and tried again after",
                    "this many seconds. 0 = never. Ships with ambiguous or corrupt saved data are never tried again",
                    "automatically, see /aeroghost retry.")
            .defineInRange("retryBlockedSeconds", 300, 0, 86400);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> EXCLUDED_ROUTES = BUILDER
            .comment("Route names this mod leaves alone completely, e.g. [\"Cargo *\"]. * matches any text, upper and",
                    "lower case are the same.")
            .defineListAllowEmpty("excludedRoutes", List.of(), () -> "", o -> o instanceof String s && !s.isBlank());

    public static final ModConfigSpec.BooleanValue MOVE_ATTACHED_SHIPS = BUILDER
            .comment("When Automated Logistics teleports a ship to its place on the route, everything attached to it",
                    "(coupled cars, turning parts of bearings, bodies on ropes) moves along instead of staying behind.")
            .define("moveAttachedShips", true);

    public static final ModConfigSpec.BooleanValue RESUME_AFTER_RESTART = BUILDER
            .comment("After a server restart Automated Logistics lets a ship that was on its way wait until its next route",
                    "point is loaded. With true that chunk is loaded for a few seconds, so the route goes on without a",
                    "player there.")
            .define("resumeAfterRestart", true);

    public static final ModConfigSpec.BooleanValue GHOST_ENABLED = BUILDER
            .comment("Players further away see a simple dark shape (or box) where the ship is.")
            .define("ghostEnabled", true);

    public static final ModConfigSpec.IntValue GHOST_DISTANCE = BUILDER
            .comment("Up to this distance (blocks) the distant ship is sent. Further away nothing is sent or drawn.")
            .defineInRange("ghostDistance", 512, 16, 4096);

    public static final ModConfigSpec.IntValue UPDATE_INTERVAL_TICKS = BUILDER
            .comment("How often (ticks) players are checked and box positions are sent.")
            .defineInRange("updateIntervalTicks", 10, 1, 200);

    public static final ModConfigSpec.IntValue MAX_GHOSTS_PER_PLAYER = BUILDER
            .comment("A player gets at most this many boxes at the same time (bandwidth limit for huge networks).")
            .defineInRange("maxGhostsPerPlayer", 64, 1, 1024);

    public static final ModConfigSpec.IntValue SHAPE_RESOLUTION = BUILDER
            .comment("Detail of the distant ship shape: number of cells along the longest side of the ship. Sent once per",
                    "player and ship (usually 1 to 5 KB). 0 = no shapes, only plain boxes.")
            .defineInRange("shapeResolution", 40, 0, 64);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> DRIVE_ACTIVE_FREQUENCY = BUILDER
            .comment("Two item ids, e.g. [\"minecraft:redstone\", \"minecraft:lever\"]. While Automated Logistics flies a",
                    "loaded ship, a Redstone Link signal is sent on this frequency, so the ship's own drive can be switched",
                    "off. Use a frequency that no station departure condition listens to. Empty = off.")
            .defineListAllowEmpty("driveActiveFrequency", List.of(), () -> "minecraft:redstone",
                    o -> o instanceof String s && !s.isBlank());

    public static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {
    }
}
