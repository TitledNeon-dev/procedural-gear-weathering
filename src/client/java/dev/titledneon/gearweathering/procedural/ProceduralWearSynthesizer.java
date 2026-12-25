package dev.titledneon.gearweathering.procedural;

import dev.titledneon.gearweathering.state.DurabilityStage;

/**
 * Crisp Minecraft pixel-art procedural weathering & physical wear synthesizer.
 *
 * <p>Design rules for authentic Minecraft aesthetics:
 * <ul>
 *   <li>Strictly respects the real opaque alpha mask of any item or armor texture — zero floating pixels.</li>
 *   <li>Uses crisp high-opacity pixel clusters with 1px shading/rim contrast — never muddy blurry fog.</li>
 *   <li>Preserves base armor/tool material identity by anchoring frost to rims/crowns/shoulders and snow/mud to boots.</li>
 *   <li>Leaves animated sunlit shimmer &amp; flowing rain streaks to hardware GPU {@code GLINT} passes.</li>
 * </ul>
 */
public final class ProceduralWearSynthesizer {
    // Crisp crystalline frost palette (bright ice white -> glacier cyan -> ice rim bevel)
    private static final int FROST_SPARKLE = 0xFFFFFF;
    private static final int FROST_BRIGHT = 0xECF9FF;
    private static final int FROST_MID = 0xC6ECFF;
    private static final int FROST_RIM = 0x92D6F7;

    // Crisp vanilla-style snow palette (for ground snow on boots & lower shins)
    private static final int SNOW_TOP = 0xF9FCFF;
    private static final int SNOW_MID = 0xE3F0FA;
    private static final int SNOW_EDGE = 0xBDD6EB;

    // Crisp bog mud palette (deep earthy brown + highlight fleck)
    private static final int MUD_DEEP = 0x332213;
    private static final int MUD_MID = 0x4C341E;
    private static final int MUD_WET_SPEC = 0x694A2D;

    // Crisp Nether charcoal soot & molten volcanic ember sparks (fiery orange-red, never greenish-yellow!)
    private static final int ASH_DARK = 0x1A1416;
    private static final int ASH_MID = 0x2B2123;
    private static final int EMBER_CORE = 0xFFD24C;
    private static final int EMBER_HOT = 0xFF7414;
    private static final int EMBER_RED = 0xE6390E;

    // Subtle cool wet tone (for soaked armor/metal darkening beneath the GPU flowing rain sheen)
    private static final int WET_TINT = 0x0A1A2C;

    private ProceduralWearSynthesizer() {
    }

    /**
     * Synthesizes crisp pixel-art wear & weathering onto any item sprite (16x, 32x, 64x, 128x+).
     */
    public static int[] synthesizeItem(int[] baseArgb, SpriteMask mask, int itemSeed, WearParams params) {
        int width = mask.width();
        int height = mask.height();
        int[] out = baseArgb.clone();

        if (params.isIdentity() || mask.opaqueCount() == 0) {
            return out;
        }

        float invScale = 1.0f / mask.scaleFactor();
        int chipMaxDepth = Math.max(1, (mask.scaleFactor() + 1) / 2);

        for (int y = 0; y < height; y++) {
            int row = y * width;
            float ny = mask.normalizedY(y);
            float vy = y * invScale;
            int ivY = (int) vy;

            for (int x = 0; x < width; x++) {
                int idx = row + x;
                if (!mask.isOpaque(x, y)) {
                    continue;
                }

                float vx = x * invScale;
                int ivX = (int) vx;
                float nx = mask.normalizedX(x);
                int pixel = out[idx];
                int a = (pixel >>> 24) & 0xFF;
                int r = (pixel >>> 16) & 0xFF;
                int g = (pixel >>> 8) & 0xFF;
                int b = pixel & 0xFF;

                int edgeDist = mask.edgeDistance(x, y);
                boolean isWood = mask.isWoodLike(x, y);
                float bladeBias = ProceduralNoise.clamp01((1.0f - ny) * 0.65f + nx * 0.35f);
                if (isWood) {
                    bladeBias *= 0.20f;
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
                // 2. SUBTLE WET DARKENING (paired with 144 FPS GPU flowing rain sheen)
                // ------------------------------------------------------------------
                if (params.wetnessLevel() > 0.0f) {
                    float wetDark = params.wetnessLevel() * 0.16f;
                    r = blendChannel(r, (WET_TINT >>> 16) & 0xFF, wetDark);
                    g = blendChannel(g, (WET_TINT >>> 8) & 0xFF, wetDark);
                    b = blendChannel(b, WET_TINT & 0xFF, wetDark * 0.75f);
                }

                // ------------------------------------------------------------------
                // 3. CRISP PIXEL-ART SCRATCHES (<50%) & FRACTURE CRACKS (<15%)
                // ------------------------------------------------------------------
                if (params.wearSeverity() > 0.0f) {
                    float sA = vx * 0.95f - vy * 0.60f;
                    float sB = vx * 0.35f + vy * 0.90f;
                    float scratchEdge = ProceduralNoise.worleyEdge(sA * 0.58f, sB * 0.30f, itemSeed ^ 0x1337BEEF);
                    float scratchThresh = 0.040f + params.wearSeverity() * 0.048f;

                    if (scratchEdge < scratchThresh && (bladeBias > 0.28f || params.wearSeverity() > 0.65f)) {
                        // Crisp 1px gouge + bright metallic bevel highlight (classic pixel-art scratch!)
                        boolean bevelHighlight = ((ivX + ivY) & 1) == 0 && scratchEdge > scratchThresh * 0.52f && !isWood;
                        if (bevelHighlight) {
                            r = blendChannel(r, 245, 0.45f);
                            g = blendChannel(g, 248, 0.48f);
                            b = blendChannel(b, 255, 0.52f);
                        } else {
                            float depth = Math.min(0.72f, 0.35f + params.wearSeverity() * 0.45f);
                            r = blendChannel(r, (int) (r * 0.30f), depth);
                            g = blendChannel(g, (int) (g * 0.30f), depth);
                            b = blendChannel(b, (int) (b * 0.35f), depth);
                        }
                    }

                    // Crisp dark micro-nicks on outer edge
                    if (edgeDist == 0 && !isWood) {
                        float nick = ProceduralNoise.hashFloat(ivX, ivY, itemSeed ^ 0x7F4A7C15);
                        if (nick > (0.88f - params.wearSeverity() * 0.22f)) {
                            r = (int) (r * 0.40f);
                            g = (int) (g * 0.40f);
                            b = (int) (b * 0.45f);
                        }
                    }

                    // Deep razor-sharp dark fracture cracks at <15% CRITICAL
                    if (params.durabilityStage() == DurabilityStage.CRITICAL && !isWood) {
                        float crack = ProceduralNoise.worleyEdge(vx * 0.42f, vy * 0.42f, itemSeed ^ 0x6B8B4567);
                        float crackThresh = 0.050f + (params.wearSeverity() - 0.70f) * 0.085f;
                        if (crack < crackThresh) {
                            r = blendChannel(r, 16, 0.85f);
                            g = blendChannel(g, 18, 0.85f);
                            b = blendChannel(b, 24, 0.85f);
                        }
                    }
                }

                // ------------------------------------------------------------------
                // 4. CRISP PIXEL-ART SWAMP MUD SPLATTERS (lower blade & guard)
                // ------------------------------------------------------------------
                if (params.mudLevel() > 0.0f) {
                    float h = ProceduralNoise.hashFloat(ivX, ivY, itemSeed ^ 0x2B992DD);
                    float clump = ProceduralNoise.valueNoise(vx * 0.65f, vy * 0.65f, itemSeed ^ 0x2B992DD);
                    float mudHeight = 1.0f - params.mudLevel() * 0.52f;
                    boolean inCrust = !isWood && ny >= (mudHeight + (clump - 0.5f) * 0.22f);
                    boolean isSplatterDot = !isWood && ny >= (mudHeight - 0.26f) && h > (0.90f - params.mudLevel() * 0.10f);
                    if (inCrust || isSplatterDot) {
                        int col = h > 0.82f ? MUD_WET_SPEC : (clump > 0.48f ? MUD_MID : MUD_DEEP);
                        r = blendChannel(r, (col >>> 16) & 0xFF, 0.90f);
                        g = blendChannel(g, (col >>> 8) & 0xFF, 0.90f);
                        b = blendChannel(b, col & 0xFF, 0.90f);
                    }
                }

                // ------------------------------------------------------------------
                // 5. CRISP NETHER CHARCOAL SOOT & SPARSE FIERY EMBER FLECKS
                // ------------------------------------------------------------------
                if (params.ashEmberLevel() > 0.0f) {
                    float soot = ProceduralNoise.valueNoise(vx * 0.68f, vy * 0.68f, itemSeed ^ 0x55AA33CC);
                    float edgeBonus = edgeDist == 0 ? 0.16f : 0.0f;
                    if (!isWood && soot + edgeBonus > (0.90f - params.ashEmberLevel() * 0.30f)) {
                        int col = soot > 0.64f ? ASH_DARK : ASH_MID;
                        r = blendChannel(r, (col >>> 16) & 0xFF, 0.78f);
                        g = blendChannel(g, (col >>> 8) & 0xFF, 0.78f);
                        b = blendChannel(b, col & 0xFF, 0.78f);
                    }

                    float ember = ProceduralNoise.hashFloat(ivX, ivY, itemSeed ^ 0xDEADBEEF);
                    if (!isWood && (edgeDist <= mask.scaleFactor() || soot > 0.70f) && ember > (0.972f - params.ashEmberLevel() * 0.032f)) {
                        float pulse = 0.5f + 0.5f * (float) Math.sin((params.emberPhaseStep() * Math.PI * 0.5) + ember * 6.283f);
                        int col = pulse > 0.80f ? EMBER_CORE : (pulse > 0.35f ? EMBER_HOT : EMBER_RED);
                        r = (col >>> 16) & 0xFF;
                        g = (col >>> 8) & 0xFF;
                        b = col & 0xFF;
                    }
                }

                // ------------------------------------------------------------------
                // 6. CRISP CRYSTALLINE PIXEL FROST (crossguard & blade edges — spares grip!)
                // ------------------------------------------------------------------
                if (params.frostLevel() > 0.0f && !isWood && ny < 0.78f) {
                    float crystal = ProceduralNoise.hashFloat(ivX, ivY, itemSeed ^ 0x1F2E3D4C);
                    float cluster = ProceduralNoise.valueNoise(vx * 0.75f, vy * 0.75f, itemSeed ^ 0x1F2E3D4C);
                    boolean onEdge = edgeDist == 0;
                    boolean nearEdge = edgeDist <= mask.scaleFactor();
                    boolean onGuard = Math.abs(ny - 0.62f) < 0.11f;

                    float score = (onEdge ? 0.48f : (nearEdge ? 0.20f : 0.0f))
                            + (onGuard ? 0.28f : 0.0f)
                            + (1.0f - ny) * 0.22f
                            + cluster * 0.34f;
                    float threshold = 1.18f - params.frostLevel() * 0.54f;

                    if (score > threshold) {
                        int col;
                        if (onEdge && crystal > 0.65f) {
                            col = FROST_SPARKLE;
                        } else if (score > threshold + 0.14f) {
                            col = FROST_BRIGHT;
                        } else if (score > threshold + 0.06f) {
                            col = FROST_MID;
                        } else {
                            col = FROST_RIM;
                        }
                        r = blendChannel(r, (col >>> 16) & 0xFF, 0.92f);
                        g = blendChannel(g, (col >>> 8) & 0xFF, 0.92f);
                        b = blendChannel(b, col & 0xFF, 0.92f);
                    }
                }

                out[idx] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }

        return out;
    }

    /**
     * Generates a crisp pixel-art armor weathering overlay strictly masked to the REAL opaque pixels
     * of the active armor texture ({@code armorMask}). Supports 64x32, 128x64, 256x128+ HD armor packs!
     *
     * <p>GUARANTEE: every pixel where {@code !armorMask.isOpaque(x, y)} is ALWAYS {@code 0x00000000}
     * — zero floating squares around helmets, sleeves, or boots ever!
     */
    public static int[] synthesizeArmorOverlay(
            int[] baseArmorArgb,
            SpriteMask armorMask,
            boolean isLeggingsLayer,
            WearParams params,
            int seed
    ) {
        int width = armorMask.width();
        int height = armorMask.height();
        int[] out = new int[width * height];

        if (params.isIdentity() || armorMask.opaqueCount() == 0) {
            return out;
        }

        // Virtual canonical 64x32 coordinate scale (1.0 for 64x32, 2.0 for 128x64, 4.0 for 256x128)
        float scaleX = width / 64.0f;
        float scaleY = height / 32.0f;
        int edgeUnit = Math.max(1, Math.round(scaleX));

        for (int y = 0; y < height; y++) {
            int row = y * width;
            float vy = y / scaleY;
            int ivy = (int) vy;

            for (int x = 0; x < width; x++) {
                int idx = row + x;
                // ABSOLUTE LAW: NEVER draw a single pixel outside the real base armor alpha silhouette!
                if (!armorMask.isOpaque(x, y)) {
                    continue;
                }

                float vx = x / scaleX;
                int ivx = (int) vx;
                int edgeDist = armorMask.edgeDistance(x, y);

                int r = 0;
                int g = 0;
                int b = 0;
                int aByte = 0;

                // ------------------------------------------------------------------
                // 1. SUBTLE WET DARKENING GLAZE (paired with smooth 144 FPS GPU rain sheen)
                // ------------------------------------------------------------------
                if (params.wetnessLevel() > 0.0f) {
                    r = (WET_TINT >>> 16) & 0xFF;
                    g = (WET_TINT >>> 8) & 0xFF;
                    b = WET_TINT & 0xFF;
                    aByte = Math.round(20.0f + params.wetnessLevel() * 34.0f); // subtle 8%..21% wet sheen
                }

                // ------------------------------------------------------------------
                // 2. CRISP PIXEL-ART ARMOR SCRATCHES (<50%) & CRACKS (<15%)
                // ------------------------------------------------------------------
                if (params.wearSeverity() > 0.0f) {
                    float scratch = ProceduralNoise.worleyEdge(vx * 0.34f, vy * 0.34f, seed ^ 0x31415926);
                    float thresh = params.durabilityStage() == DurabilityStage.CRITICAL ? 0.085f : 0.048f;
                    if (scratch < thresh) {
                        boolean highlight = ((ivx + ivy) & 1) == 0 && scratch > thresh * 0.55f;
                        if (highlight) {
                            r = 235;
                            g = 242;
                            b = 250;
                            aByte = Math.max(aByte, 115);
                        } else {
                            r = 22;
                            g = 24;
                            b = 30;
                            aByte = Math.max(aByte, params.durabilityStage() == DurabilityStage.CRITICAL ? 215 : 145);
                        }
                    }
                }

                // ------------------------------------------------------------------
                // 3. CRISP PIXEL-ART SWAMP MUD (real bottom-up boots & shins ONLY)
                // ------------------------------------------------------------------
                if (params.mudLevel() > 0.0f && isLowerLegOrBootZone(vx, vy, isLeggingsLayer)) {
                    // Distance upward from the bottom edge of the boot/leg UV (vy = 31 is sole/ankle bottom)
                    float heightFromBottom = 31.5f - vy; // 0 at bottom, ~11 at knee/top of leg
                    float maxReach = (isLeggingsLayer ? 7.5f : 6.0f) * params.mudLevel();
                    float jitter = (ProceduralNoise.valueNoise(vx * 0.75f, vy * 0.75f, seed ^ 0x1A2B3C4D) - 0.5f) * 2.6f;
                    float dotHash = ProceduralNoise.hashFloat(ivx, ivy, seed ^ 0x99887766);

                    boolean inMudCrust = heightFromBottom <= (maxReach + jitter);
                    boolean isMudDot = heightFromBottom <= (maxReach + 2.5f) && dotHash > (0.91f - params.mudLevel() * 0.10f);
                    if (inMudCrust || isMudDot) {
                        int col;
                        if (dotHash > 0.80f) {
                            col = MUD_WET_SPEC;
                        } else if (heightFromBottom < maxReach * 0.45f) {
                            col = MUD_DEEP;
                        } else {
                            col = MUD_MID;
                        }
                        r = (col >>> 16) & 0xFF;
                        g = (col >>> 8) & 0xFF;
                        b = col & 0xFF;
                        aByte = 240;
                    }
                }

                // ------------------------------------------------------------------
                // 4. CRISP PIXEL-ART BOOT SNOW (boots & lower shin cuff ONLY)
                // ------------------------------------------------------------------
                if (params.bootSnowLevel() > 0.0f && isLowerLegOrBootZone(vx, vy, isLeggingsLayer)) {
                    float heightFromBottom = 31.5f - vy;
                    float maxReach = (isLeggingsLayer ? 5.5f : 5.2f) * params.bootSnowLevel();
                    float jitter = (ProceduralNoise.valueNoise(vx * 0.80f, vy * 0.80f, seed ^ 0x4E5F6A7B) - 0.5f) * 2.2f;
                    float distToEdge = (maxReach + jitter) - heightFromBottom;

                    if (distToEdge >= 0.0f) {
                        float grain = ProceduralNoise.hashFloat(ivx, ivy, seed ^ 0x4E5F6A7B);
                        int col;
                        if (distToEdge < 0.85f) {
                            col = SNOW_EDGE; // crisp 1px blue-white contact rim at top of snowline
                        } else if (grain > 0.45f) {
                            col = SNOW_TOP;
                        } else {
                            col = SNOW_MID;
                        }
                        r = (col >>> 16) & 0xFF;
                        g = (col >>> 8) & 0xFF;
                        b = col & 0xFF;
                        aByte = 245;
                    }
                }

                // ------------------------------------------------------------------
                // 5. CRISP NETHER CHARCOAL SOOT CLUSTERS (clinging to edges & seams)
                // ------------------------------------------------------------------
                if (params.ashEmberLevel() > 0.0f) {
                    float sootNoise = ProceduralNoise.valueNoise(vx * 0.68f, vy * 0.68f, seed ^ 0x55AA1122);
                    float edgeBonus = edgeDist <= edgeUnit ? 0.18f : 0.0f;
                    float thresh = 0.92f - params.ashEmberLevel() * 0.28f;
                    if (sootNoise + edgeBonus > thresh) {
                        int col = sootNoise > 0.64f ? ASH_DARK : ASH_MID;
                        r = (col >>> 16) & 0xFF;
                        g = (col >>> 8) & 0xFF;
                        b = col & 0xFF;
                        aByte = 205;
                    }
                }

                // ------------------------------------------------------------------
                // 6. CRISP CRYSTALLINE BLIZZARD FROST (top rims, helmet crown & pauldrons)
                // ------------------------------------------------------------------
                if (params.frostLevel() > 0.0f) {
                    float zoneWeight = computeArmorFrostZone(vx, vy, isLeggingsLayer);
                    if (zoneWeight > 0.0f) {
                        boolean onRealEdge = edgeDist < edgeUnit;
                        float cluster = ProceduralNoise.valueNoise(vx * 0.82f, vy * 0.82f, seed ^ 0x778899AA);
                        float sparkleHash = ProceduralNoise.hashFloat(ivx, ivy, seed ^ 0x336699CC);

                        // Edge-hugging crystalline hoarfrost: grows sharply along real top edges & shoulders
                        // without turning the middle of the diamond/iron plates into blurry gray fog!
                        float score = zoneWeight * 0.68f + (onRealEdge ? 0.30f : 0.0f) + cluster * 0.34f;
                        float threshold = 1.18f - params.frostLevel() * 0.56f;

                        if (score > threshold) {
                            float margin = score - threshold;
                            int col;
                            if (sparkleHash > 0.84f && margin > 0.12f) {
                                col = FROST_SPARKLE; // sharp ice crystal glint pixel
                            } else if (margin > 0.14f) {
                                col = FROST_BRIGHT;
                            } else if (margin > 0.06f) {
                                col = FROST_MID;
                            } else {
                                col = FROST_RIM; // crisp 1px glacier bevel border
                            }
                            r = (col >>> 16) & 0xFF;
                            g = (col >>> 8) & 0xFF;
                            b = col & 0xFF;
                            aByte = margin > 0.06f ? 245 : 215;
                        }
                    }
                }

                if (aByte > 8) {
                    out[idx] = (aByte << 24) | (r << 16) | (g << 8) | b;
                }
            }
        }

        return out;
    }

    /**
     * Generates a crisp emissive-only overlay containing ONLY sparse 1-pixel glowing Nether embers,
     * strictly masked to real opaque armor pixels ({@code armorMask.isOpaque(x, y)}).
     */
    public static int[] synthesizeArmorEmbers(SpriteMask armorMask, WearParams params, int seed) {
        int width = armorMask.width();
        int height = armorMask.height();
        int[] out = new int[width * height];

        if (params.ashEmberLevel() <= 0.0f || armorMask.opaqueCount() == 0) {
            return out;
        }

        float scaleX = width / 64.0f;
        float scaleY = height / 32.0f;

        for (int y = 0; y < height; y++) {
            int row = y * width;
            int ivy = (int) (y / scaleY);
            for (int x = 0; x < width; x++) {
                int idx = row + x;
                if (!armorMask.isOpaque(x, y)) {
                    continue;
                }
                int ivx = (int) (x / scaleX);
                float ember = ProceduralNoise.hashFloat(ivx, ivy, seed ^ 0xCAFEBABE);
                if (ember > (0.978f - params.ashEmberLevel() * 0.022f)) {
                    float pulse = 0.5f + 0.5f * (float) Math.sin((params.emberPhaseStep() * Math.PI * 0.5) + ember * 6.283f);
                    int col = pulse > 0.82f ? EMBER_CORE : (pulse > 0.35f ? EMBER_HOT : EMBER_RED);
                    int aByte = Math.min(255, Math.max(115, Math.round((0.60f + 0.40f * pulse) * params.ashEmberLevel() * 255.0f)));
                    out[idx] = (aByte << 24) | col;
                }
            }
        }
        return out;
    }

    /**
     * Returns true for boots (layer 1: x 0..16, y 16..32) and lower leggings legs (layer 2: x 0..16, y 20..32).
     * Because all writes are ALSO gated by {@code armorMask.isOpaque(x, y)}, transparent boot upper-caps
     * are never drawn.
     */
    private static boolean isLowerLegOrBootZone(float vx, float vy, boolean isLeggingsLayer) {
        if (isLeggingsLayer) {
            return vx < 16.0f && vy >= 21.0f;
        }
        return vx < 16.0f && vy >= 16.0f;
    }

    /**
     * Blizzard hoarfrost targets ONLY upper-facing surfaces & rims:
     * helmet crown + upper rim, chestplate pauldrons/shoulders top + upper collar.
     * Deliberately leaves helmet face center and chest center clean so base armor stays crisp & recognizable.
     */
    private static float computeArmorFrostZone(float vx, float vy, boolean isLeggingsLayer) {
        if (isLeggingsLayer) {
            // Very light frost rim along top waistband only
            if (vx >= 16.0f && vx < 40.0f && vy >= 16.0f && vy < 21.0f) {
                return 0.42f * (1.0f - (vy - 16.0f) / 5.0f);
            }
            return 0.0f;
        }
        // Helmet crown top face (x 8..16, y 0..8) and upper 3px rim of helmet sides (x 0..32, y 8..11)
        if (vx < 32.0f && vy < 16.0f) {
            if (vx >= 8.0f && vx < 16.0f && vy < 8.0f) {
                return 0.92f; // Top of helmet catches falling snow directly
            }
            if (vy >= 8.0f && vy < 11.5f) {
                return 0.78f * (1.0f - (vy - 8.0f) / 3.5f); // Crisp icy upper brow rim
            }
            return 0.0f;
        }
        // Chestplate pauldrons / shoulders (arms UV x 40..56, y 16..26)
        if (vx >= 40.0f && vx < 56.0f && vy >= 16.0f && vy < 25.0f) {
            if (vy < 20.0f) {
                return 0.98f; // Top of pauldrons/shoulders
            }
            return 0.80f * (1.0f - (vy - 20.0f) / 5.0f); // Frost dripping down upper shoulder bevel
        }
        // Chestplate collar / top shoulders (torso UV x 16..40, y 16..23)
        if (vx >= 16.0f && vx < 40.0f && vy >= 16.0f && vy < 23.0f) {
            if (vy < 20.0f) {
                return 0.88f; // Top collar/shoulder ridge
            }
            return 0.62f * (1.0f - (vy - 20.0f) / 3.0f);
        }
        return 0.0f;
    }

    private static int blendChannel(int base, int target, float alpha) {
        float c = ProceduralNoise.clamp01(alpha);
        return Math.min(255, Math.max(0, Math.round(base + (target - base) * c)));
    }
}
