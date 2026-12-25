package dev.titledneon.gearweathering;

import dev.titledneon.gearweathering.procedural.LruCache;
import dev.titledneon.gearweathering.procedural.ProceduralWearSynthesizer;
import dev.titledneon.gearweathering.procedural.SpriteMask;
import dev.titledneon.gearweathering.procedural.WearParams;
import dev.titledneon.gearweathering.state.DurabilityStage;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
                    DurabilityStage.WORN, 0.30f, 0f, 0f, 0f, 0f, 0f, 0f, true, 0, 0, 0);
            int[] worn = ProceduralWearSynthesizer.synthesizeItem(base, mask, 42, wornParams);
            assertEquals(baseOpaque, countOpaque(worn), "WORN stage must not remove alpha pixels");

            WearParams criticalParams = WearParams.quantized(
                    DurabilityStage.CRITICAL, 0.04f, 0f, 0f, 0f, 0f, 0f, 0f, true, 0, 0, 0);
            int[] critical = ProceduralWearSynthesizer.synthesizeItem(base, mask, 42, criticalParams);
            int criticalOpaque = countOpaque(critical);
            assertTrue(criticalOpaque < baseOpaque, "CRITICAL stage should chip at least one edge pixel at " + res + "x");
            assertTrue(criticalOpaque > (int) (baseOpaque * 0.75), "CRITICAL chipping must preserve core blade silhouette at " + res + "x");
        }
    }

    @Test
    void bootSnowCoversOnlyBootsWhileBlizzardFrostCoversShouldersAndHelmet() {
        WearParams bootSnowOnly = WearParams.quantized(
                DurabilityStage.CLEAN, 1.0f, 0f, 1.0f, 0f, 0f, 0f, 0f, false, 0, 0, 0);
        int[] bootOverlay = ProceduralWearSynthesizer.synthesizeArmorOverlay(false, bootSnowOnly, 123);

        int snowOnBoots = 0;
        int snowOnHelmetOrShoulders = 0;
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 64; x++) {
                int a = (bootOverlay[y * 64 + x] >>> 24) & 0xFF;
                if (a > 10) {
                    if (x < 16 && y >= 16) snowOnBoots++;
                    if ((x < 32 && y < 16) || (x >= 40 && x < 56 && y >= 16)) snowOnHelmetOrShoulders++;
                }
            }
        }
        assertTrue(snowOnBoots > 35, "Expected visible snow on boots UV");
        assertEquals(0, snowOnHelmetOrShoulders, "Ground boot snow must NEVER appear on helmet or shoulders");

        WearParams frostOnly = WearParams.quantized(
                DurabilityStage.CLEAN, 1.0f, 1.0f, 0f, 0f, 0f, 0f, 0f, false, 0, 0, 0);
        int[] frostOverlay = ProceduralWearSynthesizer.synthesizeArmorOverlay(false, frostOnly, 123);
        int frostOnShouldersAndHelmet = 0;
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 64; x++) {
                int a = (frostOverlay[y * 64 + x] >>> 24) & 0xFF;
                if (a > 10 && ((x < 32 && y < 16) || (x >= 40 && x < 56 && y >= 16))) {
                    frostOnShouldersAndHelmet++;
                }
            }
        }
        assertTrue(frostOnShouldersAndHelmet > 80, "Expected strong frost on helmet crown and chestplate shoulders");
    }

    @Test
    void rainWetnessCreatesAnimatedSlidingStreaksAndSunlitGlintShinesOnPristineGear() {
        WearParams rainFrameA = WearParams.quantized(
                DurabilityStage.CLEAN, 1.0f, 0f, 0f, 0.9f, 0f, 0f, 0f, false, 0, 0, 0);
        WearParams rainFrameB = WearParams.quantized(
                DurabilityStage.CLEAN, 1.0f, 0f, 0f, 0.9f, 0f, 0f, 0f, false, 0, 3, 0);

        int[] overlayA = ProceduralWearSynthesizer.synthesizeArmorOverlay(false, rainFrameA, 77);
        int[] overlayB = ProceduralWearSynthesizer.synthesizeArmorOverlay(false, rainFrameB, 77);
        assertTrue(countOpaque(overlayA) > 500, "Rain wetness should visibly coat armor surfaces");
        assertFalse(Arrays.equals(overlayA, overlayB), "Rain droplets/streaks should animate downward across phases");

        // Pristine armor sunlit glint produces luminous fullbright pixels during active sweep
        WearParams sunlitSweep = WearParams.quantized(
                DurabilityStage.PRISTINE, 1.0f, 0f, 0f, 0f, 0f, 0f, 1.0f, false, 0, 0, 3);
        assertTrue(sunlitSweep.needsEmissiveArmorPass());
        int[] glintEmissive = ProceduralWearSynthesizer.synthesizeArmorEmissive(sunlitSweep, 77);
        assertTrue(countOpaque(glintEmissive) > 80, "Expected visible animated sunlit specular band on pristine armor");

        // Resting phase produces identity params (zero extra work between flashes)
        WearParams sunlitRest = WearParams.quantized(
                DurabilityStage.PRISTINE, 1.0f, 0f, 0f, 0f, 0f, 0f, 1.0f, false, 0, 0, 0);
        assertTrue(sunlitRest.isIdentity(), "Resting glint phase should reuse clean base texture");

        // Pristine sword visibly brightens during active sweep
        int[] sword = buildSyntheticSword(16);
        SpriteMask mask = SpriteMask.analyze(sword, 16, 16);
        int[] glintedSword = ProceduralWearSynthesizer.synthesizeItem(sword, mask, 42, sunlitSweep);
        assertFalse(Arrays.equals(sword, glintedSword), "Sunlit glint sweep must visibly brighten pristine blade");
    }

    @Test
    void armorOverlayTargetsBootsForMudAndEmitsGlowingNetherEmbers() {
        WearParams mudOnly = WearParams.quantized(
                DurabilityStage.CLEAN, 1.0f, 0f, 0f, 0f, 1.0f, 0f, 0f, false, 0, 0, 0);
        int[] mudOverlay = ProceduralWearSynthesizer.synthesizeArmorOverlay(false, mudOnly, 123);

        int mudOnBoots = 0;
        int mudOnHelmet = 0;
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 64; x++) {
                int a = (mudOverlay[y * 64 + x] >>> 24) & 0xFF;
                if (a > 10) {
                    if (x < 16 && y >= 16) mudOnBoots++;
                    if (x < 32 && y < 16) mudOnHelmet++;
                }
            }
        }
        assertTrue(mudOnBoots > 30, "Expected visible mud splatter on boots UV");
        assertEquals(0, mudOnHelmet, "Swamp mud should not appear on helmet UV");

        WearParams ashOnly = WearParams.quantized(
                DurabilityStage.CLEAN, 1.0f, 0f, 0f, 0f, 0f, 1.0f, 0f, false, 1, 0, 0);
        int[] embers = ProceduralWearSynthesizer.synthesizeArmorEmissive(ashOnly, 123);
        assertTrue(countOpaque(embers) > 15, "Expected glowing emissive ember pixels for Nether ash state");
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
