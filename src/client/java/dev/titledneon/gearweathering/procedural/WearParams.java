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
        float mudLevel,
        float ashEmberLevel,
        float pristineGlintStrength,
        boolean allowEdgeChipping,
        int emberPhaseStep
) {
    public static final int FROST_STEPS = 6;
    public static final int MUD_STEPS = 6;
    public static final int ASH_STEPS = 5;
    public static final int WEAR_STEPS = 6;
    public static final int EMBER_PHASES = 4;

    public static WearParams quantized(
            DurabilityStage stage,
            float remainingDurabilityRatio,
            float frostLevel,
            float mudLevel,
            float ashEmberLevel,
            float pristineGlintStrength,
            boolean allowEdgeChipping,
            int emberPhaseStep
    ) {
        float rawWear = 0.0f;
        if (stage == DurabilityStage.WORN) {
            // Map 50%..15% remaining durability -> 0.15..0.65 severity
            float t = ProceduralNoise.clamp01((DurabilityStage.WORN_THRESHOLD - remainingDurabilityRatio)
                    / (DurabilityStage.WORN_THRESHOLD - DurabilityStage.CRITICAL_THRESHOLD));
            rawWear = 0.15f + t * 0.50f;
        } else if (stage == DurabilityStage.CRITICAL) {
            // Map 15%..0% remaining durability -> 0.70..1.00 severity
            float t = ProceduralNoise.clamp01((DurabilityStage.CRITICAL_THRESHOLD - remainingDurabilityRatio)
                    / DurabilityStage.CRITICAL_THRESHOLD);
            rawWear = 0.70f + t * 0.30f;
        }

        float qWear = quantizeFloat(rawWear, WEAR_STEPS);
        float qFrost = quantizeFloat(frostLevel, FROST_STEPS);
        float qMud = quantizeFloat(mudLevel, MUD_STEPS);
        float qAsh = quantizeFloat(ashEmberLevel, ASH_STEPS);
        float qGlint = stage == DurabilityStage.PRISTINE ? quantizeFloat(pristineGlintStrength, 3) : 0.0f;
        int qPhase = qAsh > 0.0f ? Math.floorMod(emberPhaseStep, EMBER_PHASES) : 0;

        return new WearParams(stage, qWear, qFrost, qMud, qAsh, qGlint, allowEdgeChipping, qPhase);
    }

    public boolean isIdentity() {
        return wearSeverity <= 0.0f
                && frostLevel <= 0.0f
                && mudLevel <= 0.0f
                && ashEmberLevel <= 0.0f
                && pristineGlintStrength <= 0.0f;
    }

    private static float quantizeFloat(float value, int steps) {
        float c = ProceduralNoise.clamp01(value);
        if (c <= 0.02f) {
            return 0.0f;
        }
        return Math.round(c * steps) / (float) steps;
    }
}
