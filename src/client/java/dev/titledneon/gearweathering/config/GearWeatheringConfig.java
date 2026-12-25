package dev.titledneon.gearweathering.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.titledneon.gearweathering.GearWeatheringClient;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Persistent client configuration stored in {@code config/gear_weathering.json}.
 */
public final class GearWeatheringConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = GearWeatheringClient.MOD_ID + ".json";

    public boolean enabled = true;

    // Environmental weathering toggles
    public boolean enableFrost = true;
    public boolean enableRainWetness = true;
    public boolean enableMud = true;
    public boolean enableNetherAsh = true;
    public boolean enableWeatheringParticles = true;

    // Physical durability wear toggles
    public boolean enablePhysicalWear = true;
    public boolean enablePristineGlint = true;
    public boolean enableCriticalSparks = true;
    public boolean enableAnvilRepairSparks = true;

    // Performance tuning
    public int sensorUpdateIntervalTicks = 5;
    public int maxOverlayCacheEntries = 384;

    public static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
    }

    public static GearWeatheringConfig loadOrCreate() {
        Path path = configPath();
        if (Files.exists(path)) {
            try {
                String json = Files.readString(path);
                GearWeatheringConfig parsed = GSON.fromJson(json, GearWeatheringConfig.class);
                if (parsed != null) {
                    parsed.sanitize();
                    return parsed;
                }
            } catch (IOException | JsonParseException e) {
                GearWeatheringClient.LOGGER.warn("Failed to read {}, falling back to defaults.", path, e);
            }
        }

        GearWeatheringConfig defaults = new GearWeatheringConfig();
        defaults.save();
        return defaults;
    }

    public void save() {
        sanitize();
        Path path = configPath();
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(this));
        } catch (IOException e) {
            GearWeatheringClient.LOGGER.warn("Failed to save config to {}", path, e);
        }
    }

    private void sanitize() {
        if (sensorUpdateIntervalTicks < 1) {
            sensorUpdateIntervalTicks = 1;
        } else if (sensorUpdateIntervalTicks > 40) {
            sensorUpdateIntervalTicks = 40;
        }

        if (maxOverlayCacheEntries < 32) {
            maxOverlayCacheEntries = 32;
        } else if (maxOverlayCacheEntries > 2048) {
            maxOverlayCacheEntries = 2048;
        }
    }
}
