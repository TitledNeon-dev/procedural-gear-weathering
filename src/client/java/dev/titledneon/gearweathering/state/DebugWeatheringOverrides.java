package dev.titledneon.gearweathering.state;

/**
 * Optional client-side debug/preview overrides controlled via {@code /gearweathering}
 * so players and testers can showcase every element on demand.
 */
public final class DebugWeatheringOverrides {
    private static Float frostOverride;
    private static Float bootSnowOverride;
    private static Float wetnessOverride;
    private static Float mudOverride;
    private static Float sandOverride;
    private static Boolean redSandOverride;
    private static Float ashOverride;
    private static Float stormOverride;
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

    public static void setSand(Float value, boolean redSand) {
        sandOverride = clampNullable(value);
        redSandOverride = value == null ? null : redSand;
    }

    public static void setAsh(Float value) {
        ashOverride = clampNullable(value);
    }

    public static void setStorm(Float value) {
        stormOverride = clampNullable(value);
    }

    public static void setSunlight(Float value) {
        sunlightOverride = clampNullable(value);
    }

    public static void clearAll() {
        frostOverride = null;
        bootSnowOverride = null;
        wetnessOverride = null;
        mudOverride = null;
        sandOverride = null;
        redSandOverride = null;
        ashOverride = null;
        stormOverride = null;
        sunlightOverride = null;
    }

    public static boolean hasAnyOverride() {
        return frostOverride != null
                || bootSnowOverride != null
                || wetnessOverride != null
                || mudOverride != null
                || sandOverride != null
                || ashOverride != null
                || stormOverride != null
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

    public static float effectiveSand(GearWeatheringState state) {
        return sandOverride != null ? sandOverride : state.sandLevel();
    }

    public static boolean effectiveRedSand(GearWeatheringState state) {
        return redSandOverride != null ? redSandOverride : state.redSandTone();
    }

    public static float effectiveAsh(GearWeatheringState state) {
        return ashOverride != null ? ashOverride : state.ashEmberLevel();
    }

    public static float effectiveStorm(GearWeatheringState state) {
        return stormOverride != null ? stormOverride : state.stormChargeLevel();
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
