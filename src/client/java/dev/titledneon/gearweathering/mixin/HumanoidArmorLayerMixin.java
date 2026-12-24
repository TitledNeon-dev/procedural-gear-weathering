package dev.titledneon.gearweathering.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.titledneon.gearweathering.render.ArmorWeatheringRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidArmorLayer.class)
public abstract class HumanoidArmorLayerMixin<S extends HumanoidRenderState, A extends HumanoidModel<S>> {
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
        ArmorWeatheringRenderer.submitArmorOverlay(
                poseStack,
                submitNodeCollector,
                itemStack,
                slot,
                packedLight,
                renderState,
                this.getArmorModel(renderState, slot),
                this.usesInnerModel(slot)
        );
    }
}
