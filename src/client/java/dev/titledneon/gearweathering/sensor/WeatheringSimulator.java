package dev.titledneon.gearweathering.sensor;

import dev.titledneon.gearweathering.state.GearWeatheringState;

/**
 * Pure simulation step updating a player's {@link GearWeatheringState} from an {@link EnvironmentSample}.
 * Decoupled from Minecraft world classes for deterministic behavior and fast unit testing.
 */
public final class WeatheringSimulator {
    private WeatheringSimulator() {
    }

    /**
     * Advances weathering levels over {@code elapsedTicks} (e.g., 5 ticks = 0.25 seconds).
     */
    public static void step(
            GearWeatheringState state,
            EnvironmentSample sample,
            int elapsedTicks,
            boolean enableFrost,
            boolean enableMud,
            boolean enableNetherAsh
    ) {
        float dtSeconds = Math.max(0.05f, elapsedTicks / 20.0f);

        // --- Wetness ---
        float wetness = state.wetnessLevel();
        if (sample.inWater()) {
            wetness = Math.min(1.0f, wetness + 0.90f * dtSeconds);
        } else if (sample.inRain()) {
            wetness = Math.min(1.0f, wetness + 0.22f * dtSeconds);
        } else {
            float dryRate = 0.04f + sample.heatSourceStrength() * 0.28f + (sample.inNether() ? 0.35f : 0.0f);
            wetness = Math.max(0.0f, wetness - dryRate * dtSeconds);
        }
        state.setWetnessLevel(wetness);

        // --- Sunlight exposure (for 100% durability pristine metal glint) ---
        state.setSunlightExposure(sample.sunlightExposure());

        // --- 1. Frost (blizzard / powder snow accumulation; campfires & furnaces melt it with steam) ---
        if (!enableFrost) {
            state.setFrostLevel(0.0f);
        } else {
            float frost = state.frostLevel();
            if (sample.heatSourceStrength() > 0.05f || sample.inNether() || sample.onFireOrNearLava()) {
                float meltRate = 0.22f + sample.heatSourceStrength() * 0.45f + (sample.onFireOrNearLava() ? 0.65f : 0.0f);
                frost -= meltRate * dtSeconds;
            } else if (sample.inWater()) {
                frost -= 0.30f * dtSeconds;
            } else {
                float accumulate = 0.0f;
                if (sample.inSnowfall()) {
                    accumulate += 0.085f; // ~12s in blizzard to full frost
                }
                if (sample.touchingSnowOrPowderSnow()) {
                    accumulate += 0.14f;
                }
                if (accumulate > 0.0f) {
                    frost += accumulate * dtSeconds;
                } else if (!sample.inColdBiome()) {
                    // Warm / temperate biomes slowly thaw frost naturally
                    frost -= 0.045f * dtSeconds;
                } else {
                    // Cold dry biome holds frost very gently with slight sublimation
                    frost -= 0.005f * dtSeconds;
                }
            }
            state.setFrostLevel(frost);
        }

        // --- 2. Swamp Mud (accumulates on boots/legs in swamps & mud; washes off in rivers or rain) ---
        if (!enableMud) {
            state.setMudLevel(0.0f);
        } else {
            float mud = state.mudLevel();
            if (sample.inWater()) {
                mud -= 0.55f * dtSeconds; // River quickly washes boots clean (~2s)
            } else if (sample.inRain() && !sample.inSwampOrMud()) {
                mud -= 0.18f * dtSeconds; // Rain washes mud off steadily (~5-6s)
            } else if (sample.inSwampOrMud()) {
                float mudRate = sample.movingOnGround() ? 0.18f : 0.04f;
                mud += mudRate * dtSeconds;
            } else if (sample.inRain()) {
                // Standing in rain while still on mud caps slow wash/balance
                mud -= 0.04f * dtSeconds;
            } else {
                // Dried mud flakes off very slowly while walking on dry ground
                mud -= (sample.movingOnGround() ? 0.010f : 0.002f) * dtSeconds;
            }
            state.setMudLevel(mud);
        }

        // --- 3. Nether Ash & Smoldering Embers (30s = 600 ticks after combat in Nether) ---
        if (!enableNetherAsh) {
            state.decayEmbers(GearWeatheringState.NETHER_EMBER_DURATION_TICKS);
        } else {
            if (sample.inWater()) {
                // Water rapidly quenches smoldering embers
                state.decayEmbers(elapsedTicks * 12);
            } else if (sample.inNether() && sample.combatActive()) {
                // Full 30-second ember afterglow on combat in the Nether!
                state.triggerNetherEmbers();
            } else if (sample.onFireOrNearLava()) {
                // Standing right next to lava/fire softly ignites brief ash/embers (~12s)
                state.boostNetherEmbers(240);
                state.decayEmbers(elapsedTicks);
            } else if (sample.inNether() && sample.movingOnGround()) {
                // Ambient Nether ash keeps a faint ~20% soot layer while exploring
                state.decayEmbers(elapsedTicks);
                if (state.ashEmberLevel() < 0.22f) {
                    state.setAshEmberLevel(Math.min(0.22f, state.ashEmberLevel() + 0.03f * dtSeconds));
                }
            } else {
                state.decayEmbers(elapsedTicks);
            }
        }
    }
}
