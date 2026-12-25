package dev.titledneon.gearweathering.render;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.titledneon.gearweathering.GearWeatheringClient;
import dev.titledneon.gearweathering.config.GearWeatheringConfig;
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
 * Renders crisp alpha-masked pixel-art armor weathering overlays (frost, boot snow, mud, soot, scars)
 * PLUS hardware-accelerated 144 FPS GPU shimmer passes (flowing rain sheen &amp; pristine sunlit gleam)
 * with {@code EQUAL_DEPTH_TEST} so zero pixels can ever float outside opaque armor plates.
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

        float frost = 0.0f;
        float bootSnow = 0.0f;
        float wetness = 0.0f;
        float mud = 0.0f;
        float ash = 0.0f;
        float sunlight = 0.0f;

        if (envState != null) {
            frost = config.enableFrost
                    ? (isLocalPlayer ? DebugWeatheringOverrides.effectiveFrost(envState) : envState.frostLevel())
                    : 0.0f;
            bootSnow = config.enableFrost
                    ? (isLocalPlayer ? DebugWeatheringOverrides.effectiveBootSnow(envState) : envState.bootSnowLevel())
                    : 0.0f;
            wetness = config.enableRainWetness
                    ? (isLocalPlayer ? DebugWeatheringOverrides.effectiveWetness(envState) : envState.wetnessLevel())
                    : 0.0f;
            mud = config.enableMud
                    ? (isLocalPlayer ? DebugWeatheringOverrides.effectiveMud(envState) : envState.mudLevel())
                    : 0.0f;
            ash = config.enableNetherAsh
                    ? (isLocalPlayer ? DebugWeatheringOverrides.effectiveAsh(envState) : envState.ashEmberLevel())
                    : 0.0f;
            if (config.enablePristineGlint && stage == DurabilityStage.PRISTINE) {
                sunlight = isLocalPlayer ? DebugWeatheringOverrides.effectiveSunlight(envState) : envState.sunlightExposure();
            }
        } else if (isLocalPlayer && DebugWeatheringOverrides.hasAnyOverride()) {
            GearWeatheringState empty = new GearWeatheringState();
            frost = config.enableFrost ? DebugWeatheringOverrides.effectiveFrost(empty) : 0.0f;
            bootSnow = config.enableFrost ? DebugWeatheringOverrides.effectiveBootSnow(empty) : 0.0f;
            wetness = config.enableRainWetness ? DebugWeatheringOverrides.effectiveWetness(empty) : 0.0f;
            mud = config.enableMud ? DebugWeatheringOverrides.effectiveMud(empty) : 0.0f;
            ash = config.enableNetherAsh ? DebugWeatheringOverrides.effectiveAsh(empty) : 0.0f;
            if (config.enablePristineGlint && stage == DurabilityStage.PRISTINE) {
                sunlight = DebugWeatheringOverrides.effectiveSunlight(empty);
            }
        }

        // Ground snow and mud only apply to boots & leggings slots
        float slotBootSnow = (slot == EquipmentSlot.FEET || slot == EquipmentSlot.LEGS) ? bootSnow : 0.0f;
        float slotMud = (slot == EquipmentSlot.FEET || slot == EquipmentSlot.LEGS) ? mud : 0.0f;

        WearParams params = WearParams.quantized(
                stage,
                remainingRatio,
                frost,
                slotBootSnow,
                wetness,
                slotMud,
                ash,
                false,
                WeatheringTracker.emberAnimationPhase()
        );

        // 1. Crisp alpha-masked pixel-art weathering overlay (frost, boot snow, mud, soot, wet darkening, scars)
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

                // 2. Sparse 1px fullbright molten Nether embers (strictly inside real armor alpha mask!)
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

        // 3. Hardware 144 FPS smooth GPU flowing rainwater sheen (EQUAL_DEPTH_TEST -> strictly on real armor pixels!)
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

        // 4. Hardware 144 FPS silky smooth sunlit metallic glint on 100% pristine armor (EQUAL_DEPTH_TEST!)
        if (sunlight > 0.15f) {
            submitNodeCollector.order(4).submitModel(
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
