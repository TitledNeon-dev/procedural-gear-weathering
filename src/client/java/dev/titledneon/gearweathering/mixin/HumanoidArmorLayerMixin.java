package dev.titledneon.gearweathering.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.titledneon.gearweathering.render.ArmorWeatheringRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.Equippable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(HumanoidArmorLayer.class)
public abstract class HumanoidArmorLayerMixin<S extends HumanoidRenderState, A extends HumanoidModel<S>> {
    @Shadow
    @Final
    private EquipmentLayerRenderer equipmentRenderer;

    @Shadow
    protected abstract A getArmorModel(S renderState, EquipmentSlot slot);

    @Shadow
    protected abstract boolean usesInnerModel(EquipmentSlot slot);

    @Inject(method = "renderArmorPiece", at = @At("TAIL"))
    private void gearWeathering$renderWeatheringOverlay(
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            ItemStack itemStack,
            EquipmentSlot slot,
            int packedLight,
            S renderState,
            CallbackInfo ci
    ) {
        if (!HumanoidArmorLayer.shouldRender(itemStack, slot)) {
            return;
        }

        boolean isLeggingsLayer = this.usesInnerModel(slot);
        Identifier baseArmorTexture = gearWeathering$resolveBaseArmorTexture(itemStack, isLeggingsLayer);
        if (baseArmorTexture == null) {
            return;
        }

        ArmorWeatheringRenderer.submitArmorOverlay(
                poseStack,
                submitNodeCollector,
                itemStack,
                slot,
                packedLight,
                renderState,
                this.getArmorModel(renderState, slot),
                isLeggingsLayer,
                baseArmorTexture
        );
    }

    private Identifier gearWeathering$resolveBaseArmorTexture(ItemStack stack, boolean isLeggingsLayer) {
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable == null || equippable.assetId().isEmpty()) {
            return null;
        }
        ResourceKey<EquipmentAsset> assetKey = equippable.assetId().get();
        EquipmentClientInfo.LayerType layerType = isLeggingsLayer
                ? EquipmentClientInfo.LayerType.HUMANOID_LEGGINGS
                : EquipmentClientInfo.LayerType.HUMANOID;

        List<EquipmentClientInfo.Layer> layers =
                ((EquipmentLayerRendererAccessor) this.equipmentRenderer)
                        .gearWeathering$getEquipmentAssets()
                        .get(assetKey)
                        .getLayers(layerType);
        if (layers.isEmpty()) {
            return null;
        }
        return layers.getFirst().getTextureLocation(layerType);
    }
}
