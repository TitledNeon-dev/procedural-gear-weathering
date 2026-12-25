package dev.titledneon.gearweathering;

import dev.titledneon.gearweathering.sensor.EnvironmentSample;
import dev.titledneon.gearweathering.sensor.WeatheringSimulator;
import dev.titledneon.gearweathering.state.GearWeatheringState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatheringSimulatorTest {

    @Test
    void clearSnowyBiomeCoatsOnlyBootsGraduallyAndDoesNotFrostShoulders() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample clearSnowWalk = new EnvironmentSample(
                false, true, true, false, 0.0f,
                false, false, false, true,
                false, false, false, 0.7f
        );

        // 10 seconds walking on snow in clear weather (40 steps * 5 ticks = 200 ticks)
        for (int i = 0; i < 40; i++) {
            WeatheringSimulator.step(state, clearSnowWalk, 5, true, true, true, true);
        }

        assertEquals(0.0f, state.frostLevel(), 0.001f, "Clear snowy biome must NOT frost helmet/shoulders");
        assertTrue(state.bootSnowLevel() > 0.35f && state.bootSnowLevel() < 0.65f,
                "Boot snow should accumulate gradually over ~22s, got " + state.bootSnowLevel());
    }

    @Test
    void blizzardAccumulatesFrostGraduallyAndCampfireMeltsWithSteam() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample blizzard = new EnvironmentSample(
                true, true, true, false, 0.0f,
                false, false, false, true,
                false, false, false, 0.0f
        );

        // After 10 seconds in blizzard, frost should be gradual (~25-30%), NOT maxed out
        for (int i = 0; i < 40; i++) {
            WeatheringSimulator.step(state, blizzard, 5, true, true, true, true);
        }
        assertTrue(state.frostLevel() > 0.18f && state.frostLevel() < 0.40f,
                "Blizzard frost should ramp up gradually, got " + state.frostLevel());

        // After 40 seconds total in blizzard, frost reaches high coverage
        for (int i = 0; i < 120; i++) {
            WeatheringSimulator.step(state, blizzard, 5, true, true, true, true);
        }
        assertTrue(state.frostLevel() > 0.85f, "Expected strong frost after 40s in blizzard, got " + state.frostLevel());

        EnvironmentSample campfire = new EnvironmentSample(
                false, true, false, false, 0.95f,
                false, false, false, false,
                false, false, false, 0.0f
        );
        WeatheringSimulator.step(state, campfire, 5, true, true, true, true);
        assertTrue(state.isFrostMeltingRapidly(), "Expected rapid melting steam flag near campfire");

        for (int i = 0; i < 20; i++) {
            WeatheringSimulator.step(state, campfire, 5, true, true, true, true);
        }
        assertEquals(0.0f, state.frostLevel(), 0.01f, "Frost should melt completely next to campfire");
        assertEquals(0.0f, state.bootSnowLevel(), 0.01f, "Boot snow should also melt next to campfire");
    }

    @Test
    void rainWetsGearSmoothlyAndCampfireDriesWithSteam() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample rain = new EnvironmentSample(
                false, false, false, false, 0.0f,
                true, false, false, true,
                false, false, false, 0.1f
        );

        for (int i = 0; i < 60; i++) { // 15 seconds in rain
            WeatheringSimulator.step(state, rain, 5, true, true, true, true);
        }
        assertTrue(state.wetnessLevel() > 0.80f, "Expected soaked gear after 15s in rain, got " + state.wetnessLevel());

        EnvironmentSample indoorCampfire = new EnvironmentSample(
                false, false, false, false, 0.90f,
                false, false, false, false,
                false, false, false, 0.0f
        );
        WeatheringSimulator.step(state, indoorCampfire, 5, true, true, true, true);
        assertTrue(state.isDryingRapidly(), "Expected rapid drying steam near campfire");
    }

    @Test
    void mudBuildsInSwampAndWashesOffInRiver() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample swampRun = new EnvironmentSample(
                false, false, false, false, 0.0f,
                false, false, true, true,
                false, false, false, 0.5f
        );

        for (int i = 0; i < 40; i++) { // 10 seconds running in swamp
            WeatheringSimulator.step(state, swampRun, 5, true, true, true, true);
        }
        assertTrue(state.mudLevel() > 0.8f, "Expected muddy boots after running through swamp");

        EnvironmentSample river = new EnvironmentSample(
                false, false, false, false, 0.0f,
                false, true, false, true,
                false, false, false, 0.5f
        );
        WeatheringSimulator.step(state, river, 5, true, true, true, true);
        assertTrue(state.isMudWashingOff(), "Expected wash-off droplet trigger in river");

        for (int i = 0; i < 20; i++) {
            WeatheringSimulator.step(state, river, 5, true, true, true, true);
        }
        assertEquals(0.0f, state.mudLevel(), 0.01f, "River should wash mud clean");
    }

    @Test
    void netherCombatTriggersThirtySecondEmbersAndWaterQuenchesThem() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample netherFight = new EnvironmentSample(
                false, false, false, false, 0.0f,
                false, false, false, true,
                true, true, false, 0.0f
        );

        WeatheringSimulator.step(state, netherFight, 5, true, true, true, true);
        assertEquals(GearWeatheringState.NETHER_EMBER_DURATION_TICKS, state.emberTicksRemaining());
        assertEquals(1.0f, state.ashEmberLevel(), 0.001f);

        EnvironmentSample calmOverworld = new EnvironmentSample(
                false, false, false, false, 0.0f,
                false, false, false, false,
                false, false, false, 0.8f
        );
        for (int i = 0; i < 60; i++) {
            WeatheringSimulator.step(state, calmOverworld, 5, true, true, true, true);
        }
        assertEquals(300, state.emberTicksRemaining());
        assertEquals(0.5f, state.ashEmberLevel(), 0.02f);

        EnvironmentSample splashWater = new EnvironmentSample(
                false, false, false, false, 0.0f,
                false, true, false, false,
                false, false, false, 0.8f
        );
        for (int i = 0; i < 10; i++) {
            WeatheringSimulator.step(state, splashWater, 5, true, true, true, true);
        }
        assertEquals(0, state.emberTicksRemaining());
        assertEquals(0.0f, state.ashEmberLevel(), 0.001f);
    }
}
