package dev.titledneon.gearweathering.state;

/**
 * Per-player real-time environmental weathering state inferred purely from client chunk data.
 */
public final class GearWeatheringState {
    /** 30 seconds at 20 ticks/sec for Nether combat smoldering embers. */
    public static final int NETHER_EMBER_DURATION_TICKS = 600;

    private float frostLevel;
    private float bootSnowLevel;
    private float mudLevel;
    private float ashEmberLevel;
    private float wetnessLevel;
    private float sunlightExposure;

    private float lastFrostDelta;
    private float lastBootSnowDelta;
    private float lastMudDelta;
    private float lastWetnessDelta;

    private int emberTicksRemaining;
    private int lastHurtTime;
    private boolean lastSwinging;
    private long lastUpdatedTick;

    public float frostLevel() {
        return frostLevel;
    }

    public void setFrostLevel(float value) {
        float clamped = clamp01(value);
        this.lastFrostDelta = clamped - this.frostLevel;
        this.frostLevel = clamped;
    }

    public float lastFrostDelta() {
        return lastFrostDelta;
    }

    public float bootSnowLevel() {
        return bootSnowLevel;
    }

    public void setBootSnowLevel(float value) {
        float clamped = clamp01(value);
        this.lastBootSnowDelta = clamped - this.bootSnowLevel;
        this.bootSnowLevel = clamped;
    }

    public float lastBootSnowDelta() {
        return lastBootSnowDelta;
    }

    /** Returns true when frost or boot snow is actively melting near a heat source (triggers steam). */
    public boolean isFrostMeltingRapidly() {
        boolean frostMelting = frostLevel > 0.02f && lastFrostDelta < -0.015f;
        boolean bootSnowMelting = bootSnowLevel > 0.02f && lastBootSnowDelta < -0.018f;
        return frostMelting || bootSnowMelting;
    }

    public float mudLevel() {
        return mudLevel;
    }

    public void setMudLevel(float value) {
        float clamped = clamp01(value);
        this.lastMudDelta = clamped - this.mudLevel;
        this.mudLevel = clamped;
    }

    public float lastMudDelta() {
        return lastMudDelta;
    }

    /** Returns true when mud is actively washing off in water or heavy rain. */
    public boolean isMudWashingOff() {
        return mudLevel > 0.02f && lastMudDelta < -0.015f;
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
        float clamped = clamp01(value);
        this.lastWetnessDelta = clamped - this.wetnessLevel;
        this.wetnessLevel = clamped;
    }

    public float lastWetnessDelta() {
        return lastWetnessDelta;
    }

    /** Returns true when wet gear is steaming dry near fire/campfire/furnace. */
    public boolean isDryingRapidly() {
        return wetnessLevel > 0.08f && lastWetnessDelta < -0.025f;
    }

    public float sunlightExposure() {
        return sunlightExposure;
    }

    public void setSunlightExposure(float value) {
        this.sunlightExposure = clamp01(value);
    }

    public int emberTicksRemaining() {
        return emberTicksRemaining;
    }

    public void triggerNetherEmbers() {
        this.emberTicksRemaining = NETHER_EMBER_DURATION_TICKS;
        this.ashEmberLevel = 1.0f;
    }

    public void boostNetherEmbers(int ticks) {
        this.emberTicksRemaining = Math.min(NETHER_EMBER_DURATION_TICKS, Math.max(this.emberTicksRemaining, ticks));
        this.ashEmberLevel = Math.max(this.ashEmberLevel, (float) this.emberTicksRemaining / (float) NETHER_EMBER_DURATION_TICKS);
    }

    public void decayEmbers(int elapsedTicks) {
        if (emberTicksRemaining <= 0) {
            ashEmberLevel = 0.0f;
            return;
        }
        emberTicksRemaining = Math.max(0, emberTicksRemaining - Math.max(0, elapsedTicks));
        ashEmberLevel = (float) emberTicksRemaining / (float) NETHER_EMBER_DURATION_TICKS;
    }

    public boolean detectCombatPulse(int currentHurtTime, boolean currentlySwinging) {
        boolean tookHit = currentHurtTime > lastHurtTime && currentHurtTime > 0;
        boolean startedSwing = currentlySwinging && !lastSwinging;
        this.lastHurtTime = currentHurtTime;
        this.lastSwinging = currentlySwinging;
        return tookHit || startedSwing;
    }

    public long lastUpdatedTick() {
        return lastUpdatedTick;
    }

    public void markUpdated(long clientTick) {
        this.lastUpdatedTick = clientTick;
    }

    public boolean hasActiveWeathering() {
        return frostLevel > 0.01f || bootSnowLevel > 0.01f || wetnessLevel > 0.01f || mudLevel > 0.01f || ashEmberLevel > 0.01f;
    }

    private static float clamp01(float value) {
        if (value <= 0.0f) {
            return 0.0f;
        }
        return Math.min(value, 1.0f);
    }
}
