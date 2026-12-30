package io.github.blaublue1303.aeroghosttransit.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.trains.station.NoShadowFontWrapper;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;

import io.github.blaublue1303.aeroghosttransit.AeroGhostTransit;
import io.github.blaublue1303.aeroghosttransit.ClientConfig;
import io.github.blaublue1303.aeroghosttransit.ClientConfig.GhostLook;
import io.github.blaublue1303.aeroghosttransit.Config;
import io.github.blaublue1303.aeroghosttransit.logic.DistanceScale;
import io.github.blaublue1303.aeroghosttransit.logic.DistanceScale.Zone;
import io.github.blaublue1303.aeroghosttransit.logic.GhostStyle;

import net.createmod.catnip.animation.LerpedFloat;
import net.createmod.catnip.gui.AbstractSimiScreen;
import net.createmod.catnip.gui.element.GuiGameElement;
import net.createmod.catnip.gui.widget.AbstractSimiWidget;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Settings window in the look of Create's train schedule. On top a ship that can be turned with the mouse; it runs
 * along the distance bar below and shows what a player sees at that distance with the current settings. The two marks
 * on the bar are the bring-back distance and the range of the distant ships and can be dragged. Below, all other
 * settings as schedule cards. Changes count at once and are written to the config files when the window closes.
 *
 * <p>Server settings can be changed only in the player's own world, as in NeoForge's own config window. The two lists
 * (excluded routes, frequency) are edited there, see the button at the bottom left.
 */
public final class GhostConfigScreen extends AbstractSimiScreen {
    private static final String KEY = AeroGhostTransit.MOD_ID + ".screen.";
    private static final String OPTION = AeroGhostTransit.MOD_ID + ".configuration.";
    /** Create's train schedule sheet, read from Create's jar, not copied. */
    private static final ResourceLocation SCHEDULE = ResourceLocation.fromNamespaceAndPath("create",
            "textures/gui/schedule.png");

    // positions inside the 256 x 226 schedule window
    private static final int LEFT = 20;
    private static final int RIGHT = 232;
    private static final int VIEW_TOP = 20;
    private static final int VIEW_BOTTOM = 80;
    private static final int BAR_TOP = 92;
    private static final int BAR_BOTTOM = 99;
    private static final int LIST_TOP = 106;
    private static final int LIST_BOTTOM = 187;
    private static final int ROW = 20;
    private static final int CARD = 18;
    private static final int CARD_X = 34;
    private static final int CARD_RIGHT = 227;
    private static final int FOOTER = 196;

    private static final int CARD_DARK = 0xFF393939;
    private static final int CARD_MEDIUM = 0xFF575757;
    private static final int CARD_LIGHT = 0xFF6F6F6F;
    private static final int ORANGE = 0xFFFFB55A;
    private static final int TEXT = 0xFFF2F2EE;
    private static final int TEXT_MUTED = 0xFFA8A8A8;
    private static final int TEXT_TITLE = 0xFF505050;
    private static final int[] SWATCHES = {0x0F1316, 0x24344F, 0x5A2323, 0x34502F, 0x8A5A2B, 0x7D7D7D, 0xE8E8E8};
    private static final int SWATCH = 9;
    private static final long CONFIRM_MILLIS = 3000;
    /** Seconds the ship needs from one end of the bar to the other. */
    private static final float TRIP_SECONDS = 14;

    private static final float BASE_PITCH = 0.18F;

    @Nullable
    private final Screen parent;
    private final ModContainer container;
    private final List<Row> rows = new ArrayList<>();
    private final LerpedFloat scroll = LerpedFloat.linear().startWithValue(0);
    /** 0 = real ship, 1 = distant look. */
    private final LerpedFloat far = LerpedFloat.linear().startWithValue(0);
    /** 0 = nothing to see, 1 = there. */
    private final LerpedFloat shown = LerpedFloat.linear().startWithValue(1);
    private ShipPreview ship;

    private long lastFrame;
    private float trip = 0.1F;
    private float yaw = 0.6F;
    private float pitch = BASE_PITCH;
    private long turnedAt;
    /** Fixed distance on the bar for the client test, else -1. */
    private double testDistance = -1;

    private enum Drag { NONE, SHIP, REAL_MARK, SHAPE_MARK }

    private Drag drag = Drag.NONE;
    private long listScrolledAt;
    private long resetArmedUntil;
    @Nullable
    private EditBox colorBox;
    private boolean clientChanged;
    private boolean serverChanged;

    public GhostConfigScreen(ModContainer container, @Nullable Screen parent) {
        super(Component.translatable(KEY + "title"));
        this.container = container;
        this.parent = parent;
    }

    // ---- settings ----

    /** Server settings are known: in a world whose server has the mod. */
    private static boolean serverKnown() {
        return Config.SPEC.isLoaded();
    }

    private boolean serverEditable() {
        return serverKnown() && minecraft != null && minecraft.hasSingleplayerServer();
    }

    private static int value(ModConfigSpec.IntValue value) {
        return serverKnown() ? value.get() : value.getDefault();
    }

    private static boolean value(ModConfigSpec.BooleanValue value) {
        return serverKnown() ? value.get() : value.getDefault();
    }

    private static int realUntil() {
        return value(Config.ENABLED) ? value(Config.MATERIALIZE_DISTANCE) : 0;
    }

    private static int shapeUntil() {
        return value(Config.GHOST_DISTANCE);
    }

    private static boolean shapesOn() {
        return value(Config.ENABLED) && value(Config.GHOST_ENABLED) && ClientConfig.GHOST_RENDERING.get();
    }

    private static int color() {
        return GhostStyle.parseColor(ClientConfig.GHOST_COLOR.get(), GhostStyle.DEFAULT_COLOR);
    }

    private <T> void set(ModConfigSpec.ConfigValue<T> value, T to, boolean server) {
        if (server && !serverEditable() || to.equals(value.get())) {
            return;
        }
        value.set(to);
        if (server) {
            serverChanged = true;
        } else {
            clientChanged = true;
        }
    }

    private void save() {
        if (clientChanged) {
            ClientConfig.SPEC.save();
            clientChanged = false;
        }
        if (serverChanged && serverKnown()) {
            Config.SPEC.save();
        }
        serverChanged = false;
    }

    // ---- rows ----

    /** One line of the list: a heading or a setting. */
    private abstract class Row {
        final String name;
        final boolean server;

        Row(String name, boolean server) {
            this.name = name;
            this.server = server;
        }

        boolean editable() {
            return !server || serverEditable();
        }

        Component label() {
            return Component.translatable(OPTION + name);
        }

        /** Left edge of the part that reacts to the mouse, right edge is {@link #CARD_RIGHT} - 4. */
        abstract int controlWidth();

        abstract void render(GuiGraphics graphics, int right, int y, boolean hovered, float partialTicks);

        void click(int button, double fromRight) {
        }

        /** @return whether the wheel did something here */
        boolean wheel(int direction) {
            return false;
        }

        void tick() {
        }

        void hints(List<Component> lines) {
        }
    }

    private final class Heading extends Row {
        Heading(String name, boolean server) {
            super(name, server);
        }

        @Override
        int controlWidth() {
            return 0;
        }

        @Override
        void render(GuiGraphics graphics, int right, int y, boolean hovered, float partialTicks) {
        }
    }

    private final class Toggle extends Row {
        final ModConfigSpec.BooleanValue setting;
        final LerpedFloat lever;

        Toggle(String name, ModConfigSpec.BooleanValue setting, boolean server) {
            super(name, server);
            this.setting = setting;
            this.lever = LerpedFloat.linear().startWithValue(on() ? 1 : 0);
        }

        boolean on() {
            return server ? value(setting) : setting.get();
        }

        @Override
        int controlWidth() {
            return 26;
        }

        @Override
        void tick() {
            lever.chase(on() ? 1 : 0, 0.5, LerpedFloat.Chaser.EXP);
            lever.tickChaser();
        }

        @Override
        void render(GuiGraphics graphics, int right, int y, boolean hovered, float partialTicks) {
            int x = right - 24;
            float t = lever.getValue(partialTicks);
            graphics.fill(x, y + 4, right, y + 14, 0xFF1E1E1E);
            int off = hovered ? 0xFF505050 : 0xFF464646;
            int on = hovered ? 0xFFF0B45E : 0xFFD99A45;
            graphics.fill(x + 1, y + 5, right - 1, y + 13, net.minecraft.util.FastColor.ARGB32.lerp(t, off, on));
            int knob = x + 1 + Math.round(t * 12);
            graphics.fill(knob, y + 3, knob + 10, y + 15, 0xFF1E1E1E);
            graphics.fill(knob + 1, y + 4, knob + 9, y + 14, 0xFFC6C6C6);
            graphics.fill(knob + 1, y + 4, knob + 9, y + 5, 0xFFF4F4F4);
            graphics.fill(knob + 1, y + 13, knob + 9, y + 14, 0xFF8B8B8B);
            graphics.fill(knob + 4, y + 7, knob + 6, y + 11, 0xFF8B8B8B);
        }

        @Override
        void click(int button, double fromRight) {
            GhostConfigScreen.this.set(setting, !on(), server);
            sound(on() ? 1.1F : 0.8F);
        }

        @Override
        void hints(List<Component> lines) {
            lines.add(hint("click_switch"));
        }
    }

    private final class Number extends Row {
        final ModConfigSpec.IntValue setting;
        final int min;
        final int max;
        final int step;
        final String unit;

        Number(String name, ModConfigSpec.IntValue setting, int min, int max, int step, String unit, boolean server) {
            super(name, server);
            this.setting = setting;
            this.min = min;
            this.max = max;
            this.step = step;
            this.unit = unit;
        }

        int now() {
            return server ? value(setting) : setting.get();
        }

        @Override
        int controlWidth() {
            return 46;
        }

        @Override
        void render(GuiGraphics graphics, int right, int y, boolean hovered, float partialTicks) {
            valueTag(graphics, right - 44, right, y, hovered, now() + unit);
        }

        void change(int direction) {
            int by = hasShiftDown() ? step * 5 : hasControlDown() ? 1 : step;
            // the first step lands on a round number
            int to = direction > 0 ? Math.floorDiv(now(), by) * by + by : -Math.floorDiv(-now(), by) * by - by;
            to = Mth.clamp(to, min, max);
            if (to != now()) {
                GhostConfigScreen.this.set(setting, to, server);
                scrollSound((float) (to - min) / (max - min));
            }
        }

        @Override
        void click(int button, double fromRight) {
            change(button == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? -1 : 1);
        }

        @Override
        boolean wheel(int direction) {
            change(direction);
            return true;
        }

        @Override
        void hints(List<Component> lines) {
            lines.add(hint("scroll_number"));
            lines.add(hint("scroll_shift"));
        }
    }

    private final class LookRow extends Row {
        LookRow() {
            super("ghostLook", false);
        }

        @Override
        int controlWidth() {
            return 82;
        }

        @Override
        void render(GuiGraphics graphics, int right, int y, boolean hovered, float partialTicks) {
            valueTag(graphics, right - 80, right, y, hovered, lookName(ClientConfig.GHOST_LOOK.get()).getString());
        }

        void cycle(int direction) {
            GhostLook[] all = GhostLook.values();
            int next = Math.floorMod(ClientConfig.GHOST_LOOK.get().ordinal() + direction, all.length);
            GhostConfigScreen.this.set(ClientConfig.GHOST_LOOK, all[next], false);
            scrollSound((float) next / all.length);
        }

        @Override
        void click(int button, double fromRight) {
            cycle(button == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? -1 : 1);
        }

        @Override
        boolean wheel(int direction) {
            cycle(-direction);
            return true;
        }

        @Override
        void hints(List<Component> lines) {
            for (GhostLook look : GhostLook.values()) {
                boolean selected = look == ClientConfig.GHOST_LOOK.get();
                lines.add(Component.literal(selected ? "> " : "  ").append(lookName(look))
                        .withStyle(selected ? ChatFormatting.WHITE : ChatFormatting.GRAY));
            }
            lines.add(hint("scroll_choose"));
        }
    }

    private final class ColorRow extends Row {
        private static final int TAG = 48;

        ColorRow() {
            super("ghostColor", false);
        }

        @Override
        int controlWidth() {
            return TAG + 4 + SWATCHES.length * (SWATCH + 2);
        }

        private int swatchX(int right, int i) {
            return right - TAG - 3 - (SWATCHES.length - i) * (SWATCH + 2);
        }

        @Override
        void render(GuiGraphics graphics, int right, int y, boolean hovered, float partialTicks) {
            for (int i = 0; i < SWATCHES.length; i++) {
                int x = swatchX(right, i);
                boolean selected = SWATCHES[i] == color();
                graphics.fill(x - 1, y + 4, x + SWATCH, y + 14, selected ? ORANGE : 0xFF1E1E1E);
                graphics.fill(x, y + 5, x + SWATCH - 1, y + 13, 0xFF000000 | SWATCHES[i]);
            }
            valueTag(graphics, right - TAG, right, y, hovered, colorBox != null ? ""
                    : String.format(Locale.ROOT, "#%06X", color()));
        }

        @Override
        void click(int button, double fromRight) {
            if (fromRight <= TAG) {
                editColor(this);
                return;
            }
            int i = SWATCHES.length - 1 - (int) ((fromRight - TAG - 3) / (SWATCH + 2));
            if (i >= 0 && i < SWATCHES.length) {
                GhostConfigScreen.this.set(ClientConfig.GHOST_COLOR, String.format(Locale.ROOT, "#%06X", SWATCHES[i]),
                        false);
                sound(1);
            }
        }

        @Override
        void hints(List<Component> lines) {
            if (ClientConfig.GHOST_LOOK.get() == GhostLook.COLORED) {
                lines.add(Component.translatable(KEY + "color_unused").withStyle(ChatFormatting.GOLD));
            }
            lines.add(hint("click_color"));
        }
    }

    private void buildRows() {
        rows.clear();
        rows.add(new Heading("client", false));
        rows.add(new Toggle("ghostRendering", ClientConfig.GHOST_RENDERING, false));
        rows.add(new LookRow());
        rows.add(new ColorRow());
        rows.add(new Toggle("faceShading", ClientConfig.FACE_SHADING, false));
        rows.add(new Number("maxVisibleGhosts", ClientConfig.MAX_VISIBLE_GHOSTS, 1, 512, 8, "", false));
        rows.add(new Heading("server", true));
        rows.add(new Toggle("enabled", Config.ENABLED, true));
        rows.add(new Toggle("ghostEnabled", Config.GHOST_ENABLED, true));
        rows.add(new Toggle("moveAttachedShips", Config.MOVE_ATTACHED_SHIPS, true));
        rows.add(new Toggle("resumeAfterRestart", Config.RESUME_AFTER_RESTART, true));
        rows.add(new Number("shapeResolution", Config.SHAPE_RESOLUTION, 0, 64, 8, "", true));
        rows.add(new Number("restoreLookaheadTicks", Config.RESTORE_LOOKAHEAD_TICKS, 0, 200, 5, "", true));
        rows.add(new Number("unloadHysteresis", Config.UNLOAD_HYSTERESIS, 0, 512, 8, " m", true));
        rows.add(new Number("retryBlockedSeconds", Config.RETRY_BLOCKED_SECONDS, 0, 86400, 30, " s", true));
        rows.add(new Number("maxGhostsPerPlayer", Config.MAX_GHOSTS_PER_PLAYER, 1, 1024, 8, "", true));
        rows.add(new Number("updateIntervalTicks", Config.UPDATE_INTERVAL_TICKS, 1, 200, 5, "", true));
    }

    // ---- window ----

    @Override
    protected void init() {
        setWindowSize(AllGuiTextures.SCHEDULE.getWidth(), AllGuiTextures.SCHEDULE.getHeight());
        super.init();
        clearWidgets();
        stopColor(false);
        buildRows();
        if (ship == null) {
            ship = ShipPreview.create();
        }
        IconButton done = new IconButton(guiLeft + windowWidth - 42, guiTop + FOOTER, AllIcons.I_CONFIRM);
        done.withCallback(this::onClose);
        done.setToolTip(Component.translatable(KEY + "done"));
        IconButton all = new IconButton(guiLeft + 21, guiTop + FOOTER, AllIcons.I_PLACEMENT_SETTINGS);
        all.withCallback(() -> {
            save();
            minecraft.setScreen(new ConfigurationScreen(container, this));
        });
        all.setToolTip(Component.translatable(KEY + "all_settings"));
        IconButton reset = new IconButton(guiLeft + 41, guiTop + FOOTER, AllIcons.I_CONFIG_RESET);
        reset.withCallback(() -> {
            if (Util.getMillis() < resetArmedUntil) {
                resetArmedUntil = 0;
                resetAll();
                reset.setToolTip(Component.translatable(KEY + "reset"));
            } else {
                resetArmedUntil = Util.getMillis() + CONFIRM_MILLIS;
                reset.setToolTip(Component.translatable(KEY + "reset_confirm").withStyle(ChatFormatting.RED));
            }
        });
        reset.setToolTip(Component.translatable(KEY + "reset"));
        resetButton = reset;
        addRenderableWidget(done);
        addRenderableWidget(all);
        addRenderableWidget(reset);
    }

    private IconButton resetButton;

    private void resetAll() {
        set(ClientConfig.GHOST_LOOK, ClientConfig.GHOST_LOOK.getDefault(), false);
        set(ClientConfig.GHOST_COLOR, ClientConfig.GHOST_COLOR.getDefault(), false);
        if (serverEditable()) {
            set(Config.MATERIALIZE_DISTANCE, Config.MATERIALIZE_DISTANCE.getDefault(), true);
            set(Config.GHOST_DISTANCE, Config.GHOST_DISTANCE.getDefault(), true);
        }
        for (Row row : rows) {
            if (!row.editable()) {
                continue;
            }
            if (row instanceof Toggle toggle) {
                set(toggle.setting, toggle.setting.getDefault(), toggle.server);
            } else if (row instanceof Number number) {
                set(number.setting, number.setting.getDefault(), number.server);
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        scroll.tickChaser();
        rows.forEach(Row::tick);
        Zone zone = zone(distance());
        if (zone != Zone.NOTHING) {
            far.chase(zone == Zone.REAL ? 0 : 1, 0.45, LerpedFloat.Chaser.EXP);
        }
        shown.chase(zone == Zone.NOTHING ? 0 : 1, 0.4, LerpedFloat.Chaser.EXP);
        far.tickChaser();
        shown.tickChaser();
        if (resetArmedUntil != 0 && Util.getMillis() >= resetArmedUntil) {
            resetArmedUntil = 0;
            resetButton.setToolTip(Component.translatable(KEY + "reset"));
        }
    }

    private static Zone zone(double blocks) {
        return DistanceScale.zone(blocks, realUntil(), shapeUntil(), shapesOn());
    }

    /** Where the ship is on the bar: under the mouse, else on its trip to one end and back. */
    private double distance() {
        if (testDistance >= 0) {
            return testDistance;
        }
        if (drag == Drag.REAL_MARK) {
            return realUntil();
        }
        if (drag == Drag.SHAPE_MARK) {
            return shapeUntil();
        }
        return DistanceScale.blocks(1 - Math.abs(1 - trip));
    }

    private int barX(double blocks) {
        return guiLeft + LEFT + (int) Math.round(DistanceScale.position(blocks) * (RIGHT - LEFT));
    }

    private double barBlocks(double mouseX) {
        return DistanceScale.blocks((mouseX - guiLeft - LEFT) / (RIGHT - LEFT));
    }

    private boolean overBar(double mouseX, double mouseY) {
        return mouseX >= guiLeft + LEFT - 3 && mouseX <= guiLeft + RIGHT + 3 && mouseY >= guiTop + VIEW_BOTTOM + 1
                && mouseY <= guiTop + BAR_BOTTOM + 4;
    }

    private boolean overShip(double mouseX, double mouseY) {
        return mouseX >= guiLeft + LEFT && mouseX < guiLeft + RIGHT && mouseY >= guiTop + VIEW_TOP
                && mouseY < guiTop + VIEW_BOTTOM;
    }

    /** The mark under the mouse; the nearer one if they are close together. */
    private Drag markAt(double mouseX, double mouseY) {
        if (!overBar(mouseX, mouseY)) {
            return Drag.NONE;
        }
        double real = Math.abs(mouseX - barX(value(Config.MATERIALIZE_DISTANCE)));
        double shape = Math.abs(mouseX - barX(shapeUntil()));
        if (Math.min(real, shape) > 6) {
            return Drag.NONE;
        }
        // on the same spot: the side the mouse is on decides
        boolean first = real < shape || real == shape && mouseX < barX(shapeUntil());
        return first ? Drag.REAL_MARK : Drag.SHAPE_MARK;
    }

    private int maxScroll() {
        return Math.max(0, rows.size() * ROW - (LIST_BOTTOM - LIST_TOP));
    }

    private int rowY(int index, float partialTicks) {
        return guiTop + LIST_TOP + index * ROW - Math.round(scroll.getValue(partialTicks));
    }

    @Nullable
    private Row rowAt(double mouseX, double mouseY) {
        if (mouseY < guiTop + LIST_TOP || mouseY >= guiTop + LIST_BOTTOM || mouseX < guiLeft + CARD_X
                || mouseX >= guiLeft + CARD_RIGHT) {
            return null;
        }
        for (int i = 0; i < rows.size(); i++) {
            int y = rowY(i, 1);
            if (mouseY >= y && mouseY < y + CARD) {
                return rows.get(i);
            }
        }
        return null;
    }

    private boolean overControl(Row row, double mouseX) {
        return mouseX >= guiLeft + CARD_RIGHT - 4 - row.controlWidth() && mouseX < guiLeft + CARD_RIGHT - 2;
    }

    // ---- drawing ----

    @Override
    protected void renderWindow(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        long now = Util.getMillis();
        float seconds = lastFrame == 0 ? 0 : Math.min(0.1F, (now - lastFrame) / 1000F);
        lastFrame = now;
        if (drag == Drag.NONE && overBar(mouseX, mouseY)) {
            double p = DistanceScale.position(barBlocks(mouseX));
            trip = (float) p;
        } else if (drag != Drag.SHIP) {
            trip = (trip + seconds / TRIP_SECONDS) % 2;
        }
        if (drag != Drag.SHIP && now - turnedAt > 1500) {
            yaw += seconds * 0.35F;
            pitch += (BASE_PITCH - pitch) * Math.min(1, seconds * 2);
        }

        AllGuiTextures.SCHEDULE.render(graphics, guiLeft, guiTop);
        graphics.drawString(font, title, guiLeft + (windowWidth - 8 - font.width(title)) / 2, guiTop + 4, TEXT_TITLE,
                false);
        renderList(graphics, mouseX, mouseY, partialTicks);
        renderShip(graphics, now, partialTicks);
        renderBar(graphics, mouseX, mouseY);
        renderFooter(graphics);
    }

    private void renderShip(GuiGraphics graphics, long now, float partialTicks) {
        int left = guiLeft + LEFT;
        int right = guiLeft + RIGHT;
        int top = guiTop + VIEW_TOP;
        int bottom = guiTop + VIEW_BOTTOM;
        frame(graphics, left, top, right, bottom);
        graphics.flush();
        graphics.enableScissor(left, top, right, bottom);
        int horizon = bottom - 16;
        graphics.fillGradient(left, top, right, horizon, 0xFF6FA5F2, 0xFFC4DCFA);
        // clouds drift past, so the ship seems to fly
        for (int i = 0; i < 5; i++) {
            int width = 22 + i * 7 % 19;
            float speed = 9 + i * 4;
            float way = right - left + 60;
            int x = right + 10 - (int) ((now / 1000.0 * speed + i * 67) % way);
            int y = top + 6 + i * 23 % 30;
            graphics.fill(x, y, x + width, y + 4, 0x90FFFFFF);
            graphics.fill(x + 5, y - 3, x + width - 6, y, 0x90FFFFFF);
        }
        graphics.fillGradient(left, horizon, right, bottom, 0xFF6F9A55, 0xFF4F7A3C);
        graphics.flush();

        double blocks = distance();
        float size = shown.getValue(partialTicks) * (1 - 0.45F * (float) DistanceScale.position(blocks));
        if (size > 0.03F) {
            ship.draw(graphics, (left + right) / 2F, (top + bottom) / 2F + 4, (right - left - 24) * size,
                    (bottom - top - 12) * size, yaw, pitch, far.getValue(partialTicks), ClientConfig.GHOST_LOOK.get(),
                    color(), ClientConfig.FACE_SHADING.get());
        }

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 150);
        Component state = Component.translatable(KEY + "distance", (int) Math.round(blocks)).append(": ")
                .append(stateName(zone(blocks)));
        graphics.fill(left, top, left + font.width(state) + 7, top + 12, 0x90000000);
        graphics.drawString(font, state, left + 4, top + 2, TEXT, false);
        if (ship.isOwnShip()) {
            Component own = Component.translatable(KEY + "own_ship");
            graphics.fill(right - font.width(own) - 7, bottom - 12, right, bottom, 0x90000000);
            graphics.drawString(font, own, right - font.width(own) - 3, bottom - 10, TEXT, false);
        }
        graphics.pose().popPose();
        graphics.disableScissor();
    }

    private static Component stateName(Zone zone) {
        return switch (zone) {
            case REAL -> Component.translatable(KEY + "zone.real");
            case SHAPE -> lookName(ClientConfig.GHOST_LOOK.get());
            case NOTHING -> Component.translatable(KEY + "zone.nothing");
        };
    }

    private static Component lookName(GhostLook look) {
        return Component.translatable(KEY + "look." + look.name().toLowerCase(Locale.ROOT));
    }

    private void renderBar(GuiGraphics graphics, int mouseX, int mouseY) {
        int left = guiLeft + LEFT;
        int right = guiLeft + RIGHT;
        int top = guiTop + BAR_TOP;
        int bottom = guiTop + BAR_BOTTOM;
        frame(graphics, left, top, right, bottom);
        graphics.fill(left, top, right, bottom, 0xFF2B2B2B);
        int real = Mth.clamp(barX(realUntil()), left, right);
        if (realUntil() > 0) {
            graphics.fill(left, top, real, bottom, 0xFF6E9E4C);
            graphics.fill(left, top, real, top + 1, 0xFF93C46C);
        } else {
            real = left;
        }
        int shape = Math.max(real, barX(shapeUntil()));
        if (shapesOn()) {
            graphics.fill(real, top, shape, bottom, 0xFFB97F3A);
            graphics.fill(real, top, shape, top + 1, 0xFFE0A654);
        }
        Drag hovered = drag == Drag.NONE ? markAt(mouseX, mouseY) : drag;
        mark(graphics, value(Config.MATERIALIZE_DISTANCE), hovered == Drag.REAL_MARK, true);
        mark(graphics, shapeUntil(), hovered == Drag.SHAPE_MARK, false);
        // the little ship on its way
        int x = Mth.clamp(barX(distance()), left + 5, right - 5);
        graphics.fill(x - 5, top + 2, x + 5, top + 5, 0xFFFFFFFF);
        graphics.fill(x - 3, top + 1, x + 3, top + 2, 0xFFFFFFFF);
        graphics.fill(x - 2, top + 3, x + 2, top + 4, 0xFF5AA0D8);
    }

    /** A mark on the bar with its distance above; close marks push their numbers apart. */
    private void mark(GuiGraphics graphics, int blocks, boolean hovered, boolean first) {
        int x = barX(blocks);
        int top = guiTop + BAR_TOP;
        int bottom = guiTop + BAR_BOTTOM;
        graphics.fill(x - 2, top - 2, x + 3, bottom + 2, 0xFF1E1E1E);
        graphics.fill(x - 1, top - 1, x + 2, bottom + 1, !serverEditable() ? 0xFF8B8B8B : hovered ? 0xFFFFFFFF : ORANGE);
        String text = Integer.toString(blocks);
        int width = font.width(text);
        int gap = barX(shapeUntil()) - barX(value(Config.MATERIALIZE_DISTANCE));
        int textX = Math.abs(gap) >= 28 ? x - width / 2 : first == gap >= 0 ? x - width - 1 : x + 3;
        graphics.drawString(font, text, Mth.clamp(textX, guiLeft + LEFT, guiLeft + RIGHT - width),
                guiTop + VIEW_BOTTOM + 2, hovered ? 0xFFFFFFFF : TEXT_MUTED, false);
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        int top = guiTop + LIST_TOP;
        int bottom = guiTop + LIST_BOTTOM;
        Row hoveredRow = drag == Drag.NONE ? rowAt(mouseX, mouseY) : null;
        graphics.flush();
        graphics.enableScissor(guiLeft + 16, top, guiLeft + 237, bottom);
        // the orange line of a schedule, running past all settings
        graphics.blit(SCHEDULE, guiLeft + 24, top, 3, bottom - top, 5, 237, 3, 1, 256, 256);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            int y = rowY(i, partialTicks);
            if (y >= bottom || y + ROW < top) {
                continue;
            }
            boolean hovered = row == hoveredRow;
            if (row instanceof Heading) {
                AllGuiTextures.SCHEDULE_STRIP_ACTION.render(graphics, guiLeft + 20, y + 1);
                graphics.drawString(font, Component.translatable(KEY + "heading." + row.name), guiLeft + CARD_X + 2, y + 5,
                        ORANGE, false);
                if (row.server && !serverEditable()) {
                    String note = Component.translatable(KEY + (serverKnown() ? "read_only" : "no_world")).getString();
                    graphics.drawString(font, note, guiLeft + CARD_RIGHT - font.width(note), y + 5, TEXT_MUTED, false);
                }
                continue;
            }
            int x = guiLeft + CARD_X;
            int right = guiLeft + CARD_RIGHT;
            graphics.fill(x, y, right, y + CARD, CARD_DARK);
            graphics.fill(x + 1, y + 1, right - 1, y + CARD - 1, hovered ? CARD_LIGHT : CARD_MEDIUM);
            graphics.fill(x + 1, y + 1, right - 1, y + 2, hovered ? 0xFF858585 : CARD_LIGHT);
            graphics.fill(guiLeft + 27, y + 8, x, y + 10, hovered ? ORANGE : 0xFFBD905A);
            int labelRoom = CARD_RIGHT - CARD_X - row.controlWidth() - 12;
            graphics.drawString(font, fit(row.label().getString(), labelRoom), x + 6, y + 5,
                    row.editable() ? TEXT : TEXT_MUTED, false);
            row.render(graphics, right - 4, y, hovered && row.editable() && overControl(row, mouseX), partialTicks);
            if (!row.editable()) {
                graphics.fill(right - 4 - row.controlWidth(), y + 2, right - 2, y + CARD - 2, 0x90575757);
            }
        }
        graphics.flush();
        graphics.disableScissor();
        // scroll bar
        int room = bottom - top;
        int length = Math.max(12, room * room / (rows.size() * ROW));
        int offset = maxScroll() == 0 ? 0 : Math.round((room - length) * scroll.getValue(partialTicks) / maxScroll());
        graphics.fill(guiLeft + 231, top, guiLeft + 234, bottom, 0xFF2B2B2B);
        graphics.fill(guiLeft + 231, top + offset, guiLeft + 234, top + offset + length, 0xFF8B8B8B);
    }

    private void renderFooter(GuiGraphics graphics) {
        List<FormattedCharSequence> lines = font.split(Component.translatable(KEY + "footer"), 138);
        int y = guiTop + FOOTER + (lines.size() == 1 ? 5 : 0);
        for (FormattedCharSequence line : lines.subList(0, Math.min(2, lines.size()))) {
            graphics.drawString(font, line, guiLeft + 65, y, TEXT_TITLE, false);
            y += 10;
        }
    }

    /** Sunken frame around an area, like the fields of Create's windows. */
    private static void frame(GuiGraphics graphics, int left, int top, int right, int bottom) {
        graphics.fill(left - 1, top - 1, right + 1, bottom + 1, 0xFF6F6F6F);
        graphics.fill(left - 1, top - 1, right, bottom, 0xFF1E1E1E);
    }

    /** The grey tag that holds a condition in Create's schedule, any width. */
    private void valueTag(GuiGraphics graphics, int left, int right, int y, boolean hovered, String text) {
        graphics.flush();
        float shade = hovered ? 1.2F : 1;
        graphics.setColor(shade, shade, shade, 1);
        AllGuiTextures.SCHEDULE_CONDITION_LEFT_CLEAN.render(graphics, left, y + 1);
        graphics.blit(SCHEDULE, left + 2, y + 1, right - left - 4, 16, 123, 239, 1, 16, 256, 256);
        AllGuiTextures.SCHEDULE_CONDITION_RIGHT.render(graphics, right - 2, y + 1);
        graphics.setColor(1, 1, 1, 1);
        String shownText = fit(text, right - left - 6);
        graphics.drawString(font, shownText, left + (right - left - font.width(shownText)) / 2, y + 5, TEXT, true);
    }

    private String fit(String text, int width) {
        return font.width(text) <= width ? text
                : font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
    }

    @Override
    protected void renderWindowForeground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        GuiGameElement.of(sideItem()).<GuiGameElement.GuiRenderBuilder>at(guiLeft + windowWidth + 2,
                guiTop + windowHeight - 44, -200).scale(3).render(graphics);
        if (drag != Drag.NONE || colorBox != null) {
            return;
        }
        for (Renderable renderable : getRenderables()) {
            if (renderable instanceof IconButton button && button.isHovered() && !button.getToolTip().isEmpty()) {
                graphics.renderComponentTooltip(font, button.getToolTip(), mouseX, mouseY);
                return;
            }
        }
        List<Component> lines = new ArrayList<>();
        Drag mark = markAt(mouseX, mouseY);
        Row row = rowAt(mouseX, mouseY);
        if (mark != Drag.NONE) {
            describe(lines, mark == Drag.REAL_MARK ? "materializeDistance" : "ghostDistance", true);
            if (serverEditable()) {
                lines.add(hint("drag_mark"));
            }
        } else if (row != null && !(row instanceof Heading)) {
            // on the control only how to use it, so the text does not cover what is being changed
            if (row.editable() && overControl(row, mouseX)) {
                row.hints(lines);
            } else {
                describe(lines, row.name, row.server);
            }
        } else if (overShip(mouseX, mouseY) && Util.getMillis() - turnedAt > 1500) {
            lines.add(hint("drag_ship"));
        }
        if (!lines.isEmpty()) {
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    private void describe(List<Component> lines, String name, boolean server) {
        lines.add(Component.translatable(OPTION + name).withStyle(s -> s.withColor(AbstractSimiWidget.HEADER_RGB.getRGB())));
        String text = Component.translatable(OPTION + name + ".tooltip").getString();
        font.getSplitter().splitLines(text, 190, net.minecraft.network.chat.Style.EMPTY)
                .forEach(line -> lines.add(Component.literal(line.getString()).withStyle(ChatFormatting.GRAY)));
        if (server && !serverEditable()) {
            lines.add(Component.translatable(KEY + (serverKnown() ? "read_only_info" : "no_world_info"))
                    .withStyle(ChatFormatting.GOLD));
        }
    }

    private static MutableComponent hint(String name) {
        return Component.translatable(KEY + name).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC);
    }

    /** The Ship Transponder of Automated Logistics "says" the window; without that mod a train station. */
    private static ItemStack sideItem() {
        ItemStack transponder = new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath(
                "create_aeronautics_automated_logistics", "ship_transponder")).orElse(Items.AIR));
        return transponder.isEmpty() ? AllBlocks.TRACK_STATION.asStack() : transponder;
    }

    // ---- input ----

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (colorBox != null) {
            if (colorBox.isMouseOver(mouseX, mouseY)) {
                return colorBox.mouseClicked(mouseX, mouseY, button);
            }
            stopColor(true);
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            Drag mark = markAt(mouseX, mouseY);
            if (mark != Drag.NONE && serverEditable()) {
                drag = mark;
                sound(1);
                return true;
            }
            if (overShip(mouseX, mouseY)) {
                drag = Drag.SHIP;
                return true;
            }
        }
        Row row = rowAt(mouseX, mouseY);
        if (row != null && row.editable() && overControl(row, mouseX) && (button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                || button == GLFW.GLFW_MOUSE_BUTTON_RIGHT)) {
            row.click(button, guiLeft + CARD_RIGHT - 4 - mouseX);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        switch (drag) {
            case SHIP -> {
                yaw += (float) dragX * 0.02F;
                pitch = Mth.clamp(pitch + (float) dragY * 0.02F, -0.5F, 1.4F);
                turnedAt = Util.getMillis();
            }
            case REAL_MARK -> dragMark(Config.MATERIALIZE_DISTANCE, mouseX, 16, Math.min(1024, shapeUntil()));
            case SHAPE_MARK -> dragMark(Config.GHOST_DISTANCE, mouseX, Math.max(16, value(Config.MATERIALIZE_DISTANCE)),
                    4096);
            case NONE -> {
                return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
            }
        }
        return true;
    }

    private void dragMark(ModConfigSpec.IntValue setting, double mouseX, int min, int max) {
        int to = Mth.clamp(DistanceScale.snap(barBlocks(mouseX), hasShiftDown()), min, Math.max(min, max));
        if (to != value(setting)) {
            set(setting, to, true);
            scrollSound((float) DistanceScale.position(to));
        }
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (drag != Drag.NONE) {
            drag = Drag.NONE;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0 || colorBox != null) {
            return true;
        }
        Row row = rowAt(mouseX, mouseY);
        // a setting that slides under the mouse while the list is scrolled must not change
        boolean scrolling = Util.getMillis() - listScrolledAt < 500;
        if (!scrolling && row != null && row.editable() && overControl(row, mouseX) && row.wheel(scrollY > 0 ? 1 : -1)) {
            return true;
        }
        listScrolledAt = Util.getMillis();
        scroll.chase(Mth.clamp(scroll.getChaseTarget() - (float) scrollY * ROW, 0, maxScroll()), 0.6,
                LerpedFloat.Chaser.EXP);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (colorBox != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                stopColor(false);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                stopColor(true);
                return true;
            }
            return colorBox.keyPressed(keyCode, scanCode, modifiers);
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void editColor(Row row) {
        sound(1);
        // a field on a half scrolled card would stick out of the list
        int index = rows.indexOf(row);
        int y = rowY(index, 1);
        if (y < guiTop + LIST_TOP || y + CARD > guiTop + LIST_BOTTOM) {
            return;
        }
        EditBox box = new EditBox(new NoShadowFontWrapper(font), guiLeft + CARD_RIGHT - 4 - 44, y + 5, 42, 10,
                row.label());
        box.setBordered(false);
        box.setMaxLength(7);
        box.setFilter(s -> s.matches("#?[0-9a-fA-F]*"));
        box.setTextColor(0xFFFFFF);
        box.setValue(String.format(Locale.ROOT, "#%06X", color()));
        box.moveCursorToEnd(false);
        box.setHighlightPos(1);
        box.setFocused(true);
        colorBox = box;
        addRenderableWidget(box);
        setFocused(box);
    }

    private void stopColor(boolean keep) {
        EditBox box = colorBox;
        colorBox = null;
        if (box == null) {
            return;
        }
        removeWidget(box);
        setFocused(null);
        int parsed = GhostStyle.parseColor(box.getValue(), -1);
        if (keep && parsed >= 0) {
            set(ClientConfig.GHOST_COLOR, String.format(Locale.ROOT, "#%06X", parsed), false);
        }
    }

    private void sound(float pitch) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
    }

    /** Create's tick for scrolled values. */
    private void scrollSound(float position) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(AllSoundEvents.SCROLL_VALUE.getMainEvent(),
                1.5F + 0.1F * position));
    }

    @Override
    public void onClose() {
        stopColor(true);
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        stopColor(true);
        save();
        super.removed();
    }

    // ---- client test ----

    /** Holds the ship at this distance (blocks) and stops it from turning. */
    void holdForTest(double blocks) {
        testDistance = blocks;
        turnedAt = Long.MAX_VALUE / 2;
        yaw = 0.6F;
        pitch = BASE_PITCH;
    }

    /** Screen position (GUI pixels) of the middle of the ship. */
    int[] shipForTest() {
        return new int[] {guiLeft + (LEFT + RIGHT) / 2, guiTop + (VIEW_TOP + VIEW_BOTTOM) / 2 + 4};
    }

    /** Screen position of the mark of the bring-back distance (first) or the range (second), and of a distance. */
    int[] barForTest(double blocks) {
        return new int[] {barX(blocks), guiTop + (BAR_TOP + BAR_BOTTOM) / 2};
    }

    /** Scrolls to a setting and returns the position of its control. */
    int[] controlForTest(String name) {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).name.equals(name)) {
                scroll.startWithValue(Mth.clamp(i * ROW - 20, 0, maxScroll()));
                return new int[] {guiLeft + CARD_RIGHT - 12, rowY(i, 1) + CARD / 2};
            }
        }
        throw new IllegalArgumentException(name);
    }
}
