package dev.titledneon.gearweathering.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import dev.titledneon.gearweathering.GearWeatheringClient;
import dev.titledneon.gearweathering.procedural.ProceduralNoise;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.OutputTarget;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.joml.Matrix4f;

/**
 * Hardware-accelerated 60-240 FPS GPU shimmer & glossy wet-film RenderTypes.
 *
 * <p>Uses {@link RenderPipelines#GLINT} ({@code EQUAL_DEPTH_TEST} + {@code BlendFunction.GLINT})
 * with bilinear-filtered ({@link FilterMode#LINEAR}) 256x256 seamless HD sheen textures
 * and smooth sub-frame {@link TextureTransform} matrices driven by {@link Util#getMillis()}.
 */
public final class WeatheringRenderTypes {
    private static final int SHEEN_TEX_SIZE = 256;
    private static final int TIER_COUNT = 3; // 0 = subtle, 1 = medium, 2 = strong

    private static boolean initialized;

    private static final Identifier[] SUN_GLINT_TEX = new Identifier[TIER_COUNT];
    private static final Identifier[] RAIN_SHEEN_TEX = new Identifier[TIER_COUNT];

    private static final RenderType[] ARMOR_SUN_GLINT = new RenderType[TIER_COUNT];
    private static final RenderType[] ITEM_SUN_GLINT = new RenderType[TIER_COUNT];
    private static final RenderType[] ARMOR_RAIN_SHEEN = new RenderType[TIER_COUNT];
    private static final RenderType[] ITEM_RAIN_SHEEN = new RenderType[TIER_COUNT];

    private static final TextureTransform ARMOR_SUN_TRANSFORM = new TextureTransform(
            "gw_armor_sun_glint", () -> createSunGlintMatrix(0.62f, 4800L));
    private static final TextureTransform ITEM_SUN_TRANSFORM = new TextureTransform(
            "gw_item_sun_glint", () -> createSunGlintMatrix(0.58f, 4800L));
    private static final TextureTransform ARMOR_RAIN_TRANSFORM = new TextureTransform(
            "gw_armor_rain_sheen", () -> createArmorRainMatrix(1.15f, 3400L));
    private static final TextureTransform ITEM_RAIN_TRANSFORM = new TextureTransform(
            "gw_item_rain_sheen", () -> createItemRainMatrix(1.05f, 3200L));

    private WeatheringRenderTypes() {
    }

    public static void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;

        float[] sunIntensities = {0.45f, 0.72f, 1.00f};
        float[] rainIntensities = {0.38f, 0.68f, 1.00f};

        for (int tier = 0; tier < TIER_COUNT; tier++) {
            SUN_GLINT_TEX[tier] = registerSheenTexture(
                    "gpu/sun_glint_" + tier,
                    generateSunGlintTexture(SHEEN_TEX_SIZE, sunIntensities[tier])
            );
            RAIN_SHEEN_TEX[tier] = registerSheenTexture(
                    "gpu/rain_sheen_" + tier,
                    generateRainSheenTexture(SHEEN_TEX_SIZE, rainIntensities[tier])
            );

            ARMOR_SUN_GLINT[tier] = createGlintRenderType(
                    "gw_armor_sun_glint_" + tier, SUN_GLINT_TEX[tier], ARMOR_SUN_TRANSFORM, true);
            ITEM_SUN_GLINT[tier] = createGlintRenderType(
                    "gw_item_sun_glint_" + tier, SUN_GLINT_TEX[tier], ITEM_SUN_TRANSFORM, false);

            ARMOR_RAIN_SHEEN[tier] = createGlintRenderType(
                    "gw_armor_rain_sheen_" + tier, RAIN_SHEEN_TEX[tier], ARMOR_RAIN_TRANSFORM, true);
            ITEM_RAIN_SHEEN[tier] = createGlintRenderType(
                    "gw_item_rain_sheen_" + tier, RAIN_SHEEN_TEX[tier], ITEM_RAIN_TRANSFORM, false);
        }
    }

    public static RenderType armorSunGlint(float strength) {
        ensureInitialized();
        return ARMOR_SUN_GLINT[toTier(strength)];
    }

    public static RenderType itemSunGlint(float strength) {
        ensureInitialized();
        return ITEM_SUN_GLINT[toTier(strength)];
    }

    public static RenderType armorRainSheen(float wetness) {
        ensureInitialized();
        return ARMOR_RAIN_SHEEN[toTier(wetness)];
    }

    public static RenderType itemRainSheen(float wetness) {
        ensureInitialized();
        return ITEM_RAIN_SHEEN[toTier(wetness)];
    }

    /** Fullbright emissive armor decal matching armor Z-layering so Nether embers never Z-fight. */
    public static RenderType armorEmissive(Identifier textureId) {
        return RenderType.create(
                "gw_armor_emissive",
                RenderSetup.builder(RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE)
                        .withTexture("Sampler0", textureId)
                        .useOverlay()
                        .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
                        .sortOnUpload()
                        .createRenderSetup()
        );
    }

    /** Re-uploads static GPU sheen textures after a resource pack / texture manager reload. */
    public static void onResourceReload() {
        if (!initialized) {
            return;
        }
        TextureManager tm = Minecraft.getInstance().getTextureManager();
        if (tm != null) {
            for (int tier = 0; tier < TIER_COUNT; tier++) {
                if (SUN_GLINT_TEX[tier] != null) tm.release(SUN_GLINT_TEX[tier]);
                if (RAIN_SHEEN_TEX[tier] != null) tm.release(RAIN_SHEEN_TEX[tier]);
            }
        }
        initialized = false;
    }

    private static int toTier(float strength) {
        if (strength < 0.40f) return 0;
        if (strength < 0.75f) return 1;
        return 2;
    }

    private static RenderType createGlintRenderType(
            String name,
            Identifier textureId,
            TextureTransform transform,
            boolean armorLayering
    ) {
        RenderSetup.RenderSetupBuilder builder = RenderSetup.builder(RenderPipelines.GLINT)
                .withTexture(
                        "Sampler0",
                        textureId,
                        () -> RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR)
                )
                .setTextureTransform(transform);

        if (armorLayering) {
            builder.setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING);
        } else {
            builder.setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET);
        }
        return RenderType.create(name, builder.createRenderSetup());
    }

    private static Matrix4f createSunGlintMatrix(float uvScale, long cycleMillis) {
        float progress = (Util.getMillis() % cycleMillis) / (float) cycleMillis;
        return new Matrix4f()
                .translation(-progress, progress * 0.25f, 0.0f)
                .rotateZ((float) Math.toRadians(32.0))
                .scale(uvScale);
    }

    /**
     * Smooth downward glistening water-film flow along armor plates (v=0 top -> v=1 bottom).
     */
    private static Matrix4f createArmorRainMatrix(float uvScale, long cycleMillis) {
        float progress = (Util.getMillis() % cycleMillis) / (float) cycleMillis;
        float gentleSway = (float) Math.sin(progress * Math.PI * 2.0) * 0.02f;
        return new Matrix4f()
                .translation(gentleSway, -progress, 0.0f)
                .scale(uvScale);
    }

    /**
     * Smooth downward glistening water-film flow along diagonal held blades/tools:
     * in Minecraft's 16x16 item sprites the tip sits at (u=1, v=0) and the hilt at (u=0, v=1),
     * so rotating by -45° aligns the water sheen axis straight down the blade from tip to guard!
     */
    private static Matrix4f createItemRainMatrix(float uvScale, long cycleMillis) {
        float progress = (Util.getMillis() % cycleMillis) / (float) cycleMillis;
        // Translate along -Y AFTER rotating by -45° so texCoord flows along (-u, +v): strictly tip -> hilt (downward)!
        return new Matrix4f()
                .translation(0.0f, -progress, 0.0f)
                .rotateZ((float) Math.toRadians(-45.0))
                .scale(uvScale);
    }

    /**
     * Generates a silky 256x256 pure pearl-white & warm gold metallic sunlight shimmer texture:
     * bright crisp narrow sunlight core, warm golden aura, and subtle star-glint facets,
     * separated by clean dark space for a classy periodic flash on 100% pristine gear.
     */
    public static int[] generateSunGlintTexture(int size, float intensity) {
        int[] argb = new int[size * size];

        for (int y = 0; y < size; y++) {
            float v = y / (float) size;
            int row = y * size;
            for (int x = 0; x < size; x++) {
                float u = x / (float) size;

                // Narrow luminous main sunbeam + delicate twin shimmer filament (~24% active, 76% calm pause)
                float dMain = wrappedDist(u, 0.18f);
                float dTwin = wrappedDist(u, 0.27f);

                // Smooth organic anisotropic silk modulation along v
                float silk = 0.84f + 0.16f * (float) Math.sin(v * Math.PI * 4.0 + u * Math.PI * 2.0);
                // Crisp subtle specular star-sparkle hotspots along the center of the beam
                float sparkleWave = 0.5f + 0.5f * (float) Math.sin(v * Math.PI * 10.0);
                float core = (float) Math.exp(-(dMain * dMain) / (2.0 * 0.015 * 0.015));
                float halo = (float) Math.exp(-(dMain * dMain) / (2.0 * 0.044 * 0.044)) * 0.52f;
                float twin = (float) Math.exp(-(dTwin * dTwin) / (2.0 * 0.011 * 0.011)) * 0.36f;

                float coreBoost = core * (0.85f + 0.30f * sparkleWave * sparkleWave);
                float lum = ProceduralNoise.clamp01((coreBoost + halo + twin) * silk) * intensity;

                if (lum < 0.015f) {
                    argb[row + x] = 0x00000000;
                    continue;
                }

                // Pure pearl-white hot core blending into warm sunlit champagne-gold halo (never muddy beige!)
                float whiteMix = ProceduralNoise.clamp01(core * 1.15f);
                float rF = ProceduralNoise.lerp(240.0f, 255.0f, whiteMix) * lum * 0.78f;
                float gF = ProceduralNoise.lerp(212.0f, 252.0f, whiteMix) * lum * 0.78f;
                float bF = ProceduralNoise.lerp(152.0f, 245.0f, whiteMix) * lum * 0.78f;

                int r = Math.min(255, Math.round(rF));
                int g = Math.min(255, Math.round(gF));
                int b = Math.min(255, Math.round(bF));
                int a = Math.min(255, Math.max(28, Math.round(lum * 255.0f)));
                argb[row + x] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return argb;
    }

    /**
     * Generates a silky 256x256 organic wet-metal glossy rain sheen texture:
     * soft rolling liquid sky-reflection caustics + delicate organic wet sheen waves
     * (NO stiff sci-fi laser lines — looks like real rainwater glistening over polished metal!).
     */
    public static int[] generateRainSheenTexture(int size, float intensity) {
        int[] argb = new int[size * size];

        // 14 subtle, organic soft-edged specular water-rivulet glints (broad and natural, never sharp neon lines)
        final int waveCount = 14;
        float[] wu = new float[waveCount];
        float[] wv = new float[waveCount];
        float[] wLen = new float[waveCount];
        float[] wWid = new float[waveCount];
        float[] wAmp = new float[waveCount];

        for (int i = 0; i < waveCount; i++) {
            wu[i] = ProceduralNoise.hashFloat(i, 11, 0x71A3C5D7);
            wv[i] = ProceduralNoise.hashFloat(i, 22, 0x71A3C5D7);
            wLen[i] = 0.14f + ProceduralNoise.hashFloat(i, 33, 0x71A3C5D7) * 0.16f;
            wWid[i] = 0.022f + ProceduralNoise.hashFloat(i, 44, 0x71A3C5D7) * 0.018f;
            wAmp[i] = 0.45f + ProceduralNoise.hashFloat(i, 55, 0x71A3C5D7) * 0.45f;
        }

        for (int y = 0; y < size; y++) {
            float v = y / (float) size;
            int row = y * size;
            for (int x = 0; x < size; x++) {
                float u = x / (float) size;

                // Seamless liquid caustic sheen (crisp glossy reflection crests of overcast sky on wet armor)
                double a1 = (u * 2.0 + v * 1.0) * Math.PI * 2.0;
                double a2 = (u * 3.0 - v * 2.0) * Math.PI * 2.0;
                double a3 = (u * 1.0 + v * 3.0) * Math.PI * 2.0;
                float caustic = (float) (0.5 + 0.25 * Math.sin(a1) + 0.15 * Math.sin(a2 + 1.1) + 0.10 * Math.cos(a3));
                float liquidGloss = (float) Math.pow(ProceduralNoise.clamp01(caustic), 4.2) * 0.56f;

                // Soft organic meandering water glints sliding gently downward
                float waterSheen = 0.0f;
                for (int i = 0; i < waveCount; i++) {
                    // Subtle sine meander so rivulets curve organically instead of rigid straight vertical stripes!
                    float meander = (float) Math.sin((v - wv[i]) * Math.PI * 6.0 + i) * 0.010f;
                    float du = wrappedDist(u, wrap01(wu[i] + meander));
                    if (du > wWid[i] * 2.8f) {
                        continue;
                    }
                    float dv = v - wv[i];
                    if (dv > 0.5f) dv -= 1.0f;
                    if (dv < -0.5f) dv += 1.0f;

                    if (dv <= 0.030f && dv >= -wLen[i]) {
                        float wf = (float) Math.exp(-(du * du) / (2.0 * wWid[i] * wWid[i]));
                        float lf;
                        if (dv > 0.0f) {
                            float t = dv / 0.030f;
                            lf = 1.0f - t * t;
                        } else {
                            float t = 1.0f + dv / wLen[i];
                            lf = t * t * 0.82f;
                        }
                        waterSheen = Math.max(waterSheen, wf * lf * wAmp[i]);
                    }
                }

                float lum = ProceduralNoise.clamp01(liquidGloss + waterSheen * 0.78f) * intensity;
                if (lum < 0.045f) {
                    argb[row + x] = 0x00000000;
                    continue;
                }

                // Soft silvery-aqua wet glass specular reflection (classy & natural on diamond, iron, gold, netherite)
                int r = Math.min(255, Math.round(lum * 165.0f));
                int g = Math.min(255, Math.round(lum * 208.0f));
                int b = Math.min(255, Math.round(lum * 238.0f));
                int a = Math.min(255, Math.max(32, Math.round(lum * 255.0f)));
                argb[row + x] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return argb;
    }

    private static float wrappedDist(float a, float b) {
        float d = Math.abs(a - b);
        return d > 0.5f ? 1.0f - d : d;
    }

    private static float wrap01(float x) {
        float r = x % 1.0f;
        return r < 0.0f ? r + 1.0f : r;
    }

    private static Identifier registerSheenTexture(String path, int[] argb) {
        NativeImage image = new NativeImage(SHEEN_TEX_SIZE, SHEEN_TEX_SIZE, false);
        for (int y = 0; y < SHEEN_TEX_SIZE; y++) {
            int row = y * SHEEN_TEX_SIZE;
            for (int x = 0; x < SHEEN_TEX_SIZE; x++) {
                image.setPixel(x, y, argb[row + x]);
            }
        }
        Identifier id = Identifier.fromNamespaceAndPath(GearWeatheringClient.MOD_ID, path);
        DynamicTexture tex = new DynamicTexture(() -> id.toString(), image);
        tex.upload();
        Minecraft.getInstance().getTextureManager().register(id, tex);
        return id;
    }
}
