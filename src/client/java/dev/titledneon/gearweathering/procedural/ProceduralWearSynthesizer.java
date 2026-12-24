package dev.titledneon.gearweathering.procedural;

import dev.titledneon.gearweathering.state.DurabilityStage;

/**
 * Synthesizes procedural wear (pristine sunlit glint, scratches, cracks, real silhouette edge chipping)
 * and environmental weathering (frost, swamp mud, Nether ash & smoldering embers) onto any item sprite
 * or armor texture in ARGB ({@code 0xAARRGGBB}) format.
 */
public final class ProceduralWearSynthesizer {
    // Palette anchors (RGB)
    private static final int FROST_LIGHT = 0xE8F8FF;
    private static final int FROST_MID = 0xA6DCF8;
    private static final int FROST_DEEP = 0x76BFE8;

    private static final int MUD_LIGHT = 0x5B4128;
    private static final int MUD_DARK = 0x352414;

    private static final int ASH_SOOT = 0x1E1A1A;
    private static final int EMBER_ORANGE = 0xFF6B1A;
    private static final int EMBER_HOT = 0xFFC53D;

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

        for (int y = 0; y < height; y++) {
            int row = y * width;
            float ny = mask.normalizedY(y);
            // Normalized coordinates in virtual 16x16 pixel space so 32x/64x packs keep crisp style.
            float vx = 0.0f;
            float vy = y * invScale;

            for (int x = 0; x < width; x++) {
                int idx = row + x;
                if (!mask.isOpaque(x, y)) {
                    continue;
                }

                vx = x * invScale;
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
                    // Carve 2-4 crisp localized notches along the working edge without destroying the silhouette.
                    if (chipNoise > chipThreshold && bladeBias > 0.32f) {
                        out[idx] = 0x00000000;
                        continue;
                    }
                }

                // ------------------------------------------------------------------
                // 2. PRISTINE SUNLIT METALLIC GLINT (100% durability)
                // ------------------------------------------------------------------
                if (params.durabilityStage() == DurabilityStage.PRISTINE
                        && params.pristineGlintStrength() > 0.0f
                        && !isWood) {
                    float lum = (r * 0.299f + g * 0.587f + b * 0.114f) / 255.0f;
                    // Diagonal specular band catching sunlight across the blade/metal head.
                    float band = Math.abs((nx + ny) - 0.85f);
                    if (band < 0.14f && lum > 0.25f) {
                        float sheen = (1.0f - band / 0.14f) * params.pristineGlintStrength() * 0.42f;
                        r = blendChannel(r, 255, sheen);
                        g = blendChannel(g, 252, sheen);
                        b = blendChannel(b, 236, sheen);
                    }
                }

                // ------------------------------------------------------------------
                // 3. SCRATCHES (<50%) & DEEP FRACTURE CRACKS (<15%)
                // ------------------------------------------------------------------
                if (params.wearSeverity() > 0.0f) {
                    // Micro-scratches oriented across the blade diagonal
                    float scratchCoordA = (vx * 0.9f - vy * 0.55f);
                    float scratchCoordB = (vx * 0.35f + vy * 0.9f);
                    float scratchLine = ProceduralNoise.worleyEdge(scratchCoordA * 0.55f, scratchCoordB * 0.28f, itemSeed ^ 0x1337BEEF);
                    float scratchWidth = 0.045f + params.wearSeverity() * 0.055f;

                    if (scratchLine < scratchWidth && (bladeBias > 0.25f || params.wearSeverity() > 0.65f)) {
                        float strength = (1.0f - scratchLine / scratchWidth) * Math.min(0.68f, params.wearSeverity() * 0.85f);
                        // Alternate light metallic scratch lip and dark gouge for crisp pixel readability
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

                    // Edge micro-notches (darkened edge teeth at WORN, deep fracture veins at CRITICAL)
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
                // 4. SWAMP MUD SPLATTER (bottom-up growth)
                // ------------------------------------------------------------------
                if (params.mudLevel() > 0.0f) {
                    float mudNoise = ProceduralNoise.fbm2(vx * 0.65f, vy * 0.65f, itemSeed ^ 0x2B992DD);
                    float mudCoverage = params.mudLevel() * 0.88f;
                    // Mud climbs from the bottom (ny ~ 1.0) upward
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
                // 5. NETHER ASH & SMOLDERING EMBERS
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

                    // Pulsing smoldering ember sparks tucked along edges & dark soot pockets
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
                // 6. PIXEL FROST CRYSTALLIZATION (top edges & guard)
                // ------------------------------------------------------------------
                if (params.frostLevel() > 0.0f) {
                    float frostNoise = ProceduralNoise.fbm2(vx * 0.72f, vy * 0.72f, itemSeed ^ 0x1F2E3D4C);
                    float edgeBoost = edgeDist == 0 ? 0.34f : (edgeDist <= mask.scaleFactor() ? 0.16f : 0.0f);
                    // Frost accumulates on upper silhouette & near the crossguard (ny ~ 0.55..0.72)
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
     * that can be rendered directly on top of ANY armor texture pack without replacing the base armor texture!
     *
     * <p>UV regions in canonical 64x32 Minecraft humanoid armor sheets:
     * <ul>
     *   <li>Layer 1 (helmet, chestplate, boots):
     *       Helmet (0..32, 0..16), Boots (0..16, 16..32), Chestplate torso (16..40, 16..32),
     *       Chestplate shoulders/arms (40..56, 16..32).</li>
     *   <li>Layer 2 (leggings):
     *       Waist (16..40, 16..32), Legs (0..16, 16..32 — bottom pixels = lower shins/knees).</li>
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

                // --- 1. ARMOR PHYSICAL WEAR (scratches <50%, cracks <15%) ---
                if (params.wearSeverity() > 0.0f) {
                    float scratch = ProceduralNoise.worleyEdge(x * 0.24f, y * 0.24f, seed ^ 0x31415926);
                    float thresh = params.durabilityStage() == DurabilityStage.CRITICAL ? 0.11f : 0.06f;
                    if (scratch < thresh) {
                        float w = (1.0f - scratch / thresh) * (params.durabilityStage() == DurabilityStage.CRITICAL ? 0.78f : 0.45f);
                        r = 24;
                        g = 24;
                        b = 28;
                        alpha = w;
                    }
                }

                // --- 2. SWAMP MUD ON BOOTS & LOWER LEGGINGS ---
                if (params.mudLevel() > 0.0f) {
                    float mudBias = computeArmorMudBias(x, y, isLeggingsLayer);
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

                // --- 3. NETHER ASH & SMOLDERING EMBERS ---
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

                // --- 4. FROST ON PAULDRONS, HELMET CROWN & CHESTPLATE SHOULDERS ---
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
     * Generates an emissive-only 64x32 armor texture containing just the glowing Nether embers
     * so smoldering sparks visibly glow in dark caves and night environments.
     */
    public static int[] synthesizeArmorEmberEmissive(WearParams params, int seed) {
        final int width = 64;
        final int height = 32;
        int[] out = new int[width * height];

        if (params.ashEmberLevel() <= 0.0f) {
            return out;
        }

        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                float ember = ProceduralNoise.hashFloat(x, y, seed ^ 0xCAFEBABE);
                if (ember > (0.955f - params.ashEmberLevel() * 0.045f)) {
                    float pulse = 0.5f + 0.5f * (float) Math.sin((params.emberPhaseStep() * Math.PI * 0.5) + ember * 6.283f);
                    int col = pulse > 0.62f ? EMBER_HOT : EMBER_ORANGE;
                    int aByte = Math.min(255, Math.max(0, Math.round((0.55f + 0.40f * pulse) * params.ashEmberLevel() * 255.0f)));
                    if (aByte > 8) {
                        out[row + x] = (aByte << 24) | col;
                    }
                }
            }
        }
        return out;
    }

    /**
     * Frost settles strongest on the helmet top, chestplate pauldrons/shoulders (arms UV top),
     * and upper chestplate collar.
     */
    private static float computeArmorFrostBias(int x, int y, boolean isLeggingsLayer) {
        if (isLeggingsLayer) {
            // Light frost dust only on the upper thighs/waist of leggings
            if (x < 40 && y >= 16 && y <= 23) {
                return 0.35f * (1.0f - (y - 16) / 8.0f);
            }
            return 0.0f;
        }
        // Helmet top face (8..16, 0..8) and upper sides (0..32, 8..12)
        if (x < 32 && y < 16) {
            if (x >= 8 && x < 16 && y < 8) {
                return 0.95f;
            }
            if (y >= 8 && y < 13) {
                return 0.72f * (1.0f - (y - 8) / 5.0f);
            }
            return 0.25f;
        }
        // Chestplate shoulders / pauldrons (arms UV x: 40..56, y: 16..32 -> top face y 16..20, upper sleeve y 20..26)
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
        // Boots get light frost rim at top
        if (x < 16 && y >= 24 && y < 28) {
            return 0.28f;
        }
        return 0.0f;
    }

    /**
     * Mud climbs up boots (knee-deep!) and onto the lower shins of leggings.
     */
    private static float computeArmorMudBias(int x, int y, boolean isLeggingsLayer) {
        if (isLeggingsLayer) {
            // Leggings leg tubes: x 0..16, y 20..32 (higher y = closer to knees/ankles)
            if (x < 16 && y >= 22) {
                return 0.85f * ((y - 21) / 11.0f);
            }
            return 0.0f;
        }
        // Boots UV: x 0..16, y 16..32 (sole y 16..20 x 8..12, sides y 20..32 bottom-up)
        if (x < 16 && y >= 16) {
            if (y < 20 && x >= 8 && x < 12) {
                return 1.0f; // Boot sole
            }
            if (y >= 20) {
                return 0.96f * ((y - 19) / 13.0f);
            }
        }
        // Tiny splash flecks on lower chestplate hem if very muddy
        if (x >= 16 && x < 40 && y >= 29) {
            return 0.22f;
        }
        return 0.0f;
    }

    private static int blendChannel(int base, int target, float alpha) {
        float c = ProceduralNoise.clamp01(alpha);
        return Math.min(255, Math.max(0, Math.round(base + (target - base) * c)));
    }
}
