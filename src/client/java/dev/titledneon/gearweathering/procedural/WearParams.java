package dev.titledneon.gearweathering.procedural;

import dev.titledneon.gearweathering.state.DurabilityStage;

/**
 * Immutable quantized key + parameters describing the CPU-cached crisp pixel-art
 * wear and weathering state for an item or armor piece.
 *
 * <p>Smooth 60-240 FPS animations (sunlit metallic shimmer, flowing rain beads, and thunderstorm static)
 * run on the GPU via {@code WeatheringRenderTypes}, keeping this cache compact and fast.
 */
public record WearParams(
        DurabilityStage durabilityStage,
        float wearSeverity,
        float frostLevel,
        float bootSnowLevel,
        float wetnessLevel,
        float mudLevel,
        float sandLevel,
        boolean redSandTone,
        float ashEmberLevel,
        boolean allowEdgeChipping,
        int emberPhaseStep
) {
    public static final int FROST_STEPS = 6;
    public static final int BOOT_SNOW_STEPS = 5;
    public static final int WETNESS_STEPS = 4;
    public static final int MUD_STEPS = 6;
    public static final int SAND_STEPS = 5;
    public static final int ASH_STEPS = 5;
    public static final int WEAR_STEPS = 6;
    public static final int EMBER_PHASES = 4;

    public static WearParams quantized(
            DurabilityStage stage,
            float remainingDurabilityRatio,
            float frostLevel,
            float bootSnowLevel,
            float wetnessLevel,
            float mudLevel,
            float ashEmberLevel,
            boolean allowEdgeChipping,
            int emberPhaseStep
    ) {
        return quantized(
                stage, remainingDurabilityRatio, frostLevel, bootSnowLevel,
                wetnessLevel, mudLevel, 0.0f, false, ashEmberLevel, allowEdgeChipping, emberPhaseStep
        );
    }

    public static WearParams quantized(
            DurabilityStage stage,
            float remainingDurabilityRatio,
            float frostLevel,
            float bootSnowLevel,
            float wetnessLevel,
            float mudLevel,
            float sandLevel,
            boolean redSandTone,
            float ashEmberLevel,
            boolean allowEdgeChipping,
            int emberPhaseStep
    ) {
        float rawWear = 0.0f;
        if (stage == DurabilityStage.WORN) {
            float t = ProceduralNoise.clamp01((DurabilityStage.WORN_THRESHOLD - remainingDurabilityRatio)
                    / (DurabilityStage.WORN_THRESHOLD - DurabilityStage.CRITICAL_THRESHOLD));
            rawWear = 0.15f + t * 0.50f;
        } else if (stage == DurabilityStage.CRITICAL) {
            float t = ProceduralNoise.clamp01((DurabilityStage.CRITICAL_THRESHOLD - remainingDurabilityRatio)
                    / DurabilityStage.CRITICAL_THRESHOLD);
            rawWear = 0.70f + t * 0.30f;
        }

        float qWear = quantizeFloat(rawWear, WEAR_STEPS);
        float qFrost = quantizeFloat(frostLevel, FROST_STEPS);
        float qBootSnow = quantizeFloat(bootSnowLevel, BOOT_SNOW_STEPS);
        float qWet = quantizeFloat(wetnessLevel, WETNESS_STEPS);
        float qMud = quantizeFloat(mudLevel, MUD_STEPS);
        float qSand = quantizeFloat(sandLevel, SAND_STEPS);
        boolean qRedSand = qSand > 0.0f && redSandTone;
        float qAsh = quantizeFloat(ashEmberLevel, ASH_STEPS);
        int qEmberPhase = qAsh > 0.0f ? Math.floorMod(emberPhaseStep, EMBER_PHASES) : 0;

        return new WearParams(
                stage, qWear, qFrost, qBootSnow, qWet, qMud, qSand, qRedSand, qAsh,
                allowEdgeChipping, qEmberPhase
        );
    }

    public boolean isIdentity() {
        return wearSeverity <= 0.0f
                && frostLevel <= 0.0f
                && bootSnowLevel <= 0.0f
                && wetnessLevel <= 0.0f
                && mudLevel <= 0.0f
                && sandLevel <= 0.0f
                && ashEmberLevel <= 0.0f;
    }

    private static float quantizeFloat(float value, int steps) {
        float c = ProceduralNoise.clamp01(value);
        if (c <= 0.04f) {
            return 0.0f;
        }
        return Math.round(c * steps) / (float) steps;
    }
}
