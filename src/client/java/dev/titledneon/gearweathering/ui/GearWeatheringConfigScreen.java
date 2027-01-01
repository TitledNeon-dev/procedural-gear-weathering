package dev.titledneon.gearweathering.ui;

import dev.titledneon.gearweathering.GearWeatheringClient;
import dev.titledneon.gearweathering.config.GearWeatheringConfig;
import dev.titledneon.gearweathering.render.ProceduralTextureManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Clean, zero-dependency native Minecraft 1.21.11 configuration screen for Procedural Gear Weathering.
 * Opened via {@code /gw config} or the optional Controls keybinding.
 */
public final class GearWeatheringConfigScreen extends Screen {
    private static final int COL_WIDTH = 176;
    private static final int COL_GAP = 8;
    private static final int ROW_HEIGHT = 22;

    private final Screen parent;

    public GearWeatheringConfigScreen(Screen parent) {
        super(Component.translatable("screen.gear_weathering.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        GearWeatheringConfig cfg = GearWeatheringClient.config();

        int leftX = this.width / 2 - COL_WIDTH - COL_GAP / 2;
        int rightX = this.width / 2 + COL_GAP / 2;
        int y = 32;

        // Row 0: Master & Particles
        addToggle(leftX, y, "option.gear_weathering.enabled", () -> cfg.enabled, v -> cfg.enabled = v);
        addToggle(rightX, y, "option.gear_weathering.particles", () -> cfg.enableWeatheringParticles, v -> cfg.enableWeatheringParticles = v);
        y += ROW_HEIGHT;

        // Row 1: Frost & Rain
        addToggle(leftX, y, "option.gear_weathering.frost", () -> cfg.enableFrost, v -> cfg.enableFrost = v);
        addToggle(rightX, y, "option.gear_weathering.rain", () -> cfg.enableRainWetness, v -> cfg.enableRainWetness = v);
        y += ROW_HEIGHT;

        // Row 2: Mud & Sand
        addToggle(leftX, y, "option.gear_weathering.mud", () -> cfg.enableMud, v -> cfg.enableMud = v);
        addToggle(rightX, y, "option.gear_weathering.sand", () -> cfg.enableSand, v -> cfg.enableSand = v);
        y += ROW_HEIGHT;

        // Row 3: Nether Ash & Thunderstorm Static
        addToggle(leftX, y, "option.gear_weathering.ash", () -> cfg.enableNetherAsh, v -> cfg.enableNetherAsh = v);
        addToggle(rightX, y, "option.gear_weathering.storm", () -> cfg.enableThunderStatic, v -> cfg.enableThunderStatic = v);
        y += ROW_HEIGHT;

        // Row 4: Physical Wear & Sun Glint
        addToggle(leftX, y, "option.gear_weathering.wear", () -> cfg.enablePhysicalWear, v -> cfg.enablePhysicalWear = v);
        addToggle(rightX, y, "option.gear_weathering.glint", () -> cfg.enablePristineGlint, v -> cfg.enablePristineGlint = v);
        y += ROW_HEIGHT;

        // Row 5: Critical Sparks & Steel Clash Sparks
        addToggle(leftX, y, "option.gear_weathering.critical_sparks", () -> cfg.enableCriticalSparks, v -> cfg.enableCriticalSparks = v);
        addToggle(rightX, y, "option.gear_weathering.clash_sparks", () -> cfg.enableCombatClashSparks, v -> cfg.enableCombatClashSparks = v);
        y += ROW_HEIGHT;

        // Row 6: Anvil Sparks & Ambient Audio
        addToggle(leftX, y, "option.gear_weathering.anvil_sparks", () -> cfg.enableAnvilRepairSparks, v -> cfg.enableAnvilRepairSparks = v);
        addToggle(rightX, y, "option.gear_weathering.ambient_sounds", () -> cfg.enableAmbientSounds, v -> cfg.enableAmbientSounds = v);
        y += ROW_HEIGHT + 3;

        // Row 7: Intensity & Sensor Interval sliders
        addRenderableWidget(new IntensitySlider(leftX, y, COL_WIDTH, 20, cfg));
        addRenderableWidget(new SensorIntervalSlider(rightX, y, COL_WIDTH, 20, cfg));

        // Bottom footer buttons
        int bottomY = Math.max(y + 28, this.height - 28);
        int btnW = 114;
        int totalW = btnW * 3 + 12;
        int startX = this.width / 2 - totalW / 2;

        addRenderableWidget(Button.builder(Component.translatable("button.gear_weathering.reset"), btn -> {
            cfg.resetDefaults();
            cfg.save();
            ProceduralTextureManager.clearAll();
            this.rebuildWidgets();
        }).bounds(startX, bottomY, btnW, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("button.gear_weathering.clear_cache"), btn ->
                ProceduralTextureManager.clearAll()
        ).bounds(startX + btnW + 6, bottomY, btnW, 20).build());

        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, btn -> this.onClose())
                .bounds(startX + (btnW + 6) * 2, bottomY, btnW, 20).build());
    }

    private void addToggle(int x, int y, String langKey, BooleanSupplier getter, Consumer<Boolean> setter) {
        addRenderableWidget(Button.builder(formatToggleLabel(langKey, getter.getAsBoolean()), btn -> {
            boolean next = !getter.getAsBoolean();
            setter.accept(next);
            GearWeatheringClient.config().save();
            btn.setMessage(formatToggleLabel(langKey, next));
        }).bounds(x, y, COL_WIDTH, 20).build());
    }

    private static Component formatToggleLabel(String langKey, boolean value) {
        Component state = Component.translatable(value ? "option.gear_weathering.on" : "option.gear_weathering.off")
                .withStyle(value ? ChatFormatting.GREEN : ChatFormatting.RED);
        return Component.translatable(langKey).append(": ").append(state);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, 10, 0xFFFFFFFF);
        Component subtitle = Component.translatable("screen.gear_weathering.subtitle")
                .withStyle(ChatFormatting.GRAY);
        graphics.drawCenteredString(this.font, subtitle, this.width / 2, 21, 0xFFAAAAAA);
    }

    @Override
    public void onClose() {
        GearWeatheringClient.config().save();
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }

    private static final class IntensitySlider extends AbstractSliderButton {
        private static final float MIN = 0.4f;
        private static final float MAX = 1.5f;
        private final GearWeatheringConfig cfg;

        IntensitySlider(int x, int y, int width, int height, GearWeatheringConfig cfg) {
            super(x, y, width, height, Component.empty(), (cfg.effectIntensity - MIN) / (MAX - MIN));
            this.cfg = cfg;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            int pct = Math.round(currentIntensity() * 100.0f);
            setMessage(Component.translatable("option.gear_weathering.intensity", pct));
        }

        @Override
        protected void applyValue() {
            cfg.effectIntensity = currentIntensity();
            cfg.save();
            ProceduralTextureManager.clearAll();
        }

        private float currentIntensity() {
            float raw = MIN + (float) this.value * (MAX - MIN);
            return Math.round(raw * 20.0f) / 20.0f; // 5% increments
        }
    }

    private static final class SensorIntervalSlider extends AbstractSliderButton {
        private static final int MIN = 1;
        private static final int MAX = 20;
        private final GearWeatheringConfig cfg;

        SensorIntervalSlider(int x, int y, int width, int height, GearWeatheringConfig cfg) {
            super(x, y, width, height, Component.empty(), (cfg.sensorUpdateIntervalTicks - MIN) / (double) (MAX - MIN));
            this.cfg = cfg;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.translatable("option.gear_weathering.scan_interval", currentTicks()));
        }

        @Override
        protected void applyValue() {
            cfg.sensorUpdateIntervalTicks = currentTicks();
            cfg.save();
        }

        private int currentTicks() {
            return MIN + (int) Math.round(this.value * (MAX - MIN));
        }
    }
}
