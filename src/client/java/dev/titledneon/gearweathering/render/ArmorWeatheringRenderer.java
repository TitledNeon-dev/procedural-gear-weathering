package dev.titledneon.gearweathering.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.titledneon.gearweathering.GearWeatheringClient;
import dev.titledneon.gearweathering.config.GearWeatheringConfig;
import dev.titledneon.gearweathering.procedural.ProceduralNoise;
import dev.titledneon.gearweathering.procedural.WearParams;
import dev.titledneon.gearweathering.state.DebugWeatheringOverrides;
import dev.titledneon.gearweathering.state.DurabilityStage;
import dev.titledneon.gearweathering.state.GearWeatheringState;
import dev.titledneon.gearweathering.state.WeatheringTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Renders crisp alpha-masked pixel-art armor weathering overlays (frost, boot snow, mud, desert/badlands sand,
 * soot, scars) PLUS hardware-accelerated 144 FPS GPU shimmer passes (flowing rain droplets, thunderstorm
 * static micro-arcs, &amp; pristine sunlit gleam) with {@code EQUAL_DEPTH_TEST} so zero pixels can ever float
 * outside opaque armor plates.
 */
public final class ArmorWeatheringRenderer {
    private ArmorWeatheringRenderer() {
    }

    public static <S extends HumanoidRenderState> void submitArmorOverlay(
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            ItemStack armorStack,
            EquipmentSlot slot,
            int packedLight,
            S renderState,
            HumanoidModel<S> armorModel,
            boolean isLeggingsLayer,
            Identifier baseArmorTexture
    ) {
        GearWeatheringConfig config = GearWeatheringClient.config();
        if (!config.enabled || armorStack.isEmpty()) {
            return;
        }

        Player player = resolvePlayer(renderState);
        if (player == null) {
            return;
        }

        boolean isLocalPlayer = Minecraft.getInstance().player != null
                && player.getUUID().equals(Minecraft.getInstance().player.getUUID());
        GearWeatheringState envState = WeatheringTracker.getIfPresent(player.getUUID());

        DurabilityStage stage = DurabilityStage.CLEAN;
        float remainingRatio = 1.0f;
        if (config.enablePhysicalWear && armorStack.isDamageableItem()) {
            int maxDamage = armorStack.getMaxDamage();
            int damage = armorStack.getDamageValue();
            stage = DurabilityStage.fromDamage(damage, maxDamage);
            remainingRatio = maxDamage > 0 ? Math.max(0.0f, (float) (maxDamage - damage) / (float) maxDamage) : 1.0f;
        }

        float intensity = config.effectIntensity;
        float frost = 0.0f;
        float bootSnow = 0.0f;
        float wetness = 0.0f;
        float mud = 0.0f;
        float sand = 0.0f;
        boolean redSand = false;
        float ash = 0.0f;
        float storm = 0.0f;
        float sunlight = 0.0f;

        if (envState != null) {
            frost = config.enableFrost
                    ? scaleIntensity(isLocalPlayer ? DebugWeatheringOverrides.effectiveFrost(envState) : envState.frostLevel(), intensity)
                    : 0.0f;
            bootSnow = config.enableFrost
                    ? scaleIntensity(isLocalPlayer ? DebugWeatheringOverrides.effectiveBootSnow(envState) : envState.bootSnowLevel(), intensity)
                    : 0.0f;
            wetness = config.enableRainWetness
                    ? scaleIntensity(isLocalPlayer ? DebugWeatheringOverrides.effectiveWetness(envState) : envState.wetnessLevel(), intensity)
                    : 0.0f;
            mud = config.enableMud
                    ? scaleIntensity(isLocalPlayer ? DebugWeatheringOverrides.effectiveMud(envState) : envState.mudLevel(), intensity)
                    : 0.0f;
            sand = config.enableSand
                    ? scaleIntensity(isLocalPlayer ? DebugWeatheringOverrides.effectiveSand(envState) : envState.sandLevel(), intensity)
                    : 0.0f;
            redSand = isLocalPlayer ? DebugWeatheringOverrides.effectiveRedSand(envState) : envState.redSandTone();
            ash = config.enableNetherAsh
                    ? scaleIntensity(isLocalPlayer ? DebugWeatheringOverrides.effectiveAsh(envState) : envState.ashEmberLevel(), intensity)
                    : 0.0f;
            storm = config.enableThunderStatic
                    ? scaleIntensity(isLocalPlayer ? DebugWeatheringOverrides.effectiveStorm(envState) : envState.stormChargeLevel(), intensity)
                    : 0.0f;
            if (config.enablePristineGlint && (stage == DurabilityStage.PRISTINE || envState.repairFlashStrength() > 0.05f)) {
                sunlight = isLocalPlayer ? DebugWeatheringOverrides.effectiveSunlight(envState) : envState.sunlightExposure();
            }
        } else if (isLocalPlayer && DebugWeatheringOverrides.hasAnyOverride()) {
            GearWeatheringState empty = new GearWeatheringState();
            frost = config.enableFrost ? scaleIntensity(DebugWeatheringOverrides.effectiveFrost(empty), intensity) : 0.0f;
            bootSnow = config.enableFrost ? scaleIntensity(DebugWeatheringOverrides.effectiveBootSnow(empty), intensity) : 0.0f;
            wetness = config.enableRainWetness ? scaleIntensity(DebugWeatheringOverrides.effectiveWetness(empty), intensity) : 0.0f;
            mud = config.enableMud ? scaleIntensity(DebugWeatheringOverrides.effectiveMud(empty), intensity) : 0.0f;
            sand = config.enableSand ? scaleIntensity(DebugWeatheringOverrides.effectiveSand(empty), intensity) : 0.0f;
            redSand = DebugWeatheringOverrides.effectiveRedSand(empty);
            ash = config.enableNetherAsh ? scaleIntensity(DebugWeatheringOverrides.effectiveAsh(empty), intensity) : 0.0f;
            storm = config.enableThunderStatic ? scaleIntensity(DebugWeatheringOverrides.effectiveStorm(empty), intensity) : 0.0f;
            if (config.enablePristineGlint && stage == DurabilityStage.PRISTINE) {
                sunlight = DebugWeatheringOverrides.effectiveSunlight(empty);
            }
        }

        // Ground snow, mud, and desert/badlands sand only apply to boots & leggings slots
        boolean lowerBodySlot = (slot == EquipmentSlot.FEET || slot == EquipmentSlot.LEGS);
        float slotBootSnow = lowerBodySlot ? bootSnow : 0.0f;
        float slotMud = lowerBodySlot ? mud : 0.0f;
        float slotSand = lowerBodySlot ? sand : 0.0f;

        WearParams params = WearParams.quantized(
                stage,
                remainingRatio,
                frost,
                slotBootSnow,
                wetness,
                slotMud,
                slotSand,
                redSand,
                ash,
                false,
                WeatheringTracker.emberAnimationPhase()
        );

        // 1. Crisp alpha-masked pixel-art weathering overlay
        if (!params.isIdentity()) {
            int seed = armorStack.getItem().hashCode() ^ (slot.ordinal() * 0x9E3779B9);
            ProceduralTextureManager.WeatheredArmorAsset asset =
                    ProceduralTextureManager.getOrCreateArmorAsset(baseArmorTexture, isLeggingsLayer, params, seed);

            if (asset != null) {
                if (asset.overlayTextureId() != null) {
                    submitNodeCollector.order(1).submitModel(
                            armorModel,
                            renderState,
                            poseStack,
                            RenderTypes.armorTranslucent(asset.overlayTextureId()),
                            packedLight,
                            OverlayTexture.NO_OVERLAY,
                            -1,
                            null,
                            renderState.outlineColor,
                            null
                    );
                }

                // 2. Sparse fullbright molten Nether embers (strictly inside real armor alpha mask!)
                if (asset.emberTextureId() != null) {
                    submitNodeCollector.order(2).submitModel(
                            armorModel,
                            renderState,
                            poseStack,
                            WeatheringRenderTypes.armorEmissive(asset.emberTextureId()),
                            LightTexture.FULL_BRIGHT,
                            OverlayTexture.NO_OVERLAY,
                            -1,
                            null,
                            0,
                            null
                    );
                }
            }
        }

        // 3. Hardware 144 FPS smooth GPU flowing rainwater beads (EQUAL_DEPTH_TEST!)
        if (wetness > 0.12f) {
            submitNodeCollector.order(3).submitModel(
                    armorModel,
                    renderState,
                    poseStack,
                    WeatheringRenderTypes.armorRainSheen(wetness),
                    packedLight,
                    OverlayTexture.NO_OVERLAY,
                    -1,
                    null,
                    0,
                    null
            );
        }

        // 4. Hardware 144 FPS crisp thunderstorm static micro-arcs (EQUAL_DEPTH_TEST!)
        if (storm > 0.22f) {
            submitNodeCollector.order(4).submitModel(
                    armorModel,
                    renderState,
                    poseStack,
                    WeatheringRenderTypes.armorStormStatic(storm),
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,
                    -1,
                    null,
                    0,
                    null
            );
        }

        // 5. Hardware 144 FPS silky smooth sunlit metallic glint on 100% pristine armor (EQUAL_DEPTH_TEST!)
        if (sunlight > 0.15f) {
            submitNodeCollector.order(5).submitModel(
                    armorModel,
                    renderState,
                    poseStack,
                    WeatheringRenderTypes.armorSunGlint(sunlight),
                    packedLight,
                    OverlayTexture.NO_OVERLAY,
                    -1,
                    null,
                    0,
                    null
            );
        }
    }

    private static float scaleIntensity(float value, float intensity) {
        if (value <= 0.0f) return 0.0f;
        return ProceduralNoise.clamp01(value * intensity);
    }

    private static Player resolvePlayer(HumanoidRenderState renderState) {
        if (renderState instanceof AvatarRenderState avatarState) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null) {
                Entity entity = level.getEntity(avatarState.id);
                if (entity instanceof Player player) {
                    return player;
                }
            }
        }
        return null;
    }
}
