package io.github.blaublue1303.aeroghosttransit;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client config ({@code config/aeroghosttransit-client.toml}): how the distant ships look. */
public final class ClientConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue GHOST_RENDERING = BUILDER
            .comment("Draw the boxes for distant ships. Off = you never see them (the server still sends them).")
            .define("ghostRendering", true);

    public static final ModConfigSpec.EnumValue<GhostLook> GHOST_LOOK = BUILDER
            .comment("How distant ships look. SILHOUETTE: real shape of the ship in one dark colour. COLORED: real shape",
                    "with the colours of its blocks (as on a map). BOX: plain box.")
            .defineEnum("ghostLook", GhostLook.SILHOUETTE);

    public static final ModConfigSpec.ConfigValue<String> GHOST_COLOR = BUILDER
            .comment("Colour of the box and the silhouette as #RRGGBB. Default is almost black.")
            .define("ghostColor", "#0F1316");

    public static final ModConfigSpec.BooleanValue FACE_SHADING = BUILDER
            .comment("Darken the sides and the bottom of the box a little, so it looks like a solid body.",
                    "Has no visible effect with a black colour.")
            .define("faceShading", true);

    public static final ModConfigSpec.IntValue MAX_VISIBLE_GHOSTS = BUILDER
            .comment("At most this many boxes are drawn, the nearest ones first (saves frame time on huge networks).")
            .defineInRange("maxVisibleGhosts", 64, 1, 512);

    /** How a distant ship is drawn. */
    public enum GhostLook {
        SILHOUETTE, COLORED, BOX
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private ClientConfig() {
    }
}
