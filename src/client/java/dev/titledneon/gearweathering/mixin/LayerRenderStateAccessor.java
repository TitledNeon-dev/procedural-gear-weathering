package dev.titledneon.gearweathering.mixin;

import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.function.Supplier;

@Mixin(ItemStackRenderState.LayerRenderState.class)
public interface LayerRenderStateAccessor {
    @Accessor("specialRenderer")
    SpecialModelRenderer<Object> gearWeathering$getSpecialRenderer();

    @Accessor("usesBlockLight")
    boolean gearWeathering$getUsesBlockLight();

    @Accessor("transform")
    ItemTransform gearWeathering$getTransform();

    @Accessor("foilType")
    ItemStackRenderState.FoilType gearWeathering$getFoilType();

    @Accessor("tintLayers")
    int[] gearWeathering$getTintLayers();

    @Accessor("extents")
    Supplier<Vector3fc[]> gearWeathering$getExtents();
}
