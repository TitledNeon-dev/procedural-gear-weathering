package dev.titledneon.gearweathering.state;

import dev.titledneon.gearweathering.GearWeatheringClient;
import net.minecraft.client.Minecraft;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks environmental weathering states for visible players in the loaded client world.
 */
public final class WeatheringTracker {
    private static final Map<UUID, GearWeatheringState> PLAYER_STATES = new ConcurrentHashMap<>();
    private static long tickCounter;

    private WeatheringTracker() {
    }

    public static void tick(Minecraft client) {
        if (!GearWeatheringClient.config().enabled) {
            return;
        }
        if (client.level == null) {
            if (!PLAYER_STATES.isEmpty()) {
                clear();
            }
            return;
        }
        if (client.isPaused()) {
            return;
        }

        tickCounter++;
        int interval = GearWeatheringClient.config().sensorUpdateIntervalTicks;
        if (tickCounter % interval != 0) {
            return;
        }

        // Milestone 1: poll biome, weather, mud/water blocks, heat sources, and Nether combat per loaded player.
    }

    public static GearWeatheringState getOrCreate(UUID playerId) {
        return PLAYER_STATES.computeIfAbsent(playerId, id -> new GearWeatheringState());
    }

    public static void clear() {
        PLAYER_STATES.clear();
        tickCounter = 0L;
    }
}
