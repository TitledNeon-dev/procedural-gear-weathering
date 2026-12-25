package dev.titledneon.gearweathering.procedural;

import dev.titledneon.gearweathering.state.DurabilityStage;

/**
 * Artisan pixel-art procedural weathering & physical wear synthesizer.
 *
 * <p>Core visual principles:
 * <ul>
 *   <li><b>Luminance-preserving shading:</b> frost, snow, mud, and soot modulate against the original
 *       armor/tool pixel shading so rivets, helmet bevels, and blade ridges always stay vivid and readable.</li>
 *   <li><b>Strict alpha masking:</b> never paints a single pixel outside opaque armor/item geometry.</li>
 *   <li><b>Directional battle scars:</b> crisp parametric diagonal sword slashes with bright exposed-metal
 *       bevel lips (&lt;50%) and branching edge fracture cracks + real silhouette chipping (&lt;15%).</li>
 *   <li><b>Cohesive environmental detail:</b> delicate clinging water beads in rain, 3-tone crystalline
 *       ice rims &amp; icicle tips in blizzards, jagged snowy boot cuffs, tactile mud splatters, and
 *       glowing volcanic embers nestled inside charred soot pockets.</li>
 * </ul>
 */
public final class ProceduralWearSynthesizer {
    // 3-tone JAPPA crystalline frost palette
    private static final int FROST_SPARKLE = 0xFFFFFF;
    private static final int FROST_HIGH = 0xE6F8FF;
    private static final int FROST_MID = 0xADE4FF;
    private static final int FROST_SHADOW = 0x6CBBE8;

    // 3-tone vanilla snow palette (for ground snow on boots & lower shins)
    private static final int SNOW_HIGH = 0xFAFDFE;
    private static final int SNOW_MID = 0xDFEEF9;
    private static final int SNOW_SHADOW = 0xA4C7E2;

    // Tactile 3-tone bog mud palette
    private static final int MUD_SPEC = 0x725030;
    private static final int MUD_MID = 0x4E351F;
    private static final int MUD_DEEP = 0x2F1E10;

    // Volcanic charred soot & glowing fiery embers
    private static final int ASH_DARK = 0x1A1416;
    private static final int ASH_MID = 0x2E2427;
    private static final int EMBER_CORE = 0xFFC038;
    private static final int EMBER_HOT = 0xFF6B12;
    private static final int EMBER_RED = 0xE63208;

    // Delicate clinging rainwater beads & rich wet-metal glaze
    private static final int WET_GLAZE = 0x09192C;
    private static final int DEWDROP_LIGHT = 0xE8FAFF;

    private ProceduralWearSynthesizer() {
    }

    /**
     * Synthesizes shading-preserving pixel-art wear & weathering onto any item sprite (16x, 32x, 64x, 128x+).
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

        // Precompute 3 crisp directional battle-slash segments in virtual [0..16] blade space
        float[][] itemSlashes = buildItemSlashLines(itemSeed);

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
                float baseLum = luminance(r, g, b);

                int edgeDist = mask.edgeDistance(x, y);
                boolean isWood = mask.isWoodLike(x, y);
                float bladeBias = ProceduralNoise.clamp01((1.0f - ny) * 0.65f + nx * 0.35f);
                if (isWood) {
                    bladeBias *= 0.18f;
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
                // 2. RICH WET-METAL CONTRAST + DELICATE CLINGING WATER BEADS (rain)
                // ------------------------------------------------------------------
                if (params.wetnessLevel() > 0.0f) {
                    // Real wet-surface optics: deepens mid/shadow tones slightly more than highlights for glossy contrast
                    float wetFactor = params.wetnessLevel() * (0.22f - baseLum * 0.09f);
                    r = blendChannel(r, (WET_GLAZE >>> 16) & 0xFF, wetFactor);
                    g = blendChannel(g, (WET_GLAZE >>> 8) & 0xFF, wetFactor);
                    b = blendChannel(b, WET_GLAZE & 0xFF, wetFactor * 0.72f);

                    // 2-3 tiny crisp clinging water beads along lower guard & lower blade edge
                    if (edgeDist == 0 && !isWood && params.wetnessLevel() > 0.35f) {
                        float beadHash = ProceduralNoise.hashFloat(ivX, ivY, itemSeed ^ 0x44AA88CC);
                        if (beadHash > (0.93f - params.wetnessLevel() * 0.05f) && ny > 0.25f && ny < 0.76f) {
                            r = blendChannel(r, (DEWDROP_LIGHT >>> 16) & 0xFF, 0.72f);
                            g = blendChannel(g, (DEWDROP_LIGHT >>> 8) & 0xFF, 0.72f);
                            b = blendChannel(b, DEWDROP_LIGHT & 0xFF, 0.78f);
                        }
                    }
                }

                // ------------------------------------------------------------------
                // 3. DIRECTIONAL BATTLE SLASHES (<50%) & BRANCHING CRACKS (<15%)
                // ------------------------------------------------------------------
                if (params.wearSeverity() > 0.0f && !isWood) {
                    int activeSlashes = params.durabilityStage() == DurabilityStage.CRITICAL ? 3 : 2;
                    for (int s = 0; s < activeSlashes; s++) {
                        float dist = distToSegment(vx, vy, itemSlashes[s][0], itemSlashes[s][1], itemSlashes[s][2], itemSlashes[s][3]);
                        if (dist < 0.52f) {
                            // Crisp dark steel scratch gouge
                            float depth = Math.min(0.76f, 0.44f + params.wearSeverity() * 0.38f);
                            r = blendChannel(r, (int) (r * 0.26f), depth);
                            g = blendChannel(g, (int) (g * 0.27f), depth);
                            b = blendChannel(b, (int) (b * 0.32f), depth);
                        } else {
                            // Subtle bright exposed-metal bevel highlight on the adjacent pixel
                            float bevelDist = distToSegment(vx - 0.85f, vy - 0.85f, itemSlashes[s][0], itemSlashes[s][1], itemSlashes[s][2], itemSlashes[s][3]);
                            if (bevelDist < 0.48f) {
                                r = blendChannel(r, 246, 0.38f);
                                g = blendChannel(g, 250, 0.40f);
                                b = blendChannel(b, 255, 0.45f);
                            }
                        }
                    }

                    // Crisp dark micro-nicks on outer blade edge
                    if (edgeDist == 0 && bladeBias > 0.32f) {
                        float nick = ProceduralNoise.hashFloat(ivX, ivY, itemSeed ^ 0x7F4A7C15);
                        if (nick > (0.88f - params.wearSeverity() * 0.20f)) {
                            r = (int) (r * 0.42f);
                            g = (int) (g * 0.42f);
                            b = (int) (b * 0.48f);
                        }
                    }

                    // Sharp branching fracture cracks at <15% CRITICAL
                    if (params.durabilityStage() == DurabilityStage.CRITICAL) {
                        float crack = ProceduralNoise.worleyEdge(vx * 0.44f, vy * 0.44f, itemSeed ^ 0x6B8B4567);
                        float crackThresh = 0.044f + (params.wearSeverity() - 0.70f) * 0.075f;
                        if (crack < crackThresh && bladeBias > 0.22f) {
                            r = blendChannel(r, 15, 0.86f);
                            g = blendChannel(g, 17, 0.86f);
                            b = blendChannel(b, 23, 0.86f);
                        }
                    }
                }

                // ------------------------------------------------------------------
                // 4. TACTILE SHADING-PRESERVED SWAMP MUD SPLATTERS (lower blade & guard)
                // ------------------------------------------------------------------
                if (params.mudLevel() > 0.0f && !isWood) {
                    float h = ProceduralNoise.hashFloat(ivX, ivY, itemSeed ^ 0x2B992DD);
                    float clump = ProceduralNoise.valueNoise(vx * 0.72f, vy * 0.72f, itemSeed ^ 0x2B992DD);
                    float mudLine = 0.86f - params.mudLevel() * 0.42f;
                    boolean inCrust = ny >= (mudLine + (clump - 0.5f) * 0.20f);
                    boolean isDot = ny >= (mudLine - 0.24f) && h > (0.89f - params.mudLevel() * 0.10f);
                    if (inCrust || isDot) {
                        int baseMud = h > 0.80f ? MUD_SPEC : (clump > 0.48f ? MUD_MID : MUD_DEEP);
                        int shadedMud = modulateShade(baseMud, baseLum, 0.72f, 0.44f);
                        r = blendChannel(r, (shadedMud >>> 16) & 0xFF, 0.88f);
                        g = blendChannel(g, (shadedMud >>> 8) & 0xFF, 0.88f);
                        b = blendChannel(b, shadedMud & 0xFF, 0.88f);
                    }
                }

                // ------------------------------------------------------------------
                // 5. VOLCANIC CHARRED SOOT & COHESIVE EMBER POCKETS (Nether)
                // ------------------------------------------------------------------
                if (params.ashEmberLevel() > 0.0f && !isWood) {
                    float soot = ProceduralNoise.valueNoise(vx * 0.70f, vy * 0.70f, itemSeed ^ 0x55AA33CC);
                    float edgeBonus = edgeDist == 0 ? 0.16f : 0.0f;
                    float sootThresh = 0.88f - params.ashEmberLevel() * 0.30f;
                    boolean isSooted = (soot + edgeBonus) > sootThresh;
                    if (isSooted) {
                        int col = soot > 0.62f ? ASH_DARK : ASH_MID;
                        int shadedAsh = modulateShade(col, baseLum, 0.75f, 0.35f);
                        r = blendChannel(r, (shadedAsh >>> 16) & 0xFF, 0.78f);
                        g = blendChannel(g, (shadedAsh >>> 8) & 0xFF, 0.78f);
                        b = blendChannel(b, shadedAsh & 0xFF, 0.78f);

                        // Glowing embers nestled INSIDE charred soot pockets!
                        float ember = ProceduralNoise.hashFloat(ivX, ivY, itemSeed ^ 0xDEADBEEF);
                        if (ember > (0.93f - params.ashEmberLevel() * 0.06f)) {
                            float pulse = 0.5f + 0.5f * (float) Math.sin((params.emberPhaseStep() * Math.PI * 0.5) + ember * 6.283f);
                            int eCol = pulse > 0.78f ? EMBER_CORE : (pulse > 0.35f ? EMBER_HOT : EMBER_RED);
                            r = (eCol >>> 16) & 0xFF;
                            g = (eCol >>> 8) & 0xFF;
                            b = eCol & 0xFF;
                        }
                    }
                }

                // ------------------------------------------------------------------
                // 6. SHADING-PRESERVED CRYSTALLINE BLADE & GUARD FROST (spares center & grip!)
                // ------------------------------------------------------------------
                if (params.frostLevel() > 0.0f && !isWood && ny < 0.78f) {
                    float crystal = ProceduralNoise.hashFloat(ivX, ivY, itemSeed ^ 0x1F2E3D4C);
                    float cluster = ProceduralNoise.valueNoise(vx * 0.80f, vy * 0.80f, itemSeed ^ 0x1F2E3D4C);
                    boolean onEdge = edgeDist == 0;
                    boolean onGuard = Math.abs(ny - 0.62f) < 0.11f;

                    // Focus on outer silhouette edge & crossguard corners — keep central blade core gleaming!
                    float score = (onEdge ? 0.54f : 0.08f)
                            + (onGuard && onEdge ? 0.24f : (onGuard ? 0.12f : 0.0f))
                            + (1.0f - ny) * 0.16f
                            + cluster * 0.34f;
                    float threshold = 1.20f - params.frostLevel() * 0.46f;

                    if (score > threshold) {
                        float margin = score - threshold;
                        int iceCol;
                        if (onEdge && crystal > 0.70f) {
                            iceCol = FROST_SPARKLE;
                        } else if (margin > 0.14f) {
                            iceCol = modulateShade(FROST_HIGH, baseLum, 0.82f, 0.28f);
                        } else if (margin > 0.05f) {
                            iceCol = modulateShade(FROST_MID, baseLum, 0.78f, 0.32f);
                        } else {
                            iceCol = FROST_SHADOW;
                        }
                        float mix = onEdge ? 0.88f : 0.76f;
                        r = blendChannel(r, (iceCol >>> 16) & 0xFF, mix);
                        g = blendChannel(g, (iceCol >>> 8) & 0xFF, mix);
                        b = blendChannel(b, iceCol & 0xFF, mix);
                    }
                }

                out[idx] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }

        return out;
    }

    /**
     * Generates a shading-preserving crisp pixel-art armor weathering overlay strictly masked to
     * the REAL opaque pixels of the active armor texture ({@code baseArmorArgb} / {@code armorMask}).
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

        float scaleX = width / 64.0f;
        float scaleY = height / 32.0f;
        int edgeUnit = Math.max(1, Math.round(scaleX));

        // Deterministic directional battle-slash scars across helmet, chestplate, pauldrons & legs
        float[][] armorSlashes = buildArmorSlashLines(isLeggingsLayer, seed);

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

                int basePx = baseArmorArgb[idx];
                float baseLum = luminance((basePx >>> 16) & 0xFF, (basePx >>> 8) & 0xFF, basePx & 0xFF);

                int r = 0;
                int g = 0;
                int b = 0;
                int aByte = 0;

                // ------------------------------------------------------------------
                // 1. RICH WET-METAL DARKENING + DELICATE CLINGING WATER BEADS (rain)
                // ------------------------------------------------------------------
                if (params.wetnessLevel() > 0.0f) {
                    // Rich glossy contrast darkening (deeper on darker armor pixels, lighter on bright bevels)
                    float wetAlpha = (0.10f + params.wetnessLevel() * 0.16f) * (1.15f - baseLum * 0.45f);
                    r = (WET_GLAZE >>> 16) & 0xFF;
                    g = (WET_GLAZE >>> 8) & 0xFF;
                    b = WET_GLAZE & 0xFF;
                    aByte = Math.min(90, Math.round(wetAlpha * 255.0f));

                    // Delicate clinging raindrop beads along bottom rims of helmet/pauldrons/chestplate
                    if (edgeDist < edgeUnit && params.wetnessLevel() > 0.35f) {
                        boolean isBottomEdge = (y + edgeUnit >= height) || !armorMask.isOpaque(x, y + edgeUnit);
                        if (isBottomEdge) {
                            float beadHash = ProceduralNoise.hashFloat(ivx, ivy, seed ^ 0x3377BBEE);
                            if (beadHash > (0.86f - params.wetnessLevel() * 0.10f)) {
                                r = (DEWDROP_LIGHT >>> 16) & 0xFF;
                                g = (DEWDROP_LIGHT >>> 8) & 0xFF;
                                b = DEWDROP_LIGHT & 0xFF;
                                aByte = 195;
                            }
                        }
                    }
                }

                // ------------------------------------------------------------------
                // 2. DIRECTIONAL BATTLE-SLASH SCARS (<50%) & DEEP CRACKS (<15%)
                // ------------------------------------------------------------------
                if (params.wearSeverity() > 0.0f) {
                    int slashCount = params.durabilityStage() == DurabilityStage.CRITICAL
                            ? armorSlashes.length
                            : Math.max(2, armorSlashes.length / 2);
                    for (int s = 0; s < slashCount; s++) {
                        float d = distToSegment(vx, vy, armorSlashes[s][0], armorSlashes[s][1], armorSlashes[s][2], armorSlashes[s][3]);
                        if (d < 0.56f) {
                            // Crisp dark battle-scar gouge
                            r = 18;
                            g = 21;
                            b = 27;
                            aByte = Math.max(aByte, params.durabilityStage() == DurabilityStage.CRITICAL ? 225 : 175);
                        } else {
                            // Bright metallic bevel catch-light directly beside the scratch
                            float bd = distToSegment(vx - 0.90f, vy - 0.90f, armorSlashes[s][0], armorSlashes[s][1], armorSlashes[s][2], armorSlashes[s][3]);
                            if (bd < 0.50f) {
                                r = 240;
                                g = 246;
                                b = 255;
                                aByte = Math.max(aByte, 125);
                            }
                        }
                    }
                }

                // ------------------------------------------------------------------
                // 3. SHADING-PRESERVED SWAMP MUD (organic jagged splash on boots/shins)
                // ------------------------------------------------------------------
                if (params.mudLevel() > 0.0f && isLowerLegOrBootZone(vx, vy, isLeggingsLayer)) {
                    float heightFromBottom = 31.5f - vy;
                    float maxReach = (isLeggingsLayer ? 7.0f : 5.4f) * params.mudLevel();
                    float wave = (ProceduralNoise.valueNoise(vx * 0.68f, vy * 0.68f, seed ^ 0x1A2B3C4D) - 0.45f) * 3.2f;
                    float dotHash = ProceduralNoise.hashFloat(ivx, ivy, seed ^ 0x99887766);

                    boolean inMudCrust = heightFromBottom <= (maxReach + wave);
                    boolean isSplatter = heightFromBottom <= (maxReach + 2.8f) && dotHash > (0.90f - params.mudLevel() * 0.09f);
                    if (inMudCrust || isSplatter) {
                        int baseMud;
                        if (dotHash > 0.82f && heightFromBottom > maxReach * 0.4f) {
                            baseMud = MUD_SPEC;
                        } else if (heightFromBottom < maxReach * 0.45f) {
                            baseMud = MUD_DEEP;
                        } else {
                            baseMud = MUD_MID;
                        }
                        // Preserve boot pixel-art bevel & toe-cap shading!
                        int shaded = modulateShade(baseMud, baseLum, 0.68f, 0.48f);
                        r = (shaded >>> 16) & 0xFF;
                        g = (shaded >>> 8) & 0xFF;
                        b = shaded & 0xFF;
                        aByte = isSplatter && !inMudCrust ? 215 : 238;
                    }
                }

                // ------------------------------------------------------------------
                // 4. SHADING-PRESERVED BOOT SNOW (3-tone JAPPA snow cuff on boots/shins)
                // ------------------------------------------------------------------
                if (params.bootSnowLevel() > 0.0f && isLowerLegOrBootZone(vx, vy, isLeggingsLayer)) {
                    float heightFromBottom = 31.5f - vy;
                    float maxReach = (isLeggingsLayer ? 5.2f : 4.8f) * params.bootSnowLevel();
                    float jitter = (ProceduralNoise.valueNoise(vx * 0.78f, vy * 0.78f, seed ^ 0x4E5F6A7B) - 0.45f) * 2.4f;
                    float distFromTop = (maxReach + jitter) - heightFromBottom;

                    if (distFromTop >= 0.0f) {
                        float grain = ProceduralNoise.hashFloat(ivx, ivy, seed ^ 0x4E5F6A7B);
                        int snowCol;
                        if (distFromTop < 0.85f) {
                            // Bright snowy highlight lip at the top crest of the snow drift
                            snowCol = SNOW_HIGH;
                        } else if (heightFromBottom < 1.2f || grain < 0.28f) {
                            // Cool glacial-blue shadow tucked near sole / snow grain
                            snowCol = modulateShade(SNOW_SHADOW, baseLum, 0.80f, 0.25f);
                        } else {
                            snowCol = modulateShade(SNOW_MID, baseLum, 0.78f, 0.30f);
                        }
                        r = (snowCol >>> 16) & 0xFF;
                        g = (snowCol >>> 8) & 0xFF;
                        b = snowCol & 0xFF;
                        aByte = 238;
                    }
                }

                // ------------------------------------------------------------------
                // 5. VOLCANIC CHARRED SOOT POCKETS (Nether — edge & crevice charring)
                // ------------------------------------------------------------------
                if (params.ashEmberLevel() > 0.0f) {
                    float sootScore = computeArmorSootScore(vx, vy, edgeDist, edgeUnit, seed);
                    float thresh = 0.90f - params.ashEmberLevel() * 0.32f;
                    if (sootScore > thresh) {
                        float margin = sootScore - thresh;
                        int baseAsh = margin > 0.14f ? ASH_DARK : ASH_MID;
                        int shadedAsh = modulateShade(baseAsh, baseLum, 0.75f, 0.35f);
                        r = (shadedAsh >>> 16) & 0xFF;
                        g = (shadedAsh >>> 8) & 0xFF;
                        b = shadedAsh & 0xFF;
                        aByte = margin > 0.10f ? 220 : 175;
                    }
                }

                // ------------------------------------------------------------------
                // 6. SHADING-PRESERVED 3-TONE BLIZZARD FROST & ICICLE RIMS
                // ------------------------------------------------------------------
                if (params.frostLevel() > 0.0f) {
                    float zoneWeight = computeArmorFrostZone(vx, vy, isLeggingsLayer);
                    if (zoneWeight > 0.0f) {
                        boolean onRealEdge = edgeDist < edgeUnit;
                        float cluster = ProceduralNoise.valueNoise(vx * 0.82f, vy * 0.82f, seed ^ 0x778899AA);
                        float sparkleHash = ProceduralNoise.hashFloat(ivx, ivy, seed ^ 0x336699CC);
                        // Icicle-like vertical jaggedness on side faces (y 8..12 on helmet, y 20..25 on shoulders)
                        float icicleTooth = ProceduralNoise.hashFloat(ivx, 3, seed ^ 0x5A5A5A5A) * 0.24f;

                        float score = zoneWeight * 0.64f + (onRealEdge ? 0.26f : 0.0f) + cluster * 0.26f + icicleTooth;
                        float threshold = 1.24f - params.frostLevel() * 0.52f;

                        if (score > threshold) {
                            float margin = score - threshold;
                            int iceCol;
                            if (sparkleHash > 0.84f && margin > 0.14f) {
                                iceCol = FROST_SPARKLE;
                            } else if (margin > 0.16f) {
                                // Modulate with base armor luminance so helmet/pauldron bevel shading shines through!
                                iceCol = modulateShade(FROST_HIGH, baseLum, 0.80f, 0.28f);
                            } else if (margin > 0.06f) {
                                iceCol = modulateShade(FROST_MID, baseLum, 0.76f, 0.34f);
                            } else {
                                // Cool 1px ice-blue rim border giving 3D frost thickness
                                iceCol = FROST_SHADOW;
                            }
                            r = (iceCol >>> 16) & 0xFF;
                            g = (iceCol >>> 8) & 0xFF;
                            b = iceCol & 0xFF;
                            aByte = margin > 0.08f ? 228 : 195;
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
     * Generates crisp fullbright volcanic embers nestled strictly INSIDE charred soot pockets
     * and strictly inside opaque armor pixels.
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
        int edgeUnit = Math.max(1, Math.round(scaleX));
        float sootThresh = 0.90f - params.ashEmberLevel() * 0.32f;

        for (int y = 0; y < height; y++) {
            int row = y * width;
            float vy = y / scaleY;
            int ivy = (int) vy;
            for (int x = 0; x < width; x++) {
                int idx = row + x;
                if (!armorMask.isOpaque(x, y)) {
                    continue;
                }
                float vx = x / scaleX;
                int ivx = (int) vx;
                int edgeDist = armorMask.edgeDistance(x, y);

                // Cohesive design: embers ONLY smolder inside charred soot pockets!
                if (computeArmorSootScore(vx, vy, edgeDist, edgeUnit, seed) <= sootThresh) {
                    continue;
                }

                float ember = ProceduralNoise.hashFloat(ivx, ivy, seed ^ 0xCAFEBABE);
                if (ember > (0.935f - params.ashEmberLevel() * 0.055f)) {
                    float pulse = 0.5f + 0.5f * (float) Math.sin((params.emberPhaseStep() * Math.PI * 0.5) + ember * 6.283f);
                    int col = pulse > 0.80f ? EMBER_CORE : (pulse > 0.32f ? EMBER_HOT : EMBER_RED);
                    int aByte = Math.min(255, Math.max(130, Math.round((0.65f + 0.35f * pulse) * params.ashEmberLevel() * 255.0f)));
                    out[idx] = (aByte << 24) | col;
                }
            }
        }
        return out;
    }

    private static float computeArmorSootScore(float vx, float vy, int edgeDist, int edgeUnit, int seed) {
        float n = ProceduralNoise.valueNoise(vx * 0.65f, vy * 0.65f, seed ^ 0x55AA1122);
        float edgeBonus = edgeDist < edgeUnit ? 0.22f : (edgeDist < edgeUnit * 2 ? 0.08f : 0.0f);
        return n + edgeBonus;
    }

    private static boolean isLowerLegOrBootZone(float vx, float vy, boolean isLeggingsLayer) {
        if (isLeggingsLayer) {
            return vx < 16.0f && vy >= 21.0f;
        }
        return vx < 16.0f && vy >= 16.0f;
    }

    /**
     * Blizzard hoarfrost targets ONLY upper-facing ridges & edges:
     * helmet top rim/edges (preserving center plate shading!), brow icicle teeth,
     * chestplate pauldron tops and collar ridge.
     */
    private static float computeArmorFrostZone(float vx, float vy, boolean isLeggingsLayer) {
        if (isLeggingsLayer) {
            if (vx >= 16.0f && vx < 40.0f && vy >= 16.0f && vy < 20.5f) {
                return 0.40f * (1.0f - (vy - 16.0f) / 4.5f);
            }
            return 0.0f;
        }
        // Helmet top face (x 8..16, y 0..8) — stronger around crown rim so center keeps helmet depth!
        if (vx < 32.0f && vy < 16.0f) {
            if (vx >= 8.0f && vx < 16.0f && vy < 8.0f) {
                float dx = Math.abs(vx - 11.5f) / 4.0f;
                float dy = Math.abs(vy - 3.5f) / 4.0f;
                float rimBias = Math.max(dx, dy);
                return 0.64f + rimBias * 0.34f;
            }
            // Upper brow & helmet side rims (y 8..11.5)
            if (vy >= 8.0f && vy < 11.5f) {
                return 0.76f * (1.0f - (vy - 8.0f) / 3.5f);
            }
            return 0.0f;
        }
        // Chestplate pauldrons / shoulders (arms UV x 40..56, y 16..24.5)
        if (vx >= 40.0f && vx < 56.0f && vy >= 16.0f && vy < 24.5f) {
            if (vy < 20.0f) {
                return 0.94f;
            }
            return 0.78f * (1.0f - (vy - 20.0f) / 4.5f);
        }
        // Chestplate upper shoulder/collar ridge (torso UV x 16..40, y 16..22.5)
        if (vx >= 16.0f && vx < 40.0f && vy >= 16.0f && vy < 22.5f) {
            if (vy < 20.0f) {
                return 0.84f;
            }
            return 0.60f * (1.0f - (vy - 20.0f) / 2.5f);
        }
        return 0.0f;
    }

    /** Builds 3 clean parametric diagonal battle-slash lines across a virtual 16x16 blade/tool head. */
    private static float[][] buildItemSlashLines(int seed) {
        float j0 = (ProceduralNoise.hashFloat(1, 1, seed) - 0.5f) * 2.0f;
        float j1 = (ProceduralNoise.hashFloat(2, 2, seed) - 0.5f) * 2.0f;
        float j2 = (ProceduralNoise.hashFloat(3, 3, seed) - 0.5f) * 2.0f;
        return new float[][]{
                {6.5f + j0, 4.5f + j0 * 0.5f, 11.5f + j0, 8.5f + j0 * 0.5f},
                {8.5f + j1, 1.5f, 13.0f + j1, 5.2f},
                {4.5f + j2, 7.0f, 8.8f + j2, 10.6f}
        };
    }

    /** Builds clean directional sword-slash battle scars positioned on real armor plates (64x32 UV space). */
    private static float[][] buildArmorSlashLines(boolean isLeggingsLayer, int seed) {
        float j0 = (ProceduralNoise.hashFloat(10, 1, seed) - 0.5f) * 1.6f;
        float j1 = (ProceduralNoise.hashFloat(20, 2, seed) - 0.5f) * 1.6f;
        if (isLeggingsLayer) {
            return new float[][]{
                    {4.5f + j0, 21.0f, 10.5f + j0, 26.5f},
                    {20.5f + j1, 19.0f, 26.5f + j1, 24.0f},
                    {1.5f, 24.5f + j0, 6.5f, 29.0f + j0},
                    {28.0f + j0, 20.5f, 34.5f + j0, 25.5f}
            };
        }
        return new float[][]{
                // Chestplate front breastplate diagonal battle slash!
                {20.5f + j0, 21.0f, 26.8f + j0, 27.2f},
                // Helmet brow / cheek battle scratch
                {9.5f + j1, 9.0f, 14.5f + j1, 13.5f},
                // Chestplate back slash
                {31.5f + j0, 21.5f, 37.5f + j0, 27.5f},
                // Pauldron / shoulder gouge
                {44.5f + j1, 20.0f, 49.5f + j1, 24.5f},
                // Helmet crown / side scratch
                {2.5f + j0, 9.5f, 7.0f + j0, 13.5f},
                // Boot scuff slash
                {4.5f + j1, 27.0f, 10.5f + j1, 30.8f}
        };
    }

    private static float distToSegment(float px, float py, float x1, float y1, float x2, float y2) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float lenSq = dx * dx + dy * dy;
        if (lenSq < 1e-5f) {
            return (float) Math.hypot(px - x1, py - y1);
        }
        float t = ProceduralNoise.clamp01(((px - x1) * dx + (py - y1) * dy) / lenSq);
        float projX = x1 + t * dx;
        float projY = y1 + t * dy;
        return (float) Math.hypot(px - projX, py - projY);
    }

    private static float luminance(int r, int g, int b) {
        return (r * 0.299f + g * 0.587f + b * 0.114f) / 255.0f;
    }

    /** Modulates a weathering pigment by underlying material brightness to preserve native pixel-art shading. */
    private static int modulateShade(int rgb, float baseLum, float minGain, float lumGain) {
        float gain = minGain + baseLum * lumGain;
        int r = Math.min(255, Math.max(0, Math.round(((rgb >>> 16) & 0xFF) * gain)));
        int g = Math.min(255, Math.max(0, Math.round(((rgb >>> 8) & 0xFF) * gain)));
        int b = Math.min(255, Math.max(0, Math.round((rgb & 0xFF) * gain)));
        return (r << 16) | (g << 8) | b;
    }

    private static int blendChannel(int base, int target, float alpha) {
        float c = ProceduralNoise.clamp01(alpha);
        return Math.min(255, Math.max(0, Math.round(base + (target - base) * c)));
    }
}
