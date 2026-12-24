package dev.titledneon.gearweathering;

import dev.titledneon.gearweathering.state.DurabilityStage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DurabilityStageTest {

    @Test
    void mapsDurabilityPercentagesToExpectedStages() {
        // 100% -> PRISTINE
        assertEquals(DurabilityStage.PRISTINE, DurabilityStage.fromDamage(0, 1000));
        // 99% and 50% -> CLEAN
        assertEquals(DurabilityStage.CLEAN, DurabilityStage.fromDamage(1, 1000));
        assertEquals(DurabilityStage.CLEAN, DurabilityStage.fromDamage(500, 1000));
        // 49% and 15% -> WORN
        assertEquals(DurabilityStage.WORN, DurabilityStage.fromDamage(501, 1000));
        assertEquals(DurabilityStage.WORN, DurabilityStage.fromDamage(850, 1000));
        // 14.9% and 0% -> CRITICAL
        assertEquals(DurabilityStage.CRITICAL, DurabilityStage.fromDamage(851, 1000));
        assertEquals(DurabilityStage.CRITICAL, DurabilityStage.fromDamage(1000, 1000));
    }

    @Test
    void handlesNonDamageableOrOverDamagedItemsSafely() {
        assertEquals(DurabilityStage.PRISTINE, DurabilityStage.fromDamage(0, 0));
        assertEquals(DurabilityStage.CRITICAL, DurabilityStage.fromDamage(1500, 1000));
    }
}
