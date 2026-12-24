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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Renders procedural weathering overlays (shoulder frost, knee-deep swamp mud on boots/leggings,
 * Nether ash + emissive glowing embers, and physical durability scars) directly on top of ANY
 * vanilla or modded armor model and resource pack.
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
            boolean isLeggingsLayer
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

        float frost = 0.0f;
        float mud = 0.0f;
        float ash = 0.0f;
        if (envState != null) {
            frost = config.enableFrost
                    ? (isLocalPlayer ? DebugWeatheringOverrides.effectiveFrost(envState) : envState.frostLevel())
                    : 0.0f;
            mud = config.enableMud
                    ? (isLocalPlayer ? DebugWeatheringOverrides.effectiveMud(envState) : envState.mudLevel())
                    : 0.0f;
            ash = config.enableNetherAsh
                    ? (isLocalPlayer ? DebugWeatheringOverrides.effectiveAsh(envState) : envState.ashEmberLevel())
                    : 0.0f;
        } else if (isLocalPlayer && DebugWeatheringOverrides.hasAnyOverride()) {
            GearWeatheringState empty = new GearWeatheringState();
            frost = config.enableFrost ? DebugWeatheringOverrides.effectiveFrost(empty) : 0.0f;
            mud = config.enableMud ? DebugWeatheringOverrides.effectiveMud(empty) : 0.0f;
            ash = config.enableNetherAsh ? DebugWeatheringOverrides.effectiveAsh(empty) : 0.0f;
        }

        // Physical wear on armor piece (local player knows exact durability; remote players show env weathering)
        DurabilityStage stage = DurabilityStage.CLEAN;
        float remainingRatio = 1.0f;
        if (config.enablePhysicalWear && armorStack.isDamageableItem() && armorStack.getDamageValue() > 0) {
            int maxDamage = armorStack.getMaxDamage();
            stage = DurabilityStage.fromDamage(armorStack.getDamageValue(), maxDamage);
            remainingRatio = maxDamage > 0 ? Math.max(0.0f, (float) (maxDamage - armorStack.getDamageValue()) / (float) maxDamage) : 1.0f;
        }

        WearParams params = WearParams.quantized(
                stage,
                remainingRatio,
                frost,
                mud,
                ash,
                0.0f,
                false,
                WeatheringTracker.emberAnimationPhase()
        );

        if (params.isIdentity()) {
            return;
        }

        int seed = armorStack.getItem().hashCode() ^ (slot.ordinal() * 0x9E3779B9);
        ProceduralTextureManager.WeatheredArmorAsset asset =
                ProceduralTextureManager.getOrCreateArmorAsset(isLeggingsLayer, params, seed);

        // Submit translucent weathering overlay slightly after the base armor layer (order = 1)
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

        // Emissive glowing Nether embers pass (fullbright so smoldering armor glows in the dark!)
        if (asset.emberEmissiveTextureId() != null) {
            submitNodeCollector.order(2).submitModel(
                    armorModel,
                    renderState,
                    poseStack,
                    RenderTypes.eyes(asset.emberEmissiveTextureId()),
                    LightTexture.FULL_BRIGHT,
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
