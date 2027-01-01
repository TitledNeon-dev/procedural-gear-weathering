package dev.titledneon.gearweathering;

import dev.titledneon.gearweathering.sensor.EnvironmentSample;
import dev.titledneon.gearweathering.sensor.WeatheringSimulator;
import dev.titledneon.gearweathering.state.GearWeatheringState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatheringSimulatorTest {

    private static EnvironmentSample sample(
            boolean inSnowfall, boolean inColdBiome, boolean walkingOnSnow, boolean inPowderSnow,
            float heat, boolean inRain, boolean inThunder, boolean nearbyLightning,
            boolean inWater, boolean inSwampOrMud, boolean inSand, boolean inRedSand,
            boolean moving, boolean inNether, boolean combat, boolean tookDamage,
            boolean onFire, float sunlight
    ) {
        return new EnvironmentSample(
                inSnowfall, inColdBiome, walkingOnSnow, inPowderSnow, heat,
                inRain, inThunder, nearbyLightning, inWater, inSwampOrMud,
                inSand, inRedSand, moving, inNether, combat, tookDamage, onFire, sunlight
        );
    }

    @Test
    void clearSnowyBiomeCoatsOnlyBootsGraduallyAndDoesNotFrostShoulders() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample clearSnowWalk = sample(
                false, true, true, false, 0.0f,
                false, false, false, false, false, false, false,
                true, false, false, false, false, 0.7f
        );

        for (int i = 0; i < 40; i++) {
            WeatheringSimulator.step(state, clearSnowWalk, 5, true, true, true, true, true, true);
        }

        assertEquals(0.0f, state.frostLevel(), 0.001f, "Clear snowy biome must NOT frost helmet/shoulders");
        assertTrue(state.bootSnowLevel() > 0.35f && state.bootSnowLevel() < 0.65f,
                "Boot snow should accumulate gradually over ~22s, got " + state.bootSnowLevel());
    }

    @Test
    void blizzardAccumulatesFrostGraduallyAndCampfireMeltsWithSteam() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample blizzard = sample(
                true, true, true, false, 0.0f,
                false, false, false, false, false, false, false,
                true, false, false, false, false, 0.0f
        );

        for (int i = 0; i < 40; i++) {
            WeatheringSimulator.step(state, blizzard, 5, true, true, true, true, true, true);
        }
        assertTrue(state.frostLevel() > 0.18f && state.frostLevel() < 0.40f,
                "Blizzard frost should ramp up gradually, got " + state.frostLevel());

        for (int i = 0; i < 120; i++) {
            WeatheringSimulator.step(state, blizzard, 5, true, true, true, true, true, true);
        }
        assertTrue(state.frostLevel() > 0.85f, "Expected strong frost after 40s in blizzard, got " + state.frostLevel());

        EnvironmentSample campfire = sample(
                false, true, false, false, 0.95f,
                false, false, false, false, false, false, false,
                false, false, false, false, false, 0.0f
        );
        WeatheringSimulator.step(state, campfire, 5, true, true, true, true, true, true);
        assertTrue(state.isFrostMeltingRapidly(), "Expected rapid melting steam flag near campfire");

        for (int i = 0; i < 20; i++) {
            WeatheringSimulator.step(state, campfire, 5, true, true, true, true, true, true);
        }
        assertEquals(0.0f, state.frostLevel(), 0.01f, "Frost should melt completely next to campfire");
        assertEquals(0.0f, state.bootSnowLevel(), 0.01f, "Boot snow should also melt next to campfire");
    }

    @Test
    void rainWetsGearSmoothlyAndCampfireDriesWithSteam() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample rain = sample(
                false, false, false, false, 0.0f,
                true, false, false, false, false, false, false,
                true, false, false, false, false, 0.1f
        );

        for (int i = 0; i < 60; i++) {
            WeatheringSimulator.step(state, rain, 5, true, true, true, true, true, true);
        }
        assertTrue(state.wetnessLevel() > 0.80f, "Expected soaked gear after 15s in rain, got " + state.wetnessLevel());

        EnvironmentSample indoorCampfire = sample(
                false, false, false, false, 0.90f,
                false, false, false, false, false, false, false,
                false, false, false, false, false, 0.0f
        );
        WeatheringSimulator.step(state, indoorCampfire, 5, true, true, true, true, true, true);
        assertTrue(state.isDryingRapidly(), "Expected rapid drying steam near campfire");
    }

    @Test
    void mudBuildsInSwampAndWashesOffInRiver() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample swampRun = sample(
                false, false, false, false, 0.0f,
                false, false, false, false, true, false, false,
                true, false, false, false, false, 0.5f
        );

        for (int i = 0; i < 40; i++) {
            WeatheringSimulator.step(state, swampRun, 5, true, true, true, true, true, true);
        }
        assertTrue(state.mudLevel() > 0.8f, "Expected muddy boots after running through swamp");

        EnvironmentSample river = sample(
                false, false, false, false, 0.0f,
                false, false, false, true, false, false, false,
                true, false, false, false, false, 0.5f
        );
        WeatheringSimulator.step(state, river, 5, true, true, true, true, true, true);
        assertTrue(state.isMudWashingOff(), "Expected wash-off droplet trigger in river");

        for (int i = 0; i < 20; i++) {
            WeatheringSimulator.step(state, river, 5, true, true, true, true, true, true);
        }
        assertEquals(0.0f, state.mudLevel(), 0.01f, "River should wash mud clean");
    }

    @Test
    void desertAndBadlandsSandCoatsBootsAndWashesOffInRain() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample badlandsRun = sample(
                false, false, false, false, 0.0f,
                false, false, false, false, false, true, true,
                true, false, false, false, false, 0.9f
        );

        for (int i = 0; i < 60; i++) { // 15 seconds running across Badlands
            WeatheringSimulator.step(state, badlandsRun, 5, true, true, true, true, true, true);
        }
        assertTrue(state.sandLevel() > 0.85f, "Expected dusty boots in Badlands, got " + state.sandLevel());
        assertTrue(state.redSandTone(), "Badlands dust must set redSandTone = true");

        EnvironmentSample desertRun = sample(
                false, false, false, false, 0.0f,
                false, false, false, false, false, true, false,
                true, false, false, false, false, 0.9f
        );
        WeatheringSimulator.step(state, desertRun, 5, true, true, true, true, true, true);
        assertFalse(state.redSandTone(), "Stepping onto golden desert sand updates tone to golden");

        EnvironmentSample rain = sample(
                false, false, false, false, 0.0f,
                true, false, false, false, false, false, false,
                true, false, false, false, false, 0.1f
        );
        for (int i = 0; i < 30; i++) {
            WeatheringSimulator.step(state, rain, 5, true, true, true, true, true, true);
        }
        assertEquals(0.0f, state.sandLevel(), 0.02f, "Rain should wash sand dust off boots");
    }

    @Test
    void thunderstormAndNearbyLightningChargeMetalAndRepairFlashBoostsSheen() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample lightningStrike = sample(
                false, false, false, false, 0.0f,
                true, true, true, false, false, false, false,
                false, false, false, false, false, 0.0f
        );

        WeatheringSimulator.step(state, lightningStrike, 5, true, true, true, true, true, true);
        assertEquals(1.0f, state.stormChargeLevel(), 0.001f);
        assertEquals(GearWeatheringState.STORM_SURGE_DURATION_TICKS, state.stormSurgeTicksRemaining());

        // Repair flash boosts sunlight sheen even indoors/at night
        state.triggerRepairFlash();
        assertEquals(1.0f, state.sunlightExposure(), 0.001f);

        EnvironmentSample calmIndoor = sample(
                false, false, false, false, 0.0f,
                false, false, false, false, false, false, false,
                false, false, false, false, false, 0.0f
        );
        for (int i = 0; i < 20; i++) {
            WeatheringSimulator.step(state, calmIndoor, 5, true, true, true, true, true, true);
        }
        assertEquals(0.0f, state.repairFlashStrength(), 0.001f, "Repair flash should subside cleanly after 3.5s");
        assertTrue(state.stormChargeLevel() < 0.7f, "Storm charge should decay indoors after lightning surge");
    }

    @Test
    void netherCombatTriggersThirtySecondEmbersAndWaterQuenchesThem() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample netherFight = sample(
                false, false, false, false, 0.0f,
                false, false, false, false, false, false, false,
                true, true, true, false, false, 0.0f
        );

        WeatheringSimulator.step(state, netherFight, 5, true, true, true, true, true, true);
        assertEquals(GearWeatheringState.NETHER_EMBER_DURATION_TICKS, state.emberTicksRemaining());
        assertEquals(1.0f, state.ashEmberLevel(), 0.001f);

        EnvironmentSample calmOverworld = sample(
                false, false, false, false, 0.0f,
                false, false, false, false, false, false, false,
                false, false, false, false, false, 0.8f
        );
        for (int i = 0; i < 60; i++) {
            WeatheringSimulator.step(state, calmOverworld, 5, true, true, true, true, true, true);
        }
        assertEquals(300, state.emberTicksRemaining());
        assertEquals(0.5f, state.ashEmberLevel(), 0.02f);

        EnvironmentSample splashWater = sample(
                false, false, false, false, 0.0f,
                false, false, false, true, false, false, false,
                false, false, false, false, false, 0.8f
        );
        for (int i = 0; i < 10; i++) {
            WeatheringSimulator.step(state, splashWater, 5, true, true, true, true, true, true);
        }
        assertEquals(0, state.emberTicksRemaining());
        assertEquals(0.0f, state.ashEmberLevel(), 0.001f);
    }
}
