package dev.titledneon.gearweathering;

import dev.titledneon.gearweathering.procedural.LruCache;
import dev.titledneon.gearweathering.procedural.ProceduralWearSynthesizer;
import dev.titledneon.gearweathering.procedural.SpriteMask;
import dev.titledneon.gearweathering.procedural.WearParams;
import dev.titledneon.gearweathering.render.WeatheringRenderTypes;
import dev.titledneon.gearweathering.state.DurabilityStage;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProceduralWearSynthesizerTest {

    private static int[] buildSyntheticSword(int size) {
        int[] argb = new int[size * size];
        int scale = size / 16;
        for (int y = 0; y < size; y++) {
            int gy = y / scale;
            for (int x = 0; x < size; x++) {
                int gx = x / scale;
                int diag = gx + gy;
                if (gx >= 5 && gy <= 10 && diag >= 14 && diag <= 16) {
                    argb[y * size + x] = 0xFFD0DCE8; // Steel blade
                } else if (gx >= 1 && gx <= 4 && gy >= 11 && gy <= 14 && Math.abs((gx + gy) - 15) <= 1) {
                    argb[y * size + x] = 0xFF7B4F2B; // Wooden handle
                }
            }
        }
        return argb;
    }

    private static int[] buildSyntheticArmorLayer1() {
        int[] argb = new int[64 * 32];
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 64; x++) {
                boolean helmet = x < 32 && y < 16 && !(x >= 8 && x < 16 && y >= 11 && y < 14);
                boolean boots = x < 16 && y >= 26;
                boolean torso = x >= 16 && x < 40 && y >= 16;
                boolean sleeves = x >= 40 && x < 56 && y >= 16 && y < 26;
                if (helmet || boots || torso || sleeves) {
                    argb[y * 64 + x] = 0xFF4AE2D6; // Diamond cyan
                }
            }
        }
        return argb;
    }

    private static int countOpaque(int[] argb) {
        int count = 0;
        for (int p : argb) {
            if (((p >>> 24) & 0xFF) > 24) {
                count++;
            }
        }
        return count;
    }

    @Test
    void criticalWearChipsBladeEdgeWithoutDestroyingSilhouetteAcrossResolutions() {
        for (int res : new int[]{16, 32, 64, 128}) {
            int[] base = buildSyntheticSword(res);
            SpriteMask mask = SpriteMask.analyze(base, res, res);
            int baseOpaque = countOpaque(base);
            assertEquals(res / 16, mask.scaleFactor());

            WearParams wornParams = WearParams.quantized(
                    DurabilityStage.WORN, 0.30f, 0f, 0f, 0f, 0f, 0f, true, 0);
            int[] worn = ProceduralWearSynthesizer.synthesizeItem(base, mask, 42, wornParams);
            assertEquals(baseOpaque, countOpaque(worn), "WORN stage must not remove alpha pixels");

            WearParams criticalParams = WearParams.quantized(
                    DurabilityStage.CRITICAL, 0.04f, 0f, 0f, 0f, 0f, 0f, true, 0);
            int[] critical = ProceduralWearSynthesizer.synthesizeItem(base, mask, 42, criticalParams);
            int criticalOpaque = countOpaque(critical);
            assertTrue(criticalOpaque < baseOpaque, "CRITICAL stage should chip at least one edge pixel at " + res + "x");
            assertTrue(criticalOpaque > (int) (baseOpaque * 0.75), "CRITICAL chipping must preserve core blade silhouette at " + res + "x");
        }
    }

    @Test
    void armorOverlayStrictlyRespectsBaseAlphaMaskZeroFloatingPixels() {
        int[] baseArmor = buildSyntheticArmorLayer1();
        SpriteMask armorMask = SpriteMask.analyze(baseArmor, 64, 32);

        WearParams maxEverything = WearParams.quantized(
                DurabilityStage.CRITICAL, 0.05f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, true, 1.0f, false, 1);
        int[] overlay = ProceduralWearSynthesizer.synthesizeArmorOverlay(baseArmor, armorMask, false, maxEverything, 123);
        int[] embers = ProceduralWearSynthesizer.synthesizeArmorEmbers(armorMask, maxEverything, 123);

        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 64; x++) {
                int idx = y * 64 + x;
                if (!armorMask.isOpaque(x, y)) {
                    assertEquals(0, overlay[idx], "Overlay must NEVER draw on transparent armor pixel (" + x + "," + y + ")");
                    assertEquals(0, embers[idx], "Embers must NEVER draw on transparent armor pixel (" + x + "," + y + ")");
                }
            }
        }
        assertTrue(countOpaque(overlay) > 100, "Expected visible weathering on opaque armor plates");
        assertTrue(countOpaque(embers) > 8, "Expected crisp glowing ember sparks on opaque armor plates");
    }

    @Test
    void desertAndBadlandsSandCoversOnlyRealBootPixelsWithDistinctPalettes() {
        int[] baseArmor = buildSyntheticArmorLayer1();
        SpriteMask armorMask = SpriteMask.analyze(baseArmor, 64, 32);

        WearParams goldenSand = WearParams.quantized(
                DurabilityStage.CLEAN, 1.0f, 0f, 0f, 0f, 0f, 1.0f, false, 0f, false, 0);
        WearParams redSand = WearParams.quantized(
                DurabilityStage.CLEAN, 1.0f, 0f, 0f, 0f, 0f, 1.0f, true, 0f, false, 0);

        int[] goldOverlay = ProceduralWearSynthesizer.synthesizeArmorOverlay(baseArmor, armorMask, false, goldenSand, 123);
        int[] redOverlay = ProceduralWearSynthesizer.synthesizeArmorOverlay(baseArmor, armorMask, false, redSand, 123);

        int goldOnBoots = 0;
        int goldElsewhere = 0;
        int colorDiffs = 0;
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 64; x++) {
                int idx = y * 64 + x;
                int a = (goldOverlay[idx] >>> 24) & 0xFF;
                if (a > 10) {
                    if (x < 16 && y >= 26) {
                        goldOnBoots++;
                        if (goldOverlay[idx] != redOverlay[idx]) colorDiffs++;
                    } else {
                        goldElsewhere++;
                    }
                }
            }
        }
        assertTrue(goldOnBoots > 35, "Expected desert sand coating on real opaque boot pixels");
        assertEquals(0, goldElsewhere, "Sand must NEVER paint outside lower boots");
        assertTrue(colorDiffs > 30, "Badlands red sand must use a distinct terracotta palette from golden sand");
    }

    @Test
    void itemEmbersAreStrictlyMaskedToOpaqueBladePixels() {
        int[] sword = buildSyntheticSword(32);
        SpriteMask mask = SpriteMask.analyze(sword, 32, 32);
        WearParams ash = WearParams.quantized(
                DurabilityStage.CLEAN, 1.0f, 0f, 0f, 0f, 0f, 0f, false, 1.0f, false, 1);

        int[] embers = ProceduralWearSynthesizer.synthesizeItemEmbers(mask, null, 777, ash);
        int lit = 0;
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                int idx = y * 32 + x;
                int a = (embers[idx] >>> 24) & 0xFF;
                if (!mask.isOpaque(x, y) || mask.isWoodLike(x, y)) {
                    assertEquals(0, a, "Item embers must never paint outside opaque metal pixels");
                } else if (a > 24) {
                    lit++;
                }
            }
        }
        assertTrue(lit > 0 && lit < 80, "Expected sparse glowing blade embers inside soot pockets, got " + lit);
    }

    @Test
    void bootSnowCoversOnlyRealBootPixelsWhileFrostTargetsUpperRims() {
        int[] baseArmor = buildSyntheticArmorLayer1();
        SpriteMask armorMask = SpriteMask.analyze(baseArmor, 64, 32);

        WearParams bootSnowOnly = WearParams.quantized(
                DurabilityStage.CLEAN, 1.0f, 0f, 1.0f, 0f, 0f, 0f, false, 0);
        int[] bootOverlay = ProceduralWearSynthesizer.synthesizeArmorOverlay(baseArmor, armorMask, false, bootSnowOnly, 123);

        int snowOnBoots = 0;
        int snowElsewhere = 0;
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 64; x++) {
                int a = (bootOverlay[y * 64 + x] >>> 24) & 0xFF;
                if (a > 10) {
                    if (x < 16 && y >= 26) snowOnBoots++;
                    else snowElsewhere++;
                }
            }
        }
        assertTrue(snowOnBoots > 35, "Expected crisp packed snow on real opaque boot pixels");
        assertEquals(0, snowElsewhere, "Boot snow must NEVER draw outside real opaque boot pixels");

        WearParams frostOnly = WearParams.quantized(
                DurabilityStage.CLEAN, 1.0f, 1.0f, 0f, 0f, 0f, 0f, false, 0);
        int[] frostOverlay = ProceduralWearSynthesizer.synthesizeArmorOverlay(baseArmor, armorMask, false, frostOnly, 123);
        int frostPixels = countOpaque(frostOverlay);
        assertTrue(frostPixels > 40 && frostPixels < 420,
                "Frost should form crisp upper-rim clusters without covering the entire helmet/chestplate, got " + frostPixels);
    }

    @Test
    void gpuSheenTexturesAreSmoothAndWellBounded() {
        int[] sunTex = WeatheringRenderTypes.generateSunGlintTexture(256, 1.0f);
        int[] rainTex = WeatheringRenderTypes.generateRainSheenTexture(256, 1.0f);
        int[] stormTex = WeatheringRenderTypes.generateStormStaticTexture(256, 1.0f);

        int sunLit = countOpaque(sunTex);
        int rainLit = countOpaque(rainTex);
        int stormLit = countOpaque(stormTex);
        assertTrue(sunLit > 4000 && sunLit < 30000, "Sunlit ribbon coverage out of range: " + sunLit);
        assertTrue(rainLit > 2000 && rainLit < 50000, "Rain droplets coverage out of range: " + rainLit);
        assertTrue(stormLit > 800 && stormLit < 22000, "Storm static micro-arcs should be crisp & sparse, got " + stormLit);
        assertNotEquals(sunLit, stormLit);
    }

    @Test
    void lruCacheEvictsOldestAndCallsCleanupCallback() {
        List<String> evicted = new ArrayList<>();
        LruCache<Integer, String> cache = new LruCache<>(2, evicted::add);
        cache.put(1, "A");
        cache.put(2, "B");
        cache.get(1);
        cache.put(3, "C");

        assertEquals(2, cache.size());
        assertEquals(List.of("B"), evicted);
        cache.clear();
        assertEquals(0, cache.size());
        assertEquals(3, evicted.size());
    }
}
