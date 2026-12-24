package dev.titledneon.gearweathering.state;

/**
 * Per-player real-time environmental weathering state inferred purely from client chunk data.
 */
public final class GearWeatheringState {
    /** 30 seconds at 20 ticks/sec for Nether combat smoldering embers. */
    public static final int NETHER_EMBER_DURATION_TICKS = 600;

    private float frostLevel;
    private float mudLevel;
    private float ashEmberLevel;
    private float wetnessLevel;
    private int emberTicksRemaining;
    private long lastUpdatedTick;

    public float frostLevel() {
        return frostLevel;
    }

    public void setFrostLevel(float value) {
        this.frostLevel = clamp01(value);
    }

    public float mudLevel() {
        return mudLevel;
    }

    public void setMudLevel(float value) {
        this.mudLevel = clamp01(value);
    }

    public float ashEmberLevel() {
        return ashEmberLevel;
    }

    public void setAshEmberLevel(float value) {
        this.ashEmberLevel = clamp01(value);
    }

    public float wetnessLevel() {
        return wetnessLevel;
    }

    public void setWetnessLevel(float value) {
        this.wetnessLevel = clamp01(value);
    }

    public int emberTicksRemaining() {
        return emberTicksRemaining;
    }

    public void triggerNetherEmbers() {
        this.emberTicksRemaining = NETHER_EMBER_DURATION_TICKS;
        this.ashEmberLevel = 1.0f;
    }

    public void decayEmbers(int elapsedTicks) {
        if (emberTicksRemaining <= 0) {
            return;
        }
        emberTicksRemaining = Math.max(0, emberTicksRemaining - Math.max(0, elapsedTicks));
        ashEmberLevel = (float) emberTicksRemaining / (float) NETHER_EMBER_DURATION_TICKS;
    }

    public long lastUpdatedTick() {
        return lastUpdatedTick;
    }

    public void markUpdated(long clientTick) {
        this.lastUpdatedTick = clientTick;
    }

    /**
     * Quantizes a continuous [0..1] weathering level into discrete cache steps
     * so procedural overlays are regenerated only when visually meaningful.
     */
    public static int quantize(float level, int steps) {
        if (steps <= 1 || level <= 0.0f) {
            return 0;
        }
        return Math.min(steps, Math.round(clamp01(level) * steps));
    }

    private static float clamp01(float value) {
        if (value <= 0.0f) {
            return 0.0f;
        }
        return Math.min(value, 1.0f);
    }
}
