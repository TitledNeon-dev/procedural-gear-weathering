package dev.titledneon.gearweathering.state;

import dev.titledneon.gearweathering.GearWeatheringClient;
import dev.titledneon.gearweathering.config.GearWeatheringConfig;
import dev.titledneon.gearweathering.effects.WeatheringParticleEffects;
import dev.titledneon.gearweathering.procedural.WearParams;
import dev.titledneon.gearweathering.sensor.EnvironmentSample;
import dev.titledneon.gearweathering.sensor.WeatheringSensor;
import dev.titledneon.gearweathering.sensor.WeatheringSimulator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks environmental weathering states for visible players in the loaded client world.
 */
public final class WeatheringTracker {
    private static final double MAX_TRACK_DISTANCE_SQ = 64.0 * 64.0;
    private static final long STALE_EVICTION_TICKS = 200L;

    private static final Map<UUID, GearWeatheringState> PLAYER_STATES = new ConcurrentHashMap<>();
    private static long tickCounter;

    private WeatheringTracker() {
    }

    public static void tick(Minecraft client) {
        GearWeatheringConfig config = GearWeatheringClient.config();
        if (!config.enabled) {
            return;
        }
        ClientLevel level = client.level;
        if (level == null) {
            if (!PLAYER_STATES.isEmpty()) {
                clear();
            }
            return;
        }
        if (client.isPaused()) {
            return;
        }

        tickCounter++;
        int interval = config.sensorUpdateIntervalTicks;
        if (tickCounter % interval != 0) {
            return;
        }

        AbstractClientPlayer localPlayer = client.player;
        for (AbstractClientPlayer player : level.players()) {
            boolean isLocal = localPlayer != null && player.getUUID().equals(localPlayer.getUUID());
            if (!isLocal && localPlayer != null && player.distanceToSqr(localPlayer) > MAX_TRACK_DISTANCE_SQ) {
                continue;
            }

            GearWeatheringState state = getOrCreate(player.getUUID());
            EnvironmentSample sample = WeatheringSensor.sample(level, player, state);
            WeatheringSimulator.step(
                    state,
                    sample,
                    interval,
                    config.enableFrost,
                    config.enableRainWetness,
                    config.enableMud,
                    config.enableNetherAsh
            );
            state.markUpdated(tickCounter);
            WeatheringParticleEffects.tickPlayerParticles(level, player, state, isLocal);
        }

        // Periodically prune players who left the loaded client area
        if (tickCounter % 100L == 0L) {
            long cutoff = tickCounter - STALE_EVICTION_TICKS;
            PLAYER_STATES.entrySet().removeIf(entry -> entry.getValue().lastUpdatedTick() < cutoff);
        }
    }

    public static GearWeatheringState getOrCreate(UUID playerId) {
        return PLAYER_STATES.computeIfAbsent(playerId, id -> new GearWeatheringState());
    }

    public static GearWeatheringState getIfPresent(UUID playerId) {
        return PLAYER_STATES.get(playerId);
    }

    public static long currentTick() {
        return tickCounter;
    }

    /** Gentle 2-Hz smoldering ember flicker quantized into 4 cache-friendly phases. */
    public static int emberAnimationPhase() {
        return (int) ((tickCounter / 10L) % WearParams.EMBER_PHASES);
    }

    /** Smooth ~3.3-Hz downward sliding rain streaks across wet armor & weapons. */
    public static int rainAnimationPhase() {
        return (int) ((tickCounter / 6L) % WearParams.RAIN_PHASES);
    }

    /**
     * Periodic sunlit metallic shimmer on 100% pristine gear:
     * returns 1..6 during the 1.2s diagonal sweep, then 0 for a 1.8s natural pause.
     */
    public static int glintAnimationPhase() {
        int cycleStep = (int) ((tickCounter / 4L) % 15L);
        if (cycleStep < WearParams.GLINT_ACTIVE_PHASES) {
            return cycleStep + 1;
        }
        return 0;
    }

    public static void clear() {
        PLAYER_STATES.clear();
        tickCounter = 0L;
    }
}
