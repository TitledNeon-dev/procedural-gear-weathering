package dev.titledneon.gearweathering.state;

/**
 * Physical durability wear stages replacing the reliance on HUD durability bars.
 */
public enum DurabilityStage {
    /** 100% durability: pristine metal with subtle sunlit specular glint. */
    PRISTINE,
    /** 50%..99% durability: clean baseline appearance. */
    CLEAN,
    /** 15%..49% durability: visible scratches and micro-notches along the blade/head. */
    WORN,
    /** <15% durability: deep cracks, procedurally chipped pixel edges, and impact sparks. */
    CRITICAL;

    public static final float WORN_THRESHOLD = 0.50f;
    public static final float CRITICAL_THRESHOLD = 0.15f;

    public static DurabilityStage fromDamage(int damage, int maxDamage) {
        if (maxDamage <= 0 || damage <= 0) {
            return PRISTINE;
        }

        float remainingRatio = Math.max(0.0f, (float) (maxDamage - damage) / (float) maxDamage);
        if (remainingRatio < CRITICAL_THRESHOLD) {
            return CRITICAL;
        }
        if (remainingRatio < WORN_THRESHOLD) {
            return WORN;
        }
        return CLEAN;
    }
}
