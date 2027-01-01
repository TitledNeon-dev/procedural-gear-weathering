package dev.titledneon.gearweathering.render;

import dev.titledneon.gearweathering.GearWeatheringClient;
import dev.titledneon.gearweathering.config.GearWeatheringConfig;
import dev.titledneon.gearweathering.mixin.ItemStackRenderStateAccessor;
import dev.titledneon.gearweathering.mixin.LayerRenderStateAccessor;
import dev.titledneon.gearweathering.procedural.ProceduralNoise;
import dev.titledneon.gearweathering.procedural.WearParams;
import dev.titledneon.gearweathering.state.DebugWeatheringOverrides;
import dev.titledneon.gearweathering.state.DurabilityStage;
import dev.titledneon.gearweathering.state.GearWeatheringState;
import dev.titledneon.gearweathering.state.WeatheringTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Applies crisp pixel-art wear (scratches, cracks, 3D silhouette edge chipping),
 * environmental weathering (frost, mud, desert/badlands sand, Nether soot + fullbright embers),
 * AND hardware-accelerated 144 FPS GPU shimmer passes (pristine sunlit gleam, flowing gravity rain beads,
 * and thunderstorm electric static arcs) to held and world gear items.
 */
public final class ItemWeatheringRenderer {
    private ItemWeatheringRenderer() {
    }

    public static void applyWeathering(
            ItemStackRenderState renderState,
            ItemStack stack,
            ItemDisplayContext displayContext,
            ItemOwner owner
    ) {
        GearWeatheringConfig config = GearWeatheringClient.config();
        if (!config.enabled || stack.isEmpty() || !stack.isDamageableItem()) {
            return;
        }

        Player player = resolvePlayer(displayContext, owner);
        boolean isLocalPlayer = player != null
                && Minecraft.getInstance().player != null
                && player.getUUID().equals(Minecraft.getInstance().player.getUUID());

        GearWeatheringState envState = player != null ? WeatheringTracker.getIfPresent(player.getUUID()) : null;

        int maxDamage = stack.getMaxDamage();
        int damage = stack.getDamageValue();
        DurabilityStage stage = config.enablePhysicalWear
                ? DurabilityStage.fromDamage(damage, maxDamage)
                : DurabilityStage.CLEAN;
        float remainingRatio = maxDamage > 0 ? Math.max(0.0f, (float) (maxDamage - damage) / (float) maxDamage) : 1.0f;

        float intensity = config.effectIntensity;
        float frost = 0.0f;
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

        // Smooth GPU shimmer passes & 3D emissive glow apply to held/world items (skip GUI atlas)
        boolean allow3dOverlays = displayContext != ItemDisplayContext.GUI;
        boolean applySunGlint = allow3dOverlays && sunlight > 0.15f;
        boolean applyRainSheen = allow3dOverlays && wetness > 0.12f;
        boolean applyStormStatic = allow3dOverlays && storm > 0.22f;

        WearParams params = WearParams.quantized(
                stage,
                remainingRatio,
                frost,
                0.0f,
                wetness,
                mud * 0.65f,
                sand * 0.55f,
                redSand,
                ash,
                config.enablePhysicalWear,
                WeatheringTracker.emberAnimationPhase()
        );

        boolean needsTextureRewrite = !params.isIdentity();
        if (!needsTextureRewrite && !applySunGlint && !applyRainSheen && !applyStormStatic) {
            return;
        }

        if (needsTextureRewrite) {
            renderState.appendModelIdentityElement(params);
        }
        if (applySunGlint || applyRainSheen || applyStormStatic) {
            renderState.setAnimated();
        }

        ItemStackRenderStateAccessor stateAccessor = (ItemStackRenderStateAccessor) renderState;
        int initialLayerCount = stateAccessor.gearWeathering$getActiveLayerCount();
        ItemStackRenderState.LayerRenderState[] layers = stateAccessor.gearWeathering$getLayers();

        for (int i = 0; i < initialLayerCount; i++) {
            ItemStackRenderState.LayerRenderState layer = layers[i];
            if (layer == null) {
                continue;
            }
            LayerRenderStateAccessor layerAcc = (LayerRenderStateAccessor) layer;
            if (layerAcc.gearWeathering$getSpecialRenderer() != null) {
                continue;
            }
            List<BakedQuad> quads = layer.prepareQuadList();
            if (quads.isEmpty()) {
                continue;
            }

            List<BakedQuad> normalizedQuadsForShimmer = null;
            if (needsTextureRewrite) {
                normalizedQuadsForShimmer = rewriteLayer(renderState, layer, layerAcc, quads, params, allow3dOverlays);
            } else if (applySunGlint || applyRainSheen || applyStormStatic) {
                normalizedQuadsForShimmer = normalizeQuadsToUnitUv(quads);
            }

            if (normalizedQuadsForShimmer != null && !normalizedQuadsForShimmer.isEmpty()) {
                if (applyRainSheen) {
                    appendGpuOverlayLayer(renderState, layerAcc, normalizedQuadsForShimmer,
                            WeatheringRenderTypes.itemRainSheen(wetness, displayContext));
                }
                if (applyStormStatic) {
                    appendGpuOverlayLayer(renderState, layerAcc, normalizedQuadsForShimmer,
                            WeatheringRenderTypes.itemStormStatic(storm));
                }
                if (applySunGlint) {
                    appendGpuOverlayLayer(renderState, layerAcc, normalizedQuadsForShimmer,
                            WeatheringRenderTypes.itemSunGlint(sunlight));
                }
            }
        }
    }

    private static List<BakedQuad> rewriteLayer(
            ItemStackRenderState state,
            ItemStackRenderState.LayerRenderState primaryLayer,
            LayerRenderStateAccessor primaryAcc,
            List<BakedQuad> originalQuads,
            WearParams params,
            boolean allow3dEmissive
    ) {
        Map<TextureAtlasSprite, List<BakedQuad>> bySprite = new LinkedHashMap<>();
        for (BakedQuad quad : originalQuads) {
            TextureAtlasSprite sprite = quad.sprite();
            if (sprite == null
                    || sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())
                    || sprite.getU1() <= sprite.getU0()
                    || sprite.getV1() <= sprite.getV0()) {
                return null;
            }
            bySprite.computeIfAbsent(sprite, s -> new ArrayList<>()).add(quad);
        }

        if (bySprite.isEmpty()) {
            return null;
        }

        List<BakedQuad> allRemapped = new ArrayList<>(originalQuads.size());
        boolean first = true;
        for (Map.Entry<TextureAtlasSprite, List<BakedQuad>> entry : bySprite.entrySet()) {
            TextureAtlasSprite sprite = entry.getKey();
            ProceduralTextureManager.WeatheredItemAsset asset = ProceduralTextureManager.getOrCreateItemAsset(sprite, params);
            if (asset == null) {
                continue;
            }

            List<BakedQuad> remapped = remapQuads(entry.getValue(), sprite, asset);
            allRemapped.addAll(remapped);
            if (first) {
                originalQuads.clear();
                originalQuads.addAll(remapped);
                primaryLayer.setRenderType(RenderTypes.itemEntityTranslucentCull(asset.textureId()));
                first = false;
            } else {
                ItemStackRenderState.LayerRenderState extra = state.newLayer();
                extra.setRenderType(RenderTypes.itemEntityTranslucentCull(asset.textureId()));
                copyLayerMetadata(extra, primaryAcc);
                extra.prepareQuadList().addAll(remapped);
            }

            // Fullbright glowing Nether embers on 3D held weapons/tools!
            Identifier emberTex = asset.emberTextureId();
            if (allow3dEmissive && emberTex != null && !remapped.isEmpty()) {
                appendGpuOverlayLayer(state, primaryAcc, remapped, WeatheringRenderTypes.itemEmissive(emberTex));
            }
        }
        return allRemapped;
    }

    private static void appendGpuOverlayLayer(
            ItemStackRenderState state,
            LayerRenderStateAccessor sourceAcc,
            List<BakedQuad> unitUvQuads,
            RenderType overlayType
    ) {
        ItemStackRenderState.LayerRenderState overlayLayer = state.newLayer();
        overlayLayer.setRenderType(overlayType);
        overlayLayer.setUsesBlockLight(sourceAcc.gearWeathering$getUsesBlockLight());
        overlayLayer.setTransform(sourceAcc.gearWeathering$getTransform());
        overlayLayer.setFoilType(ItemStackRenderState.FoilType.NONE);
        overlayLayer.setExtents(sourceAcc.gearWeathering$getExtents());
        overlayLayer.prepareQuadList().addAll(unitUvQuads);
    }

    private static void copyLayerMetadata(ItemStackRenderState.LayerRenderState target, LayerRenderStateAccessor source) {
        target.setUsesBlockLight(source.gearWeathering$getUsesBlockLight());
        target.setTransform(source.gearWeathering$getTransform());
        target.setFoilType(source.gearWeathering$getFoilType());
        target.setExtents(source.gearWeathering$getExtents());
        int[] tints = source.gearWeathering$getTintLayers();
        if (tints != null && tints.length > 0) {
            int[] copy = target.prepareTintLayers(tints.length);
            System.arraycopy(tints, 0, copy, 0, tints.length);
        }
    }

    private static List<BakedQuad> normalizeQuadsToUnitUv(List<BakedQuad> quads) {
        List<BakedQuad> result = new ArrayList<>(quads.size());
        for (BakedQuad quad : quads) {
            TextureAtlasSprite sprite = quad.sprite();
            if (sprite == null || sprite.getU1() <= sprite.getU0() || sprite.getV1() <= sprite.getV0()) {
                result.add(quad);
                continue;
            }
            float u0 = sprite.getU0();
            float uSpan = sprite.getU1() - u0;
            float v0 = sprite.getV0();
            float vSpan = sprite.getV1() - v0;
            result.add(new BakedQuad(
                    quad.position0(), quad.position1(), quad.position2(), quad.position3(),
                    UVPair.pack(clamp01((UVPair.unpackU(quad.packedUV0()) - u0) / uSpan), clamp01((UVPair.unpackV(quad.packedUV0()) - v0) / vSpan)),
                    UVPair.pack(clamp01((UVPair.unpackU(quad.packedUV1()) - u0) / uSpan), clamp01((UVPair.unpackV(quad.packedUV1()) - v0) / vSpan)),
                    UVPair.pack(clamp01((UVPair.unpackU(quad.packedUV2()) - u0) / uSpan), clamp01((UVPair.unpackV(quad.packedUV2()) - v0) / vSpan)),
                    UVPair.pack(clamp01((UVPair.unpackU(quad.packedUV3()) - u0) / uSpan), clamp01((UVPair.unpackV(quad.packedUV3()) - v0) / vSpan)),
                    -1, quad.direction(), sprite, quad.shade(), quad.lightEmission()
            ));
        }
        return result;
    }

    private static List<BakedQuad> remapQuads(
            List<BakedQuad> quads,
            TextureAtlasSprite sprite,
            ProceduralTextureManager.WeatheredItemAsset asset
    ) {
        float u0 = sprite.getU0();
        float uSpan = sprite.getU1() - u0;
        float v0 = sprite.getV0();
        float vSpan = sprite.getV1() - v0;

        List<BakedQuad> result = new ArrayList<>(quads.size());

        for (BakedQuad quad : quads) {
            float nu0 = clamp01((UVPair.unpackU(quad.packedUV0()) - u0) / uSpan);
            float nv0 = clamp01((UVPair.unpackV(quad.packedUV0()) - v0) / vSpan);
            float nu1 = clamp01((UVPair.unpackU(quad.packedUV1()) - u0) / uSpan);
            float nv1 = clamp01((UVPair.unpackV(quad.packedUV1()) - v0) / vSpan);
            float nu2 = clamp01((UVPair.unpackU(quad.packedUV2()) - u0) / uSpan);
            float nv2 = clamp01((UVPair.unpackV(quad.packedUV2()) - v0) / vSpan);
            float nu3 = clamp01((UVPair.unpackU(quad.packedUV3()) - u0) / uSpan);
            float nv3 = clamp01((UVPair.unpackV(quad.packedUV3()) - v0) / vSpan);

            if (asset.hasChippedPixels() && isSideBevelDirection(quad.direction())) {
                float midU = (nu0 + nu1 + nu2 + nu3) * 0.25f;
                float midV = (nv0 + nv1 + nv2 + nv3) * 0.25f;
                int px = Math.min(asset.width() - 1, Math.max(0, (int) (midU * asset.width())));
                int py = Math.min(asset.height() - 1, Math.max(0, (int) (midV * asset.height())));
                if (asset.isChippedPixel(px, py)) {
                    continue;
                }
            }

            result.add(new BakedQuad(
                    quad.position0(),
                    quad.position1(),
                    quad.position2(),
                    quad.position3(),
                    UVPair.pack(nu0, nv0),
                    UVPair.pack(nu1, nv1),
                    UVPair.pack(nu2, nv2),
                    UVPair.pack(nu3, nv3),
                    quad.tintIndex(),
                    quad.direction(),
                    quad.sprite(),
                    quad.shade(),
                    quad.lightEmission()
            ));
        }

        return result;
    }

    private static boolean isSideBevelDirection(Direction dir) {
        return dir == Direction.UP || dir == Direction.DOWN || dir == Direction.EAST || dir == Direction.WEST;
    }

    private static Player resolvePlayer(ItemDisplayContext displayContext, ItemOwner owner) {
        if (owner != null) {
            LivingEntity living = owner.asLivingEntity();
            if (living instanceof Player player) {
                return player;
            }
        }
        if (displayContext == ItemDisplayContext.GUI
                || displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                || displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND) {
            return Minecraft.getInstance().player;
        }
        return null;
    }

    private static float scaleIntensity(float value, float intensity) {
        if (value <= 0.0f) return 0.0f;
        return ProceduralNoise.clamp01(value * intensity);
    }

    private static float clamp01(float value) {
        if (value <= 0.0f) {
            return 0.0f;
        }
        return Math.min(value, 1.0f);
    }
}
