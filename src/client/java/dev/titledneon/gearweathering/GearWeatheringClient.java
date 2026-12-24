package dev.titledneon.gearweathering;

import dev.titledneon.gearweathering.command.GearWeatheringCommand;
import dev.titledneon.gearweathering.config.GearWeatheringConfig;
import dev.titledneon.gearweathering.render.ProceduralTextureManager;
import dev.titledneon.gearweathering.state.DebugWeatheringOverrides;
import dev.titledneon.gearweathering.state.WeatheringTracker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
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
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            WeatheringTracker.clear();
            DebugWeatheringOverrides.clearAll();
            ProceduralTextureManager.clearAll();
        });

        // Flush procedural masks & dynamic GPU textures whenever the player swaps/reloads resource packs (F3+T)
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloader(
                Identifier.fromNamespaceAndPath(MOD_ID, "procedural_cache_reload"),
                (ResourceManagerReloadListener) resourceManager -> ProceduralTextureManager.clearAll()
        );

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                GearWeatheringCommand.register(dispatcher));

        LOGGER.info("Procedural Gear Weathering initialized (client-only).");
    }

    public static GearWeatheringConfig config() {
        return config;
    }

    public static void reloadConfig() {
        config = GearWeatheringConfig.loadOrCreate();
    }
}
