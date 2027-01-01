package dev.titledneon.gearweathering.sensor;

import dev.titledneon.gearweathering.state.GearWeatheringState;

/**
 * Pure simulation step updating a player's {@link GearWeatheringState} from an {@link EnvironmentSample}.
 *
 * <p>Physical pacing rules:
 * <ul>
 *   <li>Walking in a clear snowy biome coats ONLY boots &amp; lower shins gradually (~20-25s).</li>
 *   <li>Upper-body &amp; blade hoarfrost accumulates ONLY during active snowfall (~35-40s) or powder snow freezing.</li>
 *   <li>Rain visibly wets armor &amp; weapons over ~16-18s (instant ~2s in rivers), with dripping water particles.</li>
 *   <li>Thunderstorms &amp; nearby lightning strikes charge metallic gear with crackling static electricity.</li>
 *   <li>Deserts &amp; Badlands gradually coat boots/lower gear in golden sand or warm terracotta dust (~15s moving).</li>
 *   <li>Campfires, furnaces, fire, and lava melt frost/boot-snow and dry rain with steam.</li>
 * </ul>
 */
public final class WeatheringSimulator {
    private WeatheringSimulator() {
    }

    /** Convenience overload preserving backwards compatibility for tests & callers. */
    public static void step(
            GearWeatheringState state,
            EnvironmentSample sample,
            int elapsedTicks,
            boolean enableFrost,
            boolean enableRainWetness,
            boolean enableMud,
            boolean enableNetherAsh
    ) {
        step(state, sample, elapsedTicks, enableFrost, enableRainWetness, enableMud, true, enableNetherAsh, true);
    }

    public static void step(
            GearWeatheringState state,
            EnvironmentSample sample,
            int elapsedTicks,
            boolean enableFrost,
            boolean enableRainWetness,
            boolean enableMud,
            boolean enableSand,
            boolean enableNetherAsh,
            boolean enableThunderStatic
    ) {
        float dtSeconds = Math.max(0.05f, elapsedTicks / 20.0f);

        state.setInColdBiome(sample.inColdBiome());
        state.setMovingOnGround(sample.movingOnGround());
        state.setTookDamageThisStep(sample.tookDamagePulse());
        state.decayRepairFlash(elapsedTicks);

        // --- 1. Rain & Water Wetness ---
        if (!enableRainWetness) {
            state.setWetnessLevel(0.0f);
        } else {
            float wetness = state.wetnessLevel();
            if (sample.inWater()) {
                wetness += 0.55f * dtSeconds; // River soaks gear in ~2s
            } else if (sample.inRain()) {
                wetness += 0.060f * dtSeconds; // Rain visibly wets armor/gear over ~16-17s
            } else {
                float dryRate = 0.028f + sample.heatSourceStrength() * 0.24f + (sample.inNether() ? 0.35f : 0.0f);
                wetness -= dryRate * dtSeconds;
            }
            state.setWetnessLevel(wetness);
        }

        // --- Sunlight exposure (for 100% durability pristine metallic glint) ---
        state.setSunlightExposure(sample.sunlightExposure());

        // --- 2. Ground Snow on Boots & Lower Shins vs Blizzard Frost on Shoulders/Helmet/Blade ---
        if (!enableFrost) {
            state.setBootSnowLevel(0.0f);
            state.setFrostLevel(0.0f);
        } else {
            // 2a. Boot & lower-leg snow: walking through snow blocks / snow layers in a cold biome
            float bootSnow = state.bootSnowLevel();
            if (sample.heatSourceStrength() > 0.05f || sample.inNether() || sample.onFireOrNearLava()) {
                float meltRate = 0.20f + sample.heatSourceStrength() * 0.42f + (sample.onFireOrNearLava() ? 0.60f : 0.0f);
                bootSnow -= meltRate * dtSeconds;
            } else if (sample.inWater()) {
                bootSnow -= 0.50f * dtSeconds;
            } else if (sample.inRain()) {
                bootSnow -= 0.14f * dtSeconds;
            } else if (sample.inPowderSnow()) {
                bootSnow += 0.12f * dtSeconds; // Deep powder snow coats legs quickly (~8s)
            } else if (sample.walkingOnSnow()) {
                // Gradual buildup ONLY while walking on snow (~22s moving, ~100s standing still)
                float snowRate = sample.movingOnGround() ? 0.045f : 0.010f;
                if (sample.inSnowfall()) {
                    snowRate += 0.018f;
                }
                bootSnow += snowRate * dtSeconds;
            } else if (sample.inSnowfall()) {
                // Snowfall gently dusts boots even on stone/wood paths
                bootSnow += 0.020f * dtSeconds;
            } else if (!sample.inColdBiome()) {
                bootSnow -= 0.040f * dtSeconds; // Warm biome melts boot snow
            } else {
                // Stepping onto dry indoor/stone ground in cold biome shakes snow off gently
                bootSnow -= (sample.movingOnGround() ? 0.015f : 0.004f) * dtSeconds;
            }
            state.setBootSnowLevel(bootSnow);

            // 2b. Blizzard hoarfrost on helmet, shoulders & sword guard:
            // ONLY grows during actual snowfall or freezing inside powder snow!
            float frost = state.frostLevel();
            if (sample.heatSourceStrength() > 0.05f || sample.inNether() || sample.onFireOrNearLava()) {
                float meltRate = 0.18f + sample.heatSourceStrength() * 0.42f + (sample.onFireOrNearLava() ? 0.65f : 0.0f);
                frost -= meltRate * dtSeconds;
            } else if (sample.inWater()) {
                frost -= 0.35f * dtSeconds;
            } else if (sample.inRain()) {
                frost -= 0.10f * dtSeconds;
            } else if (sample.inSnowfall() || sample.inPowderSnow()) {
                float accumulate = 0.0f;
                if (sample.inSnowfall()) {
                    accumulate += 0.026f; // Gradual ~38s in a blizzard to full shoulder frost!
                }
                if (sample.inPowderSnow()) {
                    accumulate += 0.070f; // Freezing inside powder snow (~14s)
                }
                frost += accumulate * dtSeconds;
            } else if (!sample.inColdBiome()) {
                frost -= 0.038f * dtSeconds;
            } else {
                // Clear sky in cold biome: frost never grows on shoulders, gently sublimates away
                frost -= 0.008f * dtSeconds;
            }
            state.setFrostLevel(frost);
        }

        // --- 3. Swamp Mud (accumulates on boots/legs in swamps & mud; washes off in rivers or rain) ---
        if (!enableMud) {
            state.setMudLevel(0.0f);
        } else {
            float mud = state.mudLevel();
            if (sample.inWater()) {
                mud -= 0.50f * dtSeconds;
            } else if (sample.inRain() && !sample.inSwampOrMud()) {
                mud -= 0.14f * dtSeconds;
            } else if (sample.inSwampOrMud()) {
                float mudRate = sample.movingOnGround() ? 0.095f : 0.020f; // ~10-11s running through swamp
                mud += mudRate * dtSeconds;
            } else if (sample.inRain()) {
                mud -= 0.03f * dtSeconds;
            } else {
                mud -= (sample.movingOnGround() ? 0.008f : 0.002f) * dtSeconds;
            }
            state.setMudLevel(mud);
        }

        // --- 4. Desert Sand & Badlands Red Dust (boots/lower legs & tool edges; washed off by water/rain) ---
        if (!enableSand) {
            state.setSandLevel(0.0f);
        } else {
            float sand = state.sandLevel();
            if (sample.inWater()) {
                sand -= 0.55f * dtSeconds;
            } else if (sample.inRain()) {
                sand -= 0.18f * dtSeconds;
            } else if (sample.inSandOrDust() && !sample.inSwampOrMud()) {
                float sandRate = sample.movingOnGround() ? 0.068f : 0.012f; // ~15s running across desert/badlands
                sand += sandRate * dtSeconds;
                if (sand > 0.05f) {
                    state.setRedSandTone(sample.inRedSandZone());
                }
            } else {
                // Shakes off naturally while walking on stone/grass
                sand -= (sample.movingOnGround() ? 0.016f : 0.004f) * dtSeconds;
            }
            state.setSandLevel(sand);
        }

        // --- 5. Nether Ash & Smoldering Embers (30s = 600 ticks after combat in Nether) ---
        if (!enableNetherAsh) {
            state.decayEmbers(GearWeatheringState.NETHER_EMBER_DURATION_TICKS);
        } else {
            if (sample.inWater()) {
                state.decayEmbers(elapsedTicks * 12);
            } else if (sample.inRain()) {
                state.decayEmbers(elapsedTicks * 4);
            } else if (sample.inNether() && sample.combatActive()) {
                state.triggerNetherEmbers();
            } else if (sample.onFireOrNearLava()) {
                state.boostNetherEmbers(240);
                state.decayEmbers(elapsedTicks);
            } else if (sample.inNether() && sample.movingOnGround()) {
                state.decayEmbers(elapsedTicks);
                if (state.ashEmberLevel() < 0.22f) {
                    state.setAshEmberLevel(Math.min(0.22f, state.ashEmberLevel() + 0.025f * dtSeconds));
                }
            } else {
                state.decayEmbers(elapsedTicks);
            }
        }

        // --- 6. Thunderstorm Static Charge & Lightning Surge ---
        if (!enableThunderStatic) {
            state.decayStormSurge(GearWeatheringState.STORM_SURGE_DURATION_TICKS);
            state.setStormChargeLevel(0.0f);
        } else {
            state.decayStormSurge(elapsedTicks);
            float charge = state.stormChargeLevel();
            if (sample.nearbyLightning()) {
                state.triggerStormSurge();
            } else if (sample.inThunderstorm()) {
                float surgeRatio = (float) state.stormSurgeTicksRemaining()
                        / (float) GearWeatheringState.STORM_SURGE_DURATION_TICKS;
                state.setStormChargeLevel(Math.max(charge + 0.095f * dtSeconds, surgeRatio));
            } else if (state.stormSurgeTicksRemaining() > 0) {
                if (sample.inWater()) {
                    state.decayStormSurge(elapsedTicks * 6);
                }
                float surgeRatio = (float) state.stormSurgeTicksRemaining()
                        / (float) GearWeatheringState.STORM_SURGE_DURATION_TICKS;
                state.setStormChargeLevel(surgeRatio);
            } else {
                float dischargeRate = sample.inWater() ? 0.35f : 0.14f;
                state.setStormChargeLevel(charge - dischargeRate * dtSeconds);
            }
        }
    }
}
