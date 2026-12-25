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
 * Hardware-accelerated 60-240 FPS GPU shimmer & flowing wetness RenderTypes.
 *
 * <p>Uses {@link RenderPipelines#GLINT} ({@code EQUAL_DEPTH_TEST} + {@code BlendFunction.GLINT})
 * with bilinear-filtered 256x256 seamless HD sheen textures and live sub-frame {@link TextureTransform}
 * UV matrices driven by {@link Util#getMillis()}.
 *
 * <p>Because of {@code EQUAL_DEPTH_TEST}, not a single pixel can ever draw outside opaque armor or item
 * geometry — eliminating floating ghost squares permanently while delivering silky smooth shimmer.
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
            "gw_armor_sun_glint", () -> createSunGlintMatrix(0.65f, 4400L));
    private static final TextureTransform ITEM_SUN_TRANSFORM = new TextureTransform(
            "gw_item_sun_glint", () -> createSunGlintMatrix(0.55f, 4400L));
    private static final TextureTransform ARMOR_RAIN_TRANSFORM = new TextureTransform(
            "gw_armor_rain_sheen", () -> createRainSheenMatrix(1.6f, 2200L));
    private static final TextureTransform ITEM_RAIN_TRANSFORM = new TextureTransform(
            "gw_item_rain_sheen", () -> createRainSheenMatrix(1.2f, 2200L));

    private WeatheringRenderTypes() {
    }

    public static void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;

        float[] sunIntensities = {0.42f, 0.70f, 1.00f};
        float[] rainIntensities = {0.42f, 0.72f, 1.00f};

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
        // Smooth diagonal sweep across the ribbon texture; dark gap in texture provides a calm natural pause
        return new Matrix4f()
                .translation(-progress, progress * 0.35f, 0.0f)
                .rotateZ((float) Math.toRadians(28.0))
                .scale(uvScale);
    }

    private static Matrix4f createRainSheenMatrix(float uvScale, long cycleMillis) {
        float progress = (Util.getMillis() % cycleMillis) / (float) cycleMillis;
        float gentleSway = (float) Math.sin(progress * Math.PI * 2.0) * 0.015f;
        // Negative V offset moves wet streaks smoothly downward along armor & blades at full FPS
        return new Matrix4f()
                .translation(gentleSway, -progress, 0.0f)
                .scale(uvScale);
    }

    /**
     * Generates a silky-smooth 256x256 seamless metallic sunlight sheen texture:
     * a warm pearl-gold primary specular ribbon + thin crisp companion highlight,
     * separated by clean black rest space so the gleam glides gracefully instead of strobing.
     */
    public static int[] generateSunGlintTexture(int size, float intensity) {
        int[] argb = new int[size * size];

        for (int y = 0; y < size; y++) {
            float v = y / (float) size;
            int row = y * size;
            for (int x = 0; x < size; x++) {
                float u = x / (float) size;

                // Seamless periodic distance along u (ribbon sits around u = 0.20, leaving 75% calm rest space)
                float dMain = wrappedDist(u, 0.20f);
                float dTwin = wrappedDist(u, 0.31f);

                // Subtle organic silky modulation along length v so it feels like real anisotropic metal reflection
                float silkWave = 0.86f + 0.14f * (float) Math.sin(v * Math.PI * 4.0 + u * Math.PI * 2.0);

                // Smooth Gaussian falloff for silky smooth anti-aliased shine
                float mainRibbon = (float) Math.exp(-(dMain * dMain) / (2.0 * 0.032 * 0.032));
                float twinRibbon = (float) Math.exp(-(dTwin * dTwin) / (2.0 * 0.014 * 0.014)) * 0.45f;

                float lum = ProceduralNoise.clamp01((mainRibbon + twinRibbon) * silkWave) * intensity;
                if (lum < 0.015f) {
                    argb[row + x] = 0x00000000;
                    continue;
                }

                // Classy warm sunlight specular tone (subtle champagne-white — never blinding!)
                int r = Math.min(255, Math.round(lum * 165.0f));
                int g = Math.min(255, Math.round(lum * 156.0f));
                int b = Math.min(255, Math.round(lum * 134.0f));
                int a = Math.min(255, Math.max(28, Math.round(lum * 255.0f)));
                argb[row + x] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return argb;
    }

    /**
     * Generates a 256x256 seamless flowing rainwater sheen texture:
     * fine glistening vertical rain rivulets + subtle soft wet specular reflection ripples.
     */
    public static int[] generateRainSheenTexture(int size, float intensity) {
        int[] argb = new int[size * size];

        // 28 fine vertical rainwater rivulets wrapped seamlessly across [0..1]
        final int streakCount = 28;
        float[] streakU = new float[streakCount];
        float[] streakV = new float[streakCount];
        float[] streakLen = new float[streakCount];
        float[] streakWidth = new float[streakCount];
        float[] streakBright = new float[streakCount];

        for (int i = 0; i < streakCount; i++) {
            streakU[i] = ProceduralNoise.hashFloat(i, 1, 0x51A7BEEF);
            streakV[i] = ProceduralNoise.hashFloat(i, 2, 0x51A7BEEF);
            streakLen[i] = 0.09f + ProceduralNoise.hashFloat(i, 3, 0x51A7BEEF) * 0.14f;
            streakWidth[i] = 0.0055f + ProceduralNoise.hashFloat(i, 4, 0x51A7BEEF) * 0.0045f;
            streakBright[i] = 0.55f + ProceduralNoise.hashFloat(i, 5, 0x51A7BEEF) * 0.45f;
        }

        for (int y = 0; y < size; y++) {
            float v = y / (float) size;
            int row = y * size;
            for (int x = 0; x < size; x++) {
                float u = x / (float) size;

                // Soft wet specular ripple sheen underneath the falling droplets
                float ripple = 0.5f + 0.5f * (float) Math.sin((u * 3.0 + v * 2.0) * Math.PI * 2.0);
                float wetGlow = ripple * ripple * 0.18f;

                float dropGlow = 0.0f;
                for (int i = 0; i < streakCount; i++) {
                    float du = wrappedDist(u, streakU[i]);
                    if (du > streakWidth[i] * 3.2f) {
                        continue;
                    }
                    // Signed wrapped vertical distance behind the falling droplet head (tail trails upward)
                    float dv = v - streakV[i];
                    if (dv > 0.5f) dv -= 1.0f;
                    if (dv < -0.5f) dv += 1.0f;

                    // Droplet head at dv = 0, graceful tapered trail above (dv in [-streakLen..0])
                    if (dv <= 0.018f && dv >= -streakLen[i]) {
                        float widthFalloff = (float) Math.exp(-(du * du) / (2.0 * streakWidth[i] * streakWidth[i]));
                        float lenProfile;
                        if (dv > 0.0f) {
                            float t = dv / 0.018f;
                            lenProfile = 1.0f - t * t;
                        } else {
                            float t = 1.0f + dv / streakLen[i];
                            lenProfile = t * t * 0.90f;
                        }
                        dropGlow = Math.max(dropGlow, widthFalloff * lenProfile * streakBright[i]);
                    }
                }

                float lum = ProceduralNoise.clamp01(wetGlow + dropGlow) * intensity;
                if (lum < 0.018f) {
                    argb[row + x] = 0x00000000;
                    continue;
                }

                // Crisp bright glistening sky-water specular tint (reads cleanly even on bright diamond armor!)
                int r = Math.min(255, Math.round(lum * 155.0f));
                int g = Math.min(255, Math.round(lum * 212.0f));
                int b = Math.min(255, Math.round(lum * 255.0f));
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
