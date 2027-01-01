package dev.titledneon.gearweathering.sensor;

/**
 * Snapshot of environmental conditions sampled around a player directly from the client chunk.
 */
public record EnvironmentSample(
        boolean inSnowfall,
        boolean inColdBiome,
        boolean walkingOnSnow,
        boolean inPowderSnow,
        float heatSourceStrength,
        boolean inRain,
        boolean inThunderstorm,
        boolean nearbyLightning,
        boolean inWater,
        boolean inSwampOrMud,
        boolean inSandOrDust,
        boolean inRedSandZone,
        boolean movingOnGround,
        boolean inNether,
        boolean combatActive,
        boolean tookDamagePulse,
        boolean onFireOrNearLava,
        float sunlightExposure
) {
}
