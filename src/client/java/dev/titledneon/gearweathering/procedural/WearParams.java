package dev.titledneon.gearweathering.procedural;

import dev.titledneon.gearweathering.state.DurabilityStage;

/**
 * Immutable quantized key + parameters describing the desired procedural wear
 * and environmental weathering state for an item or armor piece.
 */
public record WearParams(
        DurabilityStage durabilityStage,
        float wearSeverity,
        float frostLevel,
        float bootSnowLevel,
        float wetnessLevel,
        float mudLevel,
        float ashEmberLevel,
        float pristineGlintStrength,
        boolean allowEdgeChipping,
        int emberPhaseStep,
        int rainPhaseStep,
        int glintPhaseStep
) {
    public static final int FROST_STEPS = 6;
    public static final int BOOT_SNOW_STEPS = 5;
    public static final int WETNESS_STEPS = 5;
    public static final int MUD_STEPS = 6;
    public static final int ASH_STEPS = 5;
    public static final int WEAR_STEPS = 6;
    public static final int EMBER_PHASES = 4;
    public static final int RAIN_PHASES = 6;
    /** 0 = resting between flashes; 1..6 = sweeping diagonal sunbeam across pristine metal. */
    public static final int GLINT_ACTIVE_PHASES = 6;

    public static WearParams quantized(
            DurabilityStage stage,
            float remainingDurabilityRatio,
            float frostLevel,
            float bootSnowLevel,
            float wetnessLevel,
            float mudLevel,
            float ashEmberLevel,
            float pristineGlintStrength,
            boolean allowEdgeChipping,
            int emberPhaseStep,
            int rainPhaseStep,
            int glintPhaseStep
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
        float qAsh = quantizeFloat(ashEmberLevel, ASH_STEPS);
        float qGlint = stage == DurabilityStage.PRISTINE ? quantizeFloat(pristineGlintStrength, 3) : 0.0f;

        int qEmberPhase = qAsh > 0.0f ? Math.floorMod(emberPhaseStep, EMBER_PHASES) : 0;
        int qRainPhase = qWet > 0.0f ? Math.floorMod(rainPhaseStep, RAIN_PHASES) : 0;
        int qGlintPhase = (qGlint > 0.0f && glintPhaseStep > 0)
                ? Math.min(GLINT_ACTIVE_PHASES, glintPhaseStep)
                : 0;

        // Only emit glint cache keys during active sweep frames so resting frames reuse the clean texture
        float effectiveGlint = qGlintPhase > 0 ? qGlint : 0.0f;

        return new WearParams(
                stage, qWear, qFrost, qBootSnow, qWet, qMud, qAsh,
                effectiveGlint, allowEdgeChipping,
                qEmberPhase, qRainPhase, qGlintPhase
        );
    }

    public boolean isIdentity() {
        return wearSeverity <= 0.0f
                && frostLevel <= 0.0f
                && bootSnowLevel <= 0.0f
                && wetnessLevel <= 0.0f
                && mudLevel <= 0.0f
                && ashEmberLevel <= 0.0f
                && pristineGlintStrength <= 0.0f;
    }

    public boolean needsEmissiveArmorPass() {
        return ashEmberLevel > 0.0f || (pristineGlintStrength > 0.0f && glintPhaseStep > 0);
    }

    private static float quantizeFloat(float value, int steps) {
        float c = ProceduralNoise.clamp01(value);
        if (c <= 0.04f) {
            return 0.0f;
        }
        return Math.round(c * steps) / (float) steps;
    }
}
