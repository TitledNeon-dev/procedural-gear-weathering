package dev.titledneon.gearweathering.procedural;

import dev.titledneon.gearweathering.state.DurabilityStage;

/**
 * Synthesizes procedural wear (animated pristine sunlit glint, scratches, cracks, real silhouette edge chipping)
 * and environmental weathering (blizzard frost, boot snow, rain wetness streaks, swamp mud, Nether ash & embers)
 * onto any item sprite or armor texture in ARGB ({@code 0xAARRGGBB}) format.
 */
public final class ProceduralWearSynthesizer {
    // Palette anchors (RGB)
    private static final int FROST_LIGHT = 0xE8F8FF;
    private static final int FROST_MID = 0xA6DCF8;
    private static final int FROST_DEEP = 0x76BFE8;

    private static final int SNOW_BRIGHT = 0xF5FBFF;
    private static final int SNOW_SHADE = 0xCFE6F7;

    private static final int WET_DARK = 0x0D223A;
    private static final int RAIN_STREAK_BRIGHT = 0xE4F8FF;
    private static final int RAIN_STREAK_MID = 0x7BC9F5;

    private static final int MUD_LIGHT = 0x5B4128;
    private static final int MUD_DARK = 0x352414;

    private static final int ASH_SOOT = 0x1E1A1A;
    private static final int EMBER_ORANGE = 0xFF6B1A;
    private static final int EMBER_HOT = 0xFFC53D;

    private static final int SUN_GLINT_CORE = 0xFFFFF4;
    private static final int SUN_GLINT_WARM = 0xFFEEB0;

    private ProceduralWearSynthesizer() {
    }

    /**
     * Synthesizes a weathered copy of an item sprite.
     * Supports arbitrary resolutions (16x, 32x, 64x, 128x+) via {@link SpriteMask#scaleFactor()}.
     */
    public static int[] synthesizeItem(int[] baseArgb, SpriteMask mask, int itemSeed, WearParams params) {
        int width = mask.width();
        int height = mask.height();
        int[] out = baseArgb.clone();

        if (params.isIdentity() || mask.opaqueCount() == 0) {
            return out;
        }

        float invScale = 1.0f / mask.scaleFactor();
        // Keep edge chips crisp and proportional: 1px on 16x/32x, 2px on 64x, 4px on 128x.
        int chipMaxDepth = Math.max(1, (mask.scaleFactor() + 1) / 2);

        // Sweeping diagonal sunbeam position across (nx + ny) in [0.22..1.52]
        float glintSweepPos = 0.22f + ((params.glintPhaseStep() - 1) / (float) Math.max(1, WearParams.GLINT_ACTIVE_PHASES - 1)) * 1.30f;

        for (int y = 0; y < height; y++) {
            int row = y * width;
            float ny = mask.normalizedY(y);
            float vy = y * invScale;

            for (int x = 0; x < width; x++) {
                int idx = row + x;
                if (!mask.isOpaque(x, y)) {
                    continue;
                }

                float vx = x * invScale;
                float nx = mask.normalizedX(x);
                int pixel = out[idx];
                int a = (pixel >>> 24) & 0xFF;
                int r = (pixel >>> 16) & 0xFF;
                int g = (pixel >>> 8) & 0xFF;
                int b = pixel & 0xFF;

                int edgeDist = mask.edgeDistance(x, y);
                boolean isWood = mask.isWoodLike(x, y);
                // Tools/swords in Minecraft are oriented diagonally: blade top-right, handle bottom-left.
                float bladeBias = ProceduralNoise.clamp01((1.0f - ny) * 0.65f + nx * 0.35f);
                if (isWood) {
                    bladeBias *= 0.25f;
                }

                // ------------------------------------------------------------------
                // 1. CRITICAL EDGE CHIPPING (<15% durability) — real alpha cutout!
                // ------------------------------------------------------------------
                if (params.allowEdgeChipping()
                        && params.durabilityStage() == DurabilityStage.CRITICAL
                        && edgeDist < chipMaxDepth
                        && !isWood
                        && ny < 0.78f
                        && mask.opaqueNeighborCount(x, y) >= 2) {
                    float chipNoise = ProceduralNoise.fbm2(vx * 0.55f, vy * 0.55f, itemSeed ^ 0x41C64E6D);
                    float chipThreshold = 0.74f - (params.wearSeverity() - 0.70f) * 0.35f;
                    if (chipNoise > chipThreshold && bladeBias > 0.32f) {
                        out[idx] = 0x00000000;
                        continue;
                    }
                }

                // ------------------------------------------------------------------
                // 2. RAIN / WATER WETNESS (wet sheen + animated sliding rain beads)
                // ------------------------------------------------------------------
                if (params.wetnessLevel() > 0.0f) {
                    // Slight wet surface darkening so metal/leather looks slick & soaked
                    float wetDarken = params.wetnessLevel() * 0.20f;
                    r = blendChannel(r, (WET_DARK >>> 16) & 0xFF, wetDarken);
                    g = blendChannel(g, (WET_DARK >>> 8) & 0xFF, wetDarken);
                    b = blendChannel(b, WET_DARK & 0xFF, wetDarken * 0.80f);

                    // Animated water droplets sliding downward along pixel columns
                    int colKey = (int) vx;
                    float colSeed = ProceduralNoise.hashFloat(colKey, 7, itemSeed ^ 0x2468ACE1);
                    if (colSeed > (0.68f - params.wetnessLevel() * 0.34f)) {
                        int dropY = Math.floorMod((int) (colSeed * 19.0f) + params.rainPhaseStep() * 2, 12);
                        int cellY = Math.floorMod((int) vy, 12);
                        if (cellY == dropY) {
                            float beadAlpha = 0.55f + params.wetnessLevel() * 0.32f;
                            r = blendChannel(r, (RAIN_STREAK_BRIGHT >>> 16) & 0xFF, beadAlpha);
                            g = blendChannel(g, (RAIN_STREAK_BRIGHT >>> 8) & 0xFF, beadAlpha);
                            b = blendChannel(b, RAIN_STREAK_BRIGHT & 0xFF, beadAlpha);
                        } else if (cellY == Math.floorMod(dropY - 1, 12)) {
                            float trailAlpha = 0.28f * params.wetnessLevel();
                            r = blendChannel(r, (RAIN_STREAK_MID >>> 16) & 0xFF, trailAlpha);
                            g = blendChannel(g, (RAIN_STREAK_MID >>> 8) & 0xFF, trailAlpha);
                            b = blendChannel(b, RAIN_STREAK_MID & 0xFF, trailAlpha);
                        }
                    }
                }

                // ------------------------------------------------------------------
                // 3. PRISTINE ANIMATED SUNLIT METALLIC GLINT (100% durability)
                // ------------------------------------------------------------------
                if (params.durabilityStage() == DurabilityStage.PRISTINE
                        && params.pristineGlintStrength() > 0.0f
                        && params.glintPhaseStep() > 0
                        && !isWood) {
                    float diagDist = Math.abs((nx + ny) - glintSweepPos);
                    if (diagDist < 0.22f) {
                        float falloff = 1.0f - diagDist / 0.22f;
                        // Sharpen core so a crisp bright sunlight flash glides over the blade
                        float core = falloff * falloff;
                        float edgeSparkle = (edgeDist == 0 && diagDist < 0.09f) ? 0.25f : 0.0f;
                        float sheen = ProceduralNoise.clamp01((core * 0.85f + edgeSparkle) * params.pristineGlintStrength());
                        int glintCol = falloff > 0.55f ? SUN_GLINT_CORE : SUN_GLINT_WARM;
                        r = blendChannel(r, (glintCol >>> 16) & 0xFF, sheen);
                        g = blendChannel(g, (glintCol >>> 8) & 0xFF, sheen);
                        b = blendChannel(b, glintCol & 0xFF, sheen);
                    }
                }

                // ------------------------------------------------------------------
                // 4. SCRATCHES (<50%) & DEEP FRACTURE CRACKS (<15%)
                // ------------------------------------------------------------------
                if (params.wearSeverity() > 0.0f) {
                    float scratchCoordA = (vx * 0.9f - vy * 0.55f);
                    float scratchCoordB = (vx * 0.35f + vy * 0.9f);
                    float scratchLine = ProceduralNoise.worleyEdge(scratchCoordA * 0.55f, scratchCoordB * 0.28f, itemSeed ^ 0x1337BEEF);
                    float scratchWidth = 0.045f + params.wearSeverity() * 0.055f;

                    if (scratchLine < scratchWidth && (bladeBias > 0.25f || params.wearSeverity() > 0.65f)) {
                        float strength = (1.0f - scratchLine / scratchWidth) * Math.min(0.68f, params.wearSeverity() * 0.85f);
                        boolean highlight = ((x + y) & 1) == 0 && scratchLine > scratchWidth * 0.45f;
                        if (highlight && !isWood) {
                            r = blendChannel(r, 235, strength * 0.45f);
                            g = blendChannel(g, 240, strength * 0.48f);
                            b = blendChannel(b, 248, strength * 0.52f);
                        } else {
                            r = blendChannel(r, (int) (r * 0.38f), strength);
                            g = blendChannel(g, (int) (g * 0.38f), strength);
                            b = blendChannel(b, (int) (b * 0.42f), strength);
                        }
                    }

                    if (edgeDist == 0 && !isWood) {
                        float notchHash = ProceduralNoise.hashFloat((int) vx, (int) vy, itemSeed ^ 0x7F4A7C15);
                        if (notchHash > (0.86f - params.wearSeverity() * 0.25f)) {
                            r = (int) (r * 0.45f);
                            g = (int) (g * 0.45f);
                            b = (int) (b * 0.48f);
                        }
                    }

                    if (params.durabilityStage() == DurabilityStage.CRITICAL) {
                        float crackDist = ProceduralNoise.worleyEdge(vx * 0.38f, vy * 0.38f, itemSeed ^ 0x6B8B4567);
                        float crackThreshold = 0.075f + (params.wearSeverity() - 0.70f) * 0.14f;
                        if (crackDist < crackThreshold) {
                            float crackIntensity = (1.0f - crackDist / crackThreshold) * 0.88f;
                            r = blendChannel(r, 18, crackIntensity);
                            g = blendChannel(g, 18, crackIntensity);
                            b = blendChannel(b, 22, crackIntensity);
                        }
                    }
                }

                // ------------------------------------------------------------------
                // 5. SWAMP MUD SPLATTER (bottom-up growth)
                // ------------------------------------------------------------------
                if (params.mudLevel() > 0.0f) {
                    float mudNoise = ProceduralNoise.fbm2(vx * 0.65f, vy * 0.65f, itemSeed ^ 0x2B992DD);
                    float mudCoverage = params.mudLevel() * 0.88f;
                    float mudScore = (ny * 0.72f + mudNoise * 0.48f);
                    if (mudScore > (1.12f - mudCoverage)) {
                        float t = ProceduralNoise.clamp01((mudScore - (1.12f - mudCoverage)) * 3.0f) * 0.82f;
                        int mudCol = mudNoise > 0.54f ? MUD_LIGHT : MUD_DARK;
                        r = blendChannel(r, (mudCol >>> 16) & 0xFF, t);
                        g = blendChannel(g, (mudCol >>> 8) & 0xFF, t);
                        b = blendChannel(b, mudCol & 0xFF, t);
                    }
                }

                // ------------------------------------------------------------------
                // 6. NETHER ASH & SMOLDERING EMBERS
                // ------------------------------------------------------------------
                if (params.ashEmberLevel() > 0.0f) {
                    float sootNoise = ProceduralNoise.fbm2(vx * 0.55f, vy * 0.55f, itemSeed ^ 0x55AA33CC);
                    float sootThreshold = 0.82f - params.ashEmberLevel() * 0.52f;
                    if (sootNoise > sootThreshold) {
                        float sootAlpha = ProceduralNoise.clamp01((sootNoise - sootThreshold) * 2.4f) * 0.65f * params.ashEmberLevel();
                        r = blendChannel(r, (ASH_SOOT >>> 16) & 0xFF, sootAlpha);
                        g = blendChannel(g, (ASH_SOOT >>> 8) & 0xFF, sootAlpha);
                        b = blendChannel(b, ASH_SOOT & 0xFF, sootAlpha);
                    }

                    float emberSeed = ProceduralNoise.hashFloat((int) vx, (int) vy, itemSeed ^ 0xDEADBEEF);
                    float pulse = 0.5f + 0.5f * (float) Math.sin((params.emberPhaseStep() * Math.PI * 0.5) + emberSeed * 6.283f);
                    float emberCutoff = 0.93f - params.ashEmberLevel() * 0.07f;
                    if ((edgeDist <= mask.scaleFactor() || sootNoise > 0.68f) && emberSeed > emberCutoff) {
                        int emberCol = pulse > 0.65f ? EMBER_HOT : EMBER_ORANGE;
                        float emberAlpha = (0.45f + 0.50f * pulse) * params.ashEmberLevel();
                        r = blendChannel(r, (emberCol >>> 16) & 0xFF, emberAlpha);
                        g = blendChannel(g, (emberCol >>> 8) & 0xFF, emberAlpha);
                        b = blendChannel(b, emberCol & 0xFF, emberAlpha);
                    }
                }

                // ------------------------------------------------------------------
                // 7. BLIZZARD PIXEL FROST CRYSTALLIZATION (top edges & guard)
                // ------------------------------------------------------------------
                if (params.frostLevel() > 0.0f) {
                    float frostNoise = ProceduralNoise.fbm2(vx * 0.72f, vy * 0.72f, itemSeed ^ 0x1F2E3D4C);
                    float edgeBoost = edgeDist == 0 ? 0.34f : (edgeDist <= mask.scaleFactor() ? 0.16f : 0.0f);
                    float guardBand = Math.max(0.0f, 1.0f - Math.abs(ny - 0.62f) * 5.0f) * 0.25f;
                    float topBias = (1.0f - ny) * 0.45f + guardBand + edgeBoost;
                    float frostScore = topBias + frostNoise * 0.50f;
                    float frostThreshold = 1.16f - params.frostLevel() * 0.85f;

                    if (frostScore > frostThreshold) {
                        float t = ProceduralNoise.clamp01((frostScore - frostThreshold) * 3.2f) * 0.86f;
                        int frostCol;
                        if (edgeDist == 0 && frostNoise > 0.55f) {
                            frostCol = FROST_LIGHT;
                        } else if (frostNoise > 0.42f) {
                            frostCol = FROST_MID;
                        } else {
                            frostCol = FROST_DEEP;
                        }
                        r = blendChannel(r, (frostCol >>> 16) & 0xFF, t);
                        g = blendChannel(g, (frostCol >>> 8) & 0xFF, t);
                        b = blendChannel(b, frostCol & 0xFF, t);
                    }
                }

                out[idx] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }

        return out;
    }

    /**
     * Generates a transparent RGBA procedural weathering overlay (64x32 canonical Minecraft armor UV space)
     * rendered directly on top of ANY armor texture pack.
     *
     * <ul>
     *   <li>Wetness / Rain: cool darkened slick coat + animated sliding rainwater droplets & streaks.</li>
     *   <li>Boot Snow: crisp white snow ONLY on boots & lower shins/leggings (zero on helmet/shoulders).</li>
     *   <li>Blizzard Frost: crystalline hoarfrost on helmet crown, chestplate pauldrons & upper collar.</li>
     *   <li>Swamp Mud: muddy splatter climbing up boots & lower leggings.</li>
     *   <li>Nether Ash & Physical Wear: soot, glowing embers, scratches, and cracks.</li>
     * </ul>
     */
    public static int[] synthesizeArmorOverlay(boolean isLeggingsLayer, WearParams params, int seed) {
        final int width = 64;
        final int height = 32;
        int[] out = new int[width * height];

        if (params.isIdentity()) {
            return out;
        }

        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                int idx = row + x;
                int r = 0;
                int g = 0;
                int b = 0;
                float alpha = 0.0f;

                // --- 1. RAIN / WATER WETNESS (darkened slick coat + animated sliding rain streaks) ---
                if (params.wetnessLevel() > 0.0f) {
                    // Cool wet darkening sheen across all armor surfaces
                    float sheenAlpha = 0.14f + params.wetnessLevel() * 0.16f;
                    r = (WET_DARK >>> 16) & 0xFF;
                    g = (WET_DARK >>> 8) & 0xFF;
                    b = WET_DARK & 0xFF;
                    alpha = sheenAlpha;

                    // Animated vertical sliding rain streaks & sparkling wet droplets
                    float colSeed = ProceduralNoise.hashFloat(x, 19, seed ^ 0x10293847);
                    float streakCutoff = 0.72f - params.wetnessLevel() * 0.34f;
                    if (colSeed > streakCutoff) {
                        int period = 9;
                        int dropY = Math.floorMod((int) (colSeed * 37.0f) + params.rainPhaseStep() * 2, period);
                        int cy = Math.floorMod(y, period);
                        if (cy == dropY) {
                            // Crisp bright droplet head
                            r = (RAIN_STREAK_BRIGHT >>> 16) & 0xFF;
                            g = (RAIN_STREAK_BRIGHT >>> 8) & 0xFF;
                            b = RAIN_STREAK_BRIGHT & 0xFF;
                            alpha = Math.max(alpha, 0.58f + params.wetnessLevel() * 0.32f);
                        } else if (cy == Math.floorMod(dropY - 1, period) || cy == Math.floorMod(dropY - 2, period)) {
                            // Thin translucent water rivulet trail behind droplet
                            float trail = (cy == Math.floorMod(dropY - 1, period) ? 0.44f : 0.24f) * params.wetnessLevel();
                            r = (RAIN_STREAK_MID >>> 16) & 0xFF;
                            g = (RAIN_STREAK_MID >>> 8) & 0xFF;
                            b = RAIN_STREAK_MID & 0xFF;
                            alpha = Math.max(alpha, trail);
                        }
                    }
                }

                // --- 2. ARMOR PHYSICAL WEAR (scratches <50%, cracks <15%) ---
                if (params.wearSeverity() > 0.0f) {
                    float scratch = ProceduralNoise.worleyEdge(x * 0.24f, y * 0.24f, seed ^ 0x31415926);
                    float thresh = params.durabilityStage() == DurabilityStage.CRITICAL ? 0.11f : 0.06f;
                    if (scratch < thresh) {
                        float w = (1.0f - scratch / thresh) * (params.durabilityStage() == DurabilityStage.CRITICAL ? 0.78f : 0.45f);
                        r = blendChannel(r, 24, alpha == 0 ? 1.0f : w);
                        g = blendChannel(g, 24, alpha == 0 ? 1.0f : w);
                        b = blendChannel(b, 28, alpha == 0 ? 1.0f : w);
                        alpha = Math.max(alpha, w);
                    }
                }

                // --- 3. SWAMP MUD ON BOOTS & LOWER LEGGINGS ---
                if (params.mudLevel() > 0.0f) {
                    float mudBias = computeArmorLowerBodyBias(x, y, isLeggingsLayer, true);
                    if (mudBias > 0.0f) {
                        float n = ProceduralNoise.fbm2(x * 0.42f, y * 0.42f, seed ^ 0x1A2B3C4D);
                        float score = mudBias + n * 0.42f;
                        float threshold = 1.05f - params.mudLevel() * 0.82f;
                        if (score > threshold) {
                            float ma = ProceduralNoise.clamp01((score - threshold) * 3.0f) * 0.88f;
                            int col = n > 0.52f ? MUD_LIGHT : MUD_DARK;
                            r = blendChannel(r, (col >>> 16) & 0xFF, alpha == 0 ? 1.0f : ma);
                            g = blendChannel(g, (col >>> 8) & 0xFF, alpha == 0 ? 1.0f : ma);
                            b = blendChannel(b, col & 0xFF, alpha == 0 ? 1.0f : ma);
                            alpha = Math.max(alpha, ma);
                        }
                    }
                }

                // --- 4. GROUND SNOW ON BOOTS & LOWER SHINS ONLY (walking in snow biomes) ---
                if (params.bootSnowLevel() > 0.0f) {
                    float bootBias = computeArmorLowerBodyBias(x, y, isLeggingsLayer, false);
                    if (bootBias > 0.0f) {
                        float n = ProceduralNoise.fbm2(x * 0.46f, y * 0.46f, seed ^ 0x4E5F6A7B);
                        float score = bootBias + n * 0.38f;
                        float threshold = 1.06f - params.bootSnowLevel() * 0.82f;
                        if (score > threshold) {
                            float sa = ProceduralNoise.clamp01((score - threshold) * 3.1f) * 0.90f;
                            int col = n > 0.46f ? SNOW_BRIGHT : SNOW_SHADE;
                            r = blendChannel(r, (col >>> 16) & 0xFF, alpha == 0 ? 1.0f : sa);
                            g = blendChannel(g, (col >>> 8) & 0xFF, alpha == 0 ? 1.0f : sa);
                            b = blendChannel(b, col & 0xFF, alpha == 0 ? 1.0f : sa);
                            alpha = Math.max(alpha, sa);
                        }
                    }
                }

                // --- 5. NETHER ASH & SMOLDERING EMBERS ---
                if (params.ashEmberLevel() > 0.0f) {
                    float n = ProceduralNoise.fbm2(x * 0.35f, y * 0.35f, seed ^ 0x55AA1122);
                    float sootThresh = 0.82f - params.ashEmberLevel() * 0.48f;
                    if (n > sootThresh) {
                        float sa = ProceduralNoise.clamp01((n - sootThresh) * 2.2f) * 0.58f * params.ashEmberLevel();
                        r = blendChannel(r, (ASH_SOOT >>> 16) & 0xFF, alpha == 0 ? 1.0f : sa);
                        g = blendChannel(g, (ASH_SOOT >>> 8) & 0xFF, alpha == 0 ? 1.0f : sa);
                        b = blendChannel(b, ASH_SOOT & 0xFF, alpha == 0 ? 1.0f : sa);
                        alpha = Math.max(alpha, sa);
                    }

                    float ember = ProceduralNoise.hashFloat(x, y, seed ^ 0xCAFEBABE);
                    float pulse = 0.5f + 0.5f * (float) Math.sin((params.emberPhaseStep() * Math.PI * 0.5) + ember * 6.283f);
                    if (ember > (0.955f - params.ashEmberLevel() * 0.045f)) {
                        int col = pulse > 0.62f ? EMBER_HOT : EMBER_ORANGE;
                        float ea = (0.55f + 0.40f * pulse) * params.ashEmberLevel();
                        r = (col >>> 16) & 0xFF;
                        g = (col >>> 8) & 0xFF;
                        b = col & 0xFF;
                        alpha = Math.max(alpha, ea);
                    }
                }

                // --- 6. BLIZZARD FROST ON PAULDRONS, HELMET CROWN & CHESTPLATE SHOULDERS ---
                if (params.frostLevel() > 0.0f) {
                    float frostBias = computeArmorFrostBias(x, y, isLeggingsLayer);
                    if (frostBias > 0.0f) {
                        float n = ProceduralNoise.fbm2(x * 0.48f, y * 0.48f, seed ^ 0x778899AA);
                        float score = frostBias + n * 0.45f;
                        float threshold = 1.08f - params.frostLevel() * 0.85f;
                        if (score > threshold) {
                            float fa = ProceduralNoise.clamp01((score - threshold) * 3.0f) * 0.86f;
                            int col = n > 0.56f ? FROST_LIGHT : (n > 0.38f ? FROST_MID : FROST_DEEP);
                            r = blendChannel(r, (col >>> 16) & 0xFF, alpha == 0 ? 1.0f : fa);
                            g = blendChannel(g, (col >>> 8) & 0xFF, alpha == 0 ? 1.0f : fa);
                            b = blendChannel(b, col & 0xFF, alpha == 0 ? 1.0f : fa);
                            alpha = Math.max(alpha, fa);
                        }
                    }
                }

                int aByte = Math.min(255, Math.max(0, Math.round(alpha * 255.0f)));
                if (aByte > 4) {
                    out[idx] = (aByte << 24) | (r << 16) | (g << 8) | b;
                }
            }
        }

        return out;
    }

    /**
     * Generates an emissive-only 64x32 armor texture combining:
     * <ul>
     *   <li>Glowing Nether smoldering embers ({@code ashEmberLevel > 0})</li>
     *   <li>Sweeping sunlit metallic specular gleam on 100% pristine armor ({@code pristineGlintStrength > 0})</li>
     * </ul>
     */
    public static int[] synthesizeArmorEmissive(WearParams params, int seed) {
        final int width = 64;
        final int height = 32;
        int[] out = new int[width * height];

        if (!params.needsEmissiveArmorPass()) {
            return out;
        }

        boolean drawEmbers = params.ashEmberLevel() > 0.0f;
        boolean drawGlint = params.pristineGlintStrength() > 0.0f && params.glintPhaseStep() > 0;
        // Sweep across local UV boxes (normalized per-plate diagonal)
        float glintSweep = 0.15f + ((params.glintPhaseStep() - 1) / (float) Math.max(1, WearParams.GLINT_ACTIVE_PHASES - 1)) * 1.45f;

        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                int r = 0;
                int g = 0;
                int b = 0;
                float a = 0.0f;

                if (drawGlint) {
                    // Periodic diagonal sunlit glint band across helmet, shoulders & breastplate
                    float lx = (x % 16) / 16.0f;
                    float ly = (y % 16) / 16.0f;
                    float dist = Math.abs((lx + ly) - glintSweep);
                    if (dist < 0.18f) {
                        float falloff = 1.0f - dist / 0.18f;
                        float ga = (falloff * falloff) * params.pristineGlintStrength() * 0.72f;
                        int col = falloff > 0.55f ? SUN_GLINT_CORE : SUN_GLINT_WARM;
                        r = (col >>> 16) & 0xFF;
                        g = (col >>> 8) & 0xFF;
                        b = col & 0xFF;
                        a = ga;
                    }
                }

                if (drawEmbers) {
                    float ember = ProceduralNoise.hashFloat(x, y, seed ^ 0xCAFEBABE);
                    if (ember > (0.955f - params.ashEmberLevel() * 0.045f)) {
                        float pulse = 0.5f + 0.5f * (float) Math.sin((params.emberPhaseStep() * Math.PI * 0.5) + ember * 6.283f);
                        int col = pulse > 0.62f ? EMBER_HOT : EMBER_ORANGE;
                        float ea = (0.55f + 0.40f * pulse) * params.ashEmberLevel();
                        if (ea >= a) {
                            r = (col >>> 16) & 0xFF;
                            g = (col >>> 8) & 0xFF;
                            b = col & 0xFF;
                            a = ea;
                        }
                    }
                }

                int aByte = Math.min(255, Math.max(0, Math.round(a * 255.0f)));
                if (aByte > 8) {
                    out[row + x] = (aByte << 24) | (r << 16) | (g << 8) | b;
                }
            }
        }
        return out;
    }

    /**
     * Blizzard frost settles strongest on the helmet top, chestplate pauldrons/shoulders,
     * and upper chestplate collar.
     */
    private static float computeArmorFrostBias(int x, int y, boolean isLeggingsLayer) {
        if (isLeggingsLayer) {
            if (x < 40 && y >= 16 && y <= 23) {
                return 0.35f * (1.0f - (y - 16) / 8.0f);
            }
            return 0.0f;
        }
        // Helmet top face (8..16, 0..8) and upper sides (0..32, 8..13)
        if (x < 32 && y < 16) {
            if (x >= 8 && x < 16 && y < 8) {
                return 0.95f;
            }
            if (y >= 8 && y < 13) {
                return 0.72f * (1.0f - (y - 8) / 5.0f);
            }
            return 0.25f;
        }
        // Chestplate shoulders / pauldrons (arms UV x: 40..56, y: 16..32)
        if (x >= 40 && x < 56 && y >= 16) {
            if (y < 20) {
                return 0.98f;
            }
            if (y < 27) {
                return 0.80f * (1.0f - (y - 20) / 7.0f);
            }
            return 0.18f;
        }
        // Chestplate upper torso / collarbone (x: 16..40, y: 16..32)
        if (x >= 16 && x < 40 && y >= 16) {
            if (y < 20) {
                return 0.88f;
            }
            if (y < 26) {
                return 0.65f * (1.0f - (y - 20) / 6.0f);
            }
            return 0.15f;
        }
        // Boots get light frost rim at top during blizzards
        if (x < 16 && y >= 24 && y < 28) {
            return 0.28f;
        }
        return 0.0f;
    }

    /**
     * Lower-body UV bias for boots (sole, ankles, cuffs) and lower shins of leggings.
     * Used by swamp mud and ground boot snow (strictly zero on helmet and shoulders!).
     */
    private static float computeArmorLowerBodyBias(int x, int y, boolean isLeggingsLayer, boolean allowChestHemFlecks) {
        if (isLeggingsLayer) {
            // Leggings leg tubes: x 0..16, y 22..32 (bottom = knees/ankles)
            if (x < 16 && y >= 22) {
                return 0.85f * ((y - 21) / 11.0f);
            }
            return 0.0f;
        }
        // Boots UV: x 0..16, y 16..32
        if (x < 16 && y >= 16) {
            if (y < 20 && x >= 8 && x < 12) {
                return 1.0f; // Boot sole
            }
            if (y >= 20) {
                return 0.96f * ((y - 19) / 13.0f);
            }
        }
        if (allowChestHemFlecks && x >= 16 && x < 40 && y >= 29) {
            return 0.22f;
        }
        return 0.0f;
    }

    private static int blendChannel(int base, int target, float alpha) {
        float c = ProceduralNoise.clamp01(alpha);
        return Math.min(255, Math.max(0, Math.round(base + (target - base) * c)));
    }
}
