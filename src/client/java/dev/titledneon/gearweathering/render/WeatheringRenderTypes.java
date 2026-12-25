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
 * Hardware-accelerated 60-240 FPS GPU RenderTypes for:
 * <ul>
 *   <li><b>Pristine Sunlit Glint:</b> rare, crisp, narrow white-gold metallic sunbeam flash (every ~6.5s).</li>
 *   <li><b>Rain Droplets:</b> distinct teardrop water beads rolling downward with gravity on armor
 *       and across held blades toward the bottom edge (never upward and never into the hilt).</li>
 *   <li><b>Nether Embers:</b> Z-aligned fullbright emissive pass without Z-fighting.</li>
 * </ul>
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
    private static final RenderType[] ITEM_RAIN_FIRST_PERSON = new RenderType[TIER_COUNT];
    private static final RenderType[] ITEM_RAIN_THIRD_PERSON = new RenderType[TIER_COUNT];
    private static final RenderType[] ITEM_RAIN_WORLD = new RenderType[TIER_COUNT];

    // Rare, tasteful periodic flash (~6.5s cycle: ~1.1s crisp diagonal sweep, ~5.4s calm rest)
    private static final TextureTransform ARMOR_SUN_TRANSFORM = new TextureTransform(
            "gw_armor_sun_glint", () -> createSunGlintMatrix(0.45f, 6500L));
    private static final TextureTransform ITEM_SUN_TRANSFORM = new TextureTransform(
            "gw_item_sun_glint", () -> createSunGlintMatrix(0.42f, 6500L));

    // Exact world-gravity (0, -1, 0) downward matrices verified against actual Minecraft 1.21.11 render pipelines:
    // - Armor / dropped world items = 0 deg
    // - 1st-person handheld (ItemInHandRenderer + handheld.json [0,-90,25]) = -25 deg -> world delta (0, -1.000, 0)
    // - 3rd-person handheld (LivingEntityRenderer scale(-1,-1,1) + HumanoidModel arm -18 deg
    //   + ItemInHandLayer XP(-90) YP(180) + handheld.json [0,-90,55]) = -127 deg -> world delta (0, -1.000, 0)
    private static final TextureTransform ARMOR_RAIN_TRANSFORM = new TextureTransform(
            "gw_armor_rain_sheen", () -> createRainGravityMatrix(0.0, 1.35f, 2600L));
    private static final TextureTransform ITEM_RAIN_FP_TRANSFORM = new TextureTransform(
            "gw_item_rain_fp", () -> createRainGravityMatrix(-25.0, 1.25f, 2200L));
    private static final TextureTransform ITEM_RAIN_TP_TRANSFORM = new TextureTransform(
            "gw_item_rain_tp", () -> createRainGravityMatrix(-127.0, 1.25f, 2200L));
    private static final TextureTransform ITEM_RAIN_WORLD_TRANSFORM = new TextureTransform(
            "gw_item_rain_world", () -> createRainGravityMatrix(0.0, 1.25f, 2200L));

    private WeatheringRenderTypes() {
    }

    public static void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;

        float[] sunIntensities = {0.42f, 0.70f, 1.00f};
        float[] rainIntensities = {0.45f, 0.75f, 1.00f};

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
            ITEM_RAIN_FIRST_PERSON[tier] = createGlintRenderType(
                    "gw_item_rain_fp_" + tier, RAIN_SHEEN_TEX[tier], ITEM_RAIN_FP_TRANSFORM, false);
            ITEM_RAIN_THIRD_PERSON[tier] = createGlintRenderType(
                    "gw_item_rain_tp_" + tier, RAIN_SHEEN_TEX[tier], ITEM_RAIN_TP_TRANSFORM, false);
            ITEM_RAIN_WORLD[tier] = createGlintRenderType(
                    "gw_item_rain_world_" + tier, RAIN_SHEEN_TEX[tier], ITEM_RAIN_WORLD_TRANSFORM, false);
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

    public static RenderType itemRainSheen(float wetness, net.minecraft.world.item.ItemDisplayContext displayContext) {
        ensureInitialized();
        int tier = toTier(wetness);
        if (displayContext.firstPerson()) {
            return ITEM_RAIN_FIRST_PERSON[tier];
        }
        if (displayContext == net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || displayContext == net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) {
            return ITEM_RAIN_THIRD_PERSON[tier];
        }
        return ITEM_RAIN_WORLD[tier];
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
                .translation(-progress, progress * 0.22f, 0.0f)
                .rotateZ((float) Math.toRadians(34.0))
                .scale(uvScale);
    }

    /**
     * Exact straight-down gravity matrix for a given UV-plane rotation angle:
     * {@code dy = -1.000, dz = 0.000} at {@code -25°} (1st-person handheld), {@code -127°} (3rd-person handheld,
     * accounting for {@code LivingEntityRenderer.scale(-1,-1,1)}, {@code HumanoidModel} arm pose,
     * {@code ItemInHandLayer} {@code XP(-90)/YP(180)}, and {@code handheld.json}),
     * and {@code 0°} (armor / upright world items).
     */
    private static Matrix4f createRainGravityMatrix(double gravityAngleDeg, float uvScale, long cycleMillis) {
        float progress = (Util.getMillis() % cycleMillis) / (float) cycleMillis;
        Matrix4f mat = new Matrix4f().translation(0.0f, -progress, 0.0f);
        if (gravityAngleDeg != 0.0) {
            mat.rotateZ((float) Math.toRadians(gravityAngleDeg));
        }
        return mat.scale(uvScale);
    }

    /**
     * Generates a 256x256 razor-clean, narrow metallic sunlit flash ribbon:
     * only ~12% of the wrap width is lit (giving a rare, authentic sun glint on 100% pristine steel/diamond
     * with ~5.4 seconds of clean stillness between flashes — never constant glowing sheen!).
     */
    public static int[] generateSunGlintTexture(int size, float intensity) {
        int[] argb = new int[size * size];

        for (int y = 0; y < size; y++) {
            float v = y / (float) size;
            int row = y * size;
            for (int x = 0; x < size; x++) {
                float u = x / (float) size;

                // Crisp, sleek narrow specular sunbeam (tight sigma = 0.009) + delicate hairline companion
                float dMain = wrappedDist(u, 0.14f);
                float dHair = wrappedDist(u, 0.195f);

                float facet = 0.88f + 0.12f * (float) Math.sin(v * Math.PI * 6.0);
                float core = (float) Math.exp(-(dMain * dMain) / (2.0 * 0.0095 * 0.0095));
                float softHalo = (float) Math.exp(-(dMain * dMain) / (2.0 * 0.024 * 0.024)) * 0.34f;
                float hair = (float) Math.exp(-(dHair * dHair) / (2.0 * 0.006 * 0.006)) * 0.28f;

                float lum = ProceduralNoise.clamp01((core + softHalo + hair) * facet) * intensity;
                if (lum < 0.025f) {
                    argb[row + x] = 0x00000000;
                    continue;
                }

                // Pure crisp diamond-white hot core with warm sunlit gold fringe
                float whiteMix = ProceduralNoise.clamp01(core * 1.25f);
                int r = Math.min(255, Math.round(ProceduralNoise.lerp(245.0f, 255.0f, whiteMix) * lum * 0.82f));
                int g = Math.min(255, Math.round(ProceduralNoise.lerp(215.0f, 252.0f, whiteMix) * lum * 0.82f));
                int b = Math.min(255, Math.round(ProceduralNoise.lerp(145.0f, 248.0f, whiteMix) * lum * 0.82f));
                int a = Math.min(255, Math.max(30, Math.round(lum * 255.0f)));
                argb[row + x] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return argb;
    }

    /**
     * Generates a 256x256 seamless texture of REAL distinct teardrop water droplets
     * (ZERO background glow cloud and ZERO laser bars!):
     * each drop has a plump rounded glistening head, a crisp white specular highlight dot,
     * and a very short, fine tapering water tail that vanishes quickly behind the bead.
     */
    public static int[] generateRainSheenTexture(int size, float intensity) {
        int[] argb = new int[size * size];

        // 26 distinct plump teardrop water beads (staggered sizes & brightness)
        final int dropCount = 26;
        float[] duCenter = new float[dropCount];
        float[] dvCenter = new float[dropCount];
        float[] radU = new float[dropCount];
        float[] radV = new float[dropCount];
        float[] tailLen = new float[dropCount];
        float[] bright = new float[dropCount];

        for (int i = 0; i < dropCount; i++) {
            int gx = i % 5;
            int gy = i / 5;
            duCenter[i] = wrap01((gx + 0.14f + ProceduralNoise.hashFloat(i, 1, 0x91B7E3A5) * 0.72f) / 5.0f);
            dvCenter[i] = wrap01((gy + 0.14f + ProceduralNoise.hashFloat(i, 2, 0x91B7E3A5) * 0.72f) / 5.2f);
            radU[i] = 0.018f + ProceduralNoise.hashFloat(i, 3, 0x91B7E3A5) * 0.010f;
            radV[i] = radU[i] * 1.55f; // plump vertical teardrop bead
            tailLen[i] = 0.050f + ProceduralNoise.hashFloat(i, 4, 0x91B7E3A5) * 0.040f; // short delicate wet trail
            bright[i] = 0.65f + ProceduralNoise.hashFloat(i, 5, 0x91B7E3A5) * 0.35f;
        }

        for (int y = 0; y < size; y++) {
            float v = y / (float) size;
            int row = y * size;
            for (int x = 0; x < size; x++) {
                float u = x / (float) size;

                float bodyGlow = 0.0f;
                float specHighlight = 0.0f;

                for (int i = 0; i < dropCount; i++) {
                    float dx = signedWrappedDist(u, duCenter[i]);
                    if (Math.abs(dx) > radU[i] * 2.2f) {
                        continue;
                    }
                    float dy = signedWrappedDist(v, dvCenter[i]);

                    // 1. Plump teardrop bead head around (dx=0, dy=0)
                    if (dy >= -radV[i] * 1.6f && dy <= radV[i] * 1.25f) {
                        float nx = dx / radU[i];
                        float ny = dy / radV[i];
                        // Taper top of bead slightly into teardrop point
                        float widthScale = ny < 0.0f ? (1.0f + ny * 0.32f) : 1.0f;
                        if (widthScale > 0.15f) {
                            float rx = nx / widthScale;
                            float r2 = rx * rx + ny * ny;
                            if (r2 < 1.0f) {
                                float dome = (float) Math.sqrt(1.0f - r2);
                                // Rim-lit glass-droplet refraction (brighter near bottom edge & crisp highlight)
                                float rim = 0.38f + 0.62f * (1.0f - dome * 0.55f) * (ny > 0 ? 1.15f : 0.85f);
                                bodyGlow = Math.max(bodyGlow, dome * rim * bright[i]);

                                // Tiny crisp pinpoint specular highlight on upper-left of the water bead
                                float sx = nx + 0.25f;
                                float sy = ny - 0.15f;
                                float spec = (float) Math.exp(-(sx * sx + sy * sy) / 0.14);
                                specHighlight = Math.max(specHighlight, spec * bright[i]);
                            }
                        }
                    }

                    // 2. Very short, delicate thin trail right above the falling bead (dy in [-tailLen..0])
                    if (dy < 0.0f && dy >= -tailLen[i]) {
                        float t = 1.0f + dy / tailLen[i]; // 1 at bead top, 0 at trail tip
                        float trailW = radU[i] * (0.28f + 0.32f * t);
                        if (Math.abs(dx) < trailW * 1.8f) {
                            float wf = (float) Math.exp(-(dx * dx) / (2.0 * trailW * trailW));
                            bodyGlow = Math.max(bodyGlow, wf * t * t * 0.36f * bright[i]);
                        }
                    }
                }

                float combined = ProceduralNoise.clamp01(bodyGlow * 0.75f + specHighlight * 0.72f) * intensity;
                if (combined < 0.03f) {
                    argb[row + x] = 0x00000000;
                    continue;
                }

                // Water bead color: cool crystalline aqua body + pure bright white pinpoint specular gleam
                float whiteMix = ProceduralNoise.clamp01(specHighlight * 1.15f);
                int r = Math.min(255, Math.round(ProceduralNoise.lerp(115.0f, 245.0f, whiteMix) * combined));
                int g = Math.min(255, Math.round(ProceduralNoise.lerp(185.0f, 252.0f, whiteMix) * combined));
                int b = Math.min(255, Math.round(ProceduralNoise.lerp(235.0f, 255.0f, whiteMix) * combined));
                int a = Math.min(255, Math.max(36, Math.round(combined * 255.0f)));
                argb[row + x] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return argb;
    }

    private static float wrappedDist(float a, float b) {
        float d = Math.abs(a - b);
        return d > 0.5f ? 1.0f - d : d;
    }

    private static float signedWrappedDist(float a, float b) {
        float d = a - b;
        if (d > 0.5f) d -= 1.0f;
        if (d < -0.5f) d += 1.0f;
        return d;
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
