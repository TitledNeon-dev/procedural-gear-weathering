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
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Matrix4f;

/**
 * Hardware-accelerated 60-240 FPS GPU RenderTypes for:
 * <ul>
 *   <li><b>Pristine Sunlit Glint:</b> rare, crisp, narrow white-gold metallic sunbeam flash (every ~6.5s).</li>
 *   <li><b>Rain Droplets:</b> distinct teardrop water beads rolling strictly downward with world gravity
 *       on armor, 1st-person blades (-25 deg), and 3rd-person blades (-127 deg).</li>
 *   <li><b>Thunderstorm Static:</b> razor-sharp occasional electric cyan-white micro-arcs snapping across
 *       metal armor and blades during thunderstorms &amp; nearby lightning strikes (zero haze).</li>
 *   <li><b>Nether Embers:</b> Z-aligned fullbright emissive passes for both armor AND held weapons/tools.</li>
 * </ul>
 */
public final class WeatheringRenderTypes {
    private static final int SHEEN_TEX_SIZE = 256;
    private static final int TIER_COUNT = 3; // 0 = subtle, 1 = medium, 2 = strong

    private static boolean initialized;

    private static final Identifier[] SUN_GLINT_TEX = new Identifier[TIER_COUNT];
    private static final Identifier[] RAIN_SHEEN_TEX = new Identifier[TIER_COUNT];
    private static final Identifier[] STORM_STATIC_TEX = new Identifier[TIER_COUNT];

    private static final RenderType[] ARMOR_SUN_GLINT = new RenderType[TIER_COUNT];
    private static final RenderType[] ITEM_SUN_GLINT = new RenderType[TIER_COUNT];
    private static final RenderType[] ARMOR_RAIN_SHEEN = new RenderType[TIER_COUNT];
    private static final RenderType[] ITEM_RAIN_FIRST_PERSON = new RenderType[TIER_COUNT];
    private static final RenderType[] ITEM_RAIN_THIRD_PERSON = new RenderType[TIER_COUNT];
    private static final RenderType[] ITEM_RAIN_WORLD = new RenderType[TIER_COUNT];
    private static final RenderType[] ARMOR_STORM_STATIC = new RenderType[TIER_COUNT];
    private static final RenderType[] ITEM_STORM_STATIC = new RenderType[TIER_COUNT];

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

    // Snappy periodic electric static micro-arc bursts (~3.2s cycle with clean calm gaps)
    private static final TextureTransform ARMOR_STORM_TRANSFORM = new TextureTransform(
            "gw_armor_storm_static", () -> createStormStaticMatrix(1.15f, 3200L));
    private static final TextureTransform ITEM_STORM_TRANSFORM = new TextureTransform(
            "gw_item_storm_static", () -> createStormStaticMatrix(1.05f, 2900L));

    private WeatheringRenderTypes() {
    }

    public static void ensureInitialized() {
        if (initialized) {
            return;
        }
        initialized = true;

        float[] sunIntensities = {0.42f, 0.70f, 1.00f};
        float[] rainIntensities = {0.45f, 0.75f, 1.00f};
        float[] stormIntensities = {0.45f, 0.75f, 1.00f};

        for (int tier = 0; tier < TIER_COUNT; tier++) {
            SUN_GLINT_TEX[tier] = registerSheenTexture(
                    "gpu/sun_glint_" + tier,
                    generateSunGlintTexture(SHEEN_TEX_SIZE, sunIntensities[tier])
            );
            RAIN_SHEEN_TEX[tier] = registerSheenTexture(
                    "gpu/rain_sheen_" + tier,
                    generateRainSheenTexture(SHEEN_TEX_SIZE, rainIntensities[tier])
            );
            STORM_STATIC_TEX[tier] = registerSheenTexture(
                    "gpu/storm_static_" + tier,
                    generateStormStaticTexture(SHEEN_TEX_SIZE, stormIntensities[tier])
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

            ARMOR_STORM_STATIC[tier] = createGlintRenderType(
                    "gw_armor_storm_static_" + tier, STORM_STATIC_TEX[tier], ARMOR_STORM_TRANSFORM, true);
            ITEM_STORM_STATIC[tier] = createGlintRenderType(
                    "gw_item_storm_static_" + tier, STORM_STATIC_TEX[tier], ITEM_STORM_TRANSFORM, false);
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

    public static RenderType itemRainSheen(float wetness, ItemDisplayContext displayContext) {
        ensureInitialized();
        int tier = toTier(wetness);
        if (displayContext.firstPerson()) {
            return ITEM_RAIN_FIRST_PERSON[tier];
        }
        if (displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || displayContext == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) {
            return ITEM_RAIN_THIRD_PERSON[tier];
        }
        return ITEM_RAIN_WORLD[tier];
    }

    public static RenderType armorStormStatic(float charge) {
        ensureInitialized();
        return ARMOR_STORM_STATIC[toTier(charge)];
    }

    public static RenderType itemStormStatic(float charge) {
        ensureInitialized();
        return ITEM_STORM_STATIC[toTier(charge)];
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

    /** Fullbright emissive pass for held weapons &amp; tools so Nether embers glow in dark caves. */
    public static RenderType itemEmissive(Identifier textureId) {
        return RenderType.create(
                "gw_item_emissive",
                RenderSetup.builder(RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE)
                        .withTexture("Sampler0", textureId)
                        .useOverlay()
                        .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
                        .setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET)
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
                if (STORM_STATIC_TEX[tier] != null) tm.release(STORM_STATIC_TEX[tier]);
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

    private static Matrix4f createRainGravityMatrix(double gravityAngleDeg, float uvScale, long cycleMillis) {
        float progress = (Util.getMillis() % cycleMillis) / (float) cycleMillis;
        Matrix4f mat = new Matrix4f().translation(0.0f, -progress, 0.0f);
        if (gravityAngleDeg != 0.0) {
            mat.rotateZ((float) Math.toRadians(gravityAngleDeg));
        }
        return mat.scale(uvScale);
    }

    /**
     * Crackle-snapping electric static matrix: delivers crisp ~0.85s bursts of darting micro-arcs
     * every ~3.2s with calm resting gaps in between (sampling guaranteed-transparent (0,0) during rest)
     * so thunderstorms feel dramatic without overwhelming the rain droplets.
     */
    private static Matrix4f createStormStaticMatrix(float uvScale, long cycleMillis) {
        long ms = Util.getMillis();
        float cyclePhase = (ms % cycleMillis) / (float) cycleMillis;
        // Brief double-crack burst windows: [0.00..0.16] and [0.22..0.32], then calm rest until next cycle
        boolean bursting = cyclePhase < 0.16f || (cyclePhase >= 0.22f && cyclePhase < 0.32f);
        if (!bursting) {
            return new Matrix4f().scale(0.0f);
        }
        long step = ms / 95L; // ~10.5 Hz crisp electric snap during burst
        float tx = ProceduralNoise.hashFloat((int) (step & 0xFFFF), 7, 0x3A5B7C9D);
        float ty = ProceduralNoise.hashFloat((int) (step & 0xFFFF), 13, 0x7C9D1B3F);
        float angle = (ProceduralNoise.hashFloat((int) (step & 0xFFFF), 19, 0x5E7F91A3) - 0.5f) * 45.0f;
        return new Matrix4f()
                .translation(tx, ty, 0.0f)
                .rotateZ((float) Math.toRadians(angle))
                .scale(uvScale);
    }

    public static int[] generateSunGlintTexture(int size, float intensity) {
        int[] argb = new int[size * size];

        for (int y = 0; y < size; y++) {
            float v = y / (float) size;
            int row = y * size;
            for (int x = 0; x < size; x++) {
                float u = x / (float) size;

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

    public static int[] generateRainSheenTexture(int size, float intensity) {
        int[] argb = new int[size * size];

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
            radV[i] = radU[i] * 1.55f;
            tailLen[i] = 0.050f + ProceduralNoise.hashFloat(i, 4, 0x91B7E3A5) * 0.040f;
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

                    if (dy >= -radV[i] * 1.6f && dy <= radV[i] * 1.25f) {
                        float nx = dx / radU[i];
                        float ny = dy / radV[i];
                        float widthScale = ny < 0.0f ? (1.0f + ny * 0.32f) : 1.0f;
                        if (widthScale > 0.15f) {
                            float rx = nx / widthScale;
                            float r2 = rx * rx + ny * ny;
                            if (r2 < 1.0f) {
                                float dome = (float) Math.sqrt(1.0f - r2);
                                float rim = 0.38f + 0.62f * (1.0f - dome * 0.55f) * (ny > 0 ? 1.15f : 0.85f);
                                bodyGlow = Math.max(bodyGlow, dome * rim * bright[i]);

                                float sx = nx + 0.25f;
                                float sy = ny - 0.15f;
                                float spec = (float) Math.exp(-(sx * sx + sy * sy) / 0.14);
                                specHighlight = Math.max(specHighlight, spec * bright[i]);
                            }
                        }
                    }

                    if (dy < 0.0f && dy >= -tailLen[i]) {
                        float t = 1.0f + dy / tailLen[i];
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

    /**
     * Generates a sparse 256x256 electric static texture with crisp jagged cyan-white micro-bolts
     * (ZERO background fog — ~94% transparent so only sharp lightning arcs snap briefly across metal).
     */
    public static int[] generateStormStaticTexture(int size, float intensity) {
        int[] argb = new int[size * size];

        // 5 sparse micro-arcs made of 4 connected jagged segments each
        final int arcCount = 5;
        final int segsPerArc = 4;
        float[][] x0 = new float[arcCount][segsPerArc];
        float[][] y0 = new float[arcCount][segsPerArc];
        float[][] x1 = new float[arcCount][segsPerArc];
        float[][] y1 = new float[arcCount][segsPerArc];

        for (int a = 0; a < arcCount; a++) {
            float cx = 0.08f + ProceduralNoise.hashFloat(a, 10, 0x4E8A2C61) * 0.84f;
            float cy = (a + 0.25f) / arcCount;
            for (int s = 0; s < segsPerArc; s++) {
                float nx = cx + (ProceduralNoise.hashFloat(a * 17 + s, 21, 0x4E8A2C61) - 0.5f) * 0.14f;
                float ny = cy + 0.025f + ProceduralNoise.hashFloat(a * 17 + s, 22, 0x4E8A2C61) * 0.045f;
                x0[a][s] = cx;
                y0[a][s] = cy;
                x1[a][s] = nx;
                y1[a][s] = ny;
                cx = nx;
                cy = ny;
            }
        }

        for (int y = 0; y < size; y++) {
            float v = y / (float) size;
            int row = y * size;
            for (int x = 0; x < size; x++) {
                float u = x / (float) size;
                float minDist = 1.0f;

                for (int a = 0; a < arcCount; a++) {
                    for (int s = 0; s < segsPerArc; s++) {
                        float d = wrappedSegmentDist(u, v, x0[a][s], y0[a][s], x1[a][s], y1[a][s]);
                        if (d < minDist) {
                            minDist = d;
                        }
                    }
                }

                if (minDist > 0.022f || (u < 0.04f && v < 0.04f) || (u > 0.96f && v > 0.96f)
                        || (u < 0.04f && v > 0.96f) || (u > 0.96f && v < 0.04f)) {
                    argb[row + x] = 0x00000000;
                    continue;
                }

                float core = (float) Math.exp(-(minDist * minDist) / (2.0 * 0.0032 * 0.0032));
                float halo = (float) Math.exp(-(minDist * minDist) / (2.0 * 0.0095 * 0.0095)) * 0.48f;
                float lum = ProceduralNoise.clamp01(core + halo) * intensity;
                if (lum < 0.04f) {
                    argb[row + x] = 0x00000000;
                    continue;
                }

                float whiteMix = ProceduralNoise.clamp01(core * 1.3f);
                int r = Math.min(255, Math.round(ProceduralNoise.lerp(105.0f, 245.0f, whiteMix) * lum));
                int g = Math.min(255, Math.round(ProceduralNoise.lerp(205.0f, 252.0f, whiteMix) * lum));
                int b = Math.min(255, Math.round(ProceduralNoise.lerp(255.0f, 255.0f, whiteMix) * lum));
                int alpha = Math.min(255, Math.max(40, Math.round(lum * 255.0f)));
                argb[row + x] = (alpha << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return argb;
    }

    private static float wrappedSegmentDist(float px, float py, float x1, float y1, float x2, float y2) {
        float best = 1.0f;
        for (int ox = -1; ox <= 1; ox++) {
            float sx = px + ox;
            if (Math.abs(sx - x1) > 0.25f && Math.abs(sx - x2) > 0.25f) continue;
            for (int oy = -1; oy <= 1; oy++) {
                float sy = py + oy;
                float dx = x2 - x1;
                float dy = y2 - y1;
                float lenSq = dx * dx + dy * dy;
                float t = lenSq < 1e-6f ? 0.0f : ProceduralNoise.clamp01(((sx - x1) * dx + (sy - y1) * dy) / lenSq);
                float d = (float) Math.hypot(sx - (x1 + t * dx), sy - (y1 + t * dy));
                if (d < best) best = d;
            }
        }
        return best;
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
