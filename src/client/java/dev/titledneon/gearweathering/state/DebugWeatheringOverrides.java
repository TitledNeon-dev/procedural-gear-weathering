package dev.titledneon.gearweathering.state;

/**
 * Optional client-side debug/preview overrides controlled via {@code /gearweathering}
 * so players and testers can showcase frost, boot snow, rain wetness, mud, Nether embers, or sunlight glint on demand.
 */
public final class DebugWeatheringOverrides {
    private static Float frostOverride;
    private static Float bootSnowOverride;
    private static Float wetnessOverride;
    private static Float mudOverride;
    private static Float ashOverride;
    private static Float sunlightOverride;

    private DebugWeatheringOverrides() {
    }

    public static void setFrost(Float value) {
        frostOverride = clampNullable(value);
    }

    public static void setBootSnow(Float value) {
        bootSnowOverride = clampNullable(value);
    }

    public static void setWetness(Float value) {
        wetnessOverride = clampNullable(value);
    }

    public static void setMud(Float value) {
        mudOverride = clampNullable(value);
    }

    public static void setAsh(Float value) {
        ashOverride = clampNullable(value);
    }

    public static void setSunlight(Float value) {
        sunlightOverride = clampNullable(value);
    }

    public static void clearAll() {
        frostOverride = null;
        bootSnowOverride = null;
        wetnessOverride = null;
        mudOverride = null;
        ashOverride = null;
        sunlightOverride = null;
    }

    public static boolean hasAnyOverride() {
        return frostOverride != null
                || bootSnowOverride != null
                || wetnessOverride != null
                || mudOverride != null
                || ashOverride != null
                || sunlightOverride != null;
    }

    public static float effectiveFrost(GearWeatheringState state) {
        return frostOverride != null ? frostOverride : state.frostLevel();
    }

    public static float effectiveBootSnow(GearWeatheringState state) {
        return bootSnowOverride != null ? bootSnowOverride : state.bootSnowLevel();
    }

    public static float effectiveWetness(GearWeatheringState state) {
        return wetnessOverride != null ? wetnessOverride : state.wetnessLevel();
    }

    public static float effectiveMud(GearWeatheringState state) {
        return mudOverride != null ? mudOverride : state.mudLevel();
    }

    public static float effectiveAsh(GearWeatheringState state) {
        return ashOverride != null ? ashOverride : state.ashEmberLevel();
    }

    public static float effectiveSunlight(GearWeatheringState state) {
        return sunlightOverride != null ? sunlightOverride : state.sunlightExposure();
    }

    private static Float clampNullable(Float value) {
        if (value == null) {
            return null;
        }
        return Math.max(0.0f, Math.min(1.0f, value));
    }
}
