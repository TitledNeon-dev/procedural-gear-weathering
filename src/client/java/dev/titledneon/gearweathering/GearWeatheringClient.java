package dev.titledneon.gearweathering;

import dev.titledneon.gearweathering.config.GearWeatheringConfig;
import dev.titledneon.gearweathering.state.WeatheringTracker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client-only entrypoint for Procedural Gear Weathering («Шрамы и Стихии»).
 */
public final class GearWeatheringClient implements ClientModInitializer {
    public static final String MOD_ID = "gear_weathering";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static GearWeatheringConfig config = new GearWeatheringConfig();

    @Override
    public void onInitializeClient() {
        config = GearWeatheringConfig.loadOrCreate();

        ClientTickEvents.END_CLIENT_TICK.register(WeatheringTracker::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> WeatheringTracker.clear());

        LOGGER.info("Procedural Gear Weathering initialized (client-only).");
    }

    public static GearWeatheringConfig config() {
        return config;
    }
}
