package dev.titledneon.gearweathering;

import dev.titledneon.gearweathering.sensor.EnvironmentSample;
import dev.titledneon.gearweathering.sensor.WeatheringSimulator;
import dev.titledneon.gearweathering.state.GearWeatheringState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeatheringSimulatorTest {

    @Test
    void frostAccumulatesInBlizzardAndMeltsWithSteamNearCampfire() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample blizzard = new EnvironmentSample(
                true, true, false, 0.0f,
                false, false, false, true,
                false, false, false, 0.0f
        );

        for (int i = 0; i < 40; i++) {
            WeatheringSimulator.step(state, blizzard, 5, true, true, true);
        }
        assertTrue(state.frostLevel() > 0.7f, "Expected strong frost after 10s in blizzard, got " + state.frostLevel());

        EnvironmentSample campfire = new EnvironmentSample(
                false, true, false, 0.95f,
                false, false, false, false,
                false, false, false, 0.0f
        );
        WeatheringSimulator.step(state, campfire, 5, true, true, true);
        assertTrue(state.isFrostMeltingRapidly(), "Expected rapid melting steam flag near campfire");

        for (int i = 0; i < 20; i++) {
            WeatheringSimulator.step(state, campfire, 5, true, true, true);
        }
        assertEquals(0.0f, state.frostLevel(), 0.01f, "Frost should fully melt next to campfire");
    }

    @Test
    void mudBuildsInSwampAndWashesOffInRiver() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample swampRun = new EnvironmentSample(
                false, false, false, 0.0f,
                false, false, true, true,
                false, false, false, 0.5f
        );

        for (int i = 0; i < 24; i++) {
            WeatheringSimulator.step(state, swampRun, 5, true, true, true);
        }
        assertTrue(state.mudLevel() > 0.8f, "Expected knee-deep mud after running through swamp");

        EnvironmentSample river = new EnvironmentSample(
                false, false, false, 0.0f,
                false, true, false, true,
                false, false, false, 0.5f
        );
        WeatheringSimulator.step(state, river, 5, true, true, true);
        assertTrue(state.isMudWashingOff(), "Expected wash-off droplet trigger in river");

        for (int i = 0; i < 20; i++) {
            WeatheringSimulator.step(state, river, 5, true, true, true);
        }
        assertEquals(0.0f, state.mudLevel(), 0.01f, "River should wash mud clean");
    }

    @Test
    void netherCombatTriggersThirtySecondEmbersAndWaterQuenchesThem() {
        GearWeatheringState state = new GearWeatheringState();
        EnvironmentSample netherFight = new EnvironmentSample(
                false, false, false, 0.0f,
                false, false, false, true,
                true, true, false, 0.0f
        );

        WeatheringSimulator.step(state, netherFight, 5, true, true, true);
        assertEquals(GearWeatheringState.NETHER_EMBER_DURATION_TICKS, state.emberTicksRemaining());
        assertEquals(1.0f, state.ashEmberLevel(), 0.001f);

        // Step out into Overworld for 15 seconds (300 ticks = 60 steps of 5 ticks)
        EnvironmentSample calmOverworld = new EnvironmentSample(
                false, false, false, 0.0f,
                false, false, false, false,
                false, false, false, 0.8f
        );
        for (int i = 0; i < 60; i++) {
            WeatheringSimulator.step(state, calmOverworld, 5, true, true, true);
        }
        assertEquals(300, state.emberTicksRemaining());
        assertEquals(0.5f, state.ashEmberLevel(), 0.02f);

        // Jumping into water rapidly quenches the remaining embers
        EnvironmentSample splashWater = new EnvironmentSample(
                false, false, false, 0.0f,
                false, true, false, false,
                false, false, false, 0.8f
        );
        for (int i = 0; i < 10; i++) {
            WeatheringSimulator.step(state, splashWater, 5, true, true, true);
        }
        assertEquals(0, state.emberTicksRemaining());
        assertEquals(0.0f, state.ashEmberLevel(), 0.001f);
    }
}
