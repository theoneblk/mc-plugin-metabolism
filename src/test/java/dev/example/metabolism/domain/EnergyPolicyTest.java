package dev.example.metabolism.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EnergyPolicyTest {

    private static final EnergySettings SETTINGS = new EnergySettings(true, 100, 120, 90, 10,
            90, 10, 0.01, 60, 0.6, 0.5, 0.5, true, "weakness", List.of());

    @Test
    void aSkippedNightRestoresMoreToAWellFedPlayer() {
        assertEquals(60.0, EnergyPolicy.nightRecovery(SETTINGS, 1.0, 1.0), 1e-9);
        assertEquals(15.0, EnergyPolicy.nightRecovery(SETTINGS, 0.0, 0.0), 1e-9);
    }

    @Test
    void exertionCostsAddUpAndReplaceRecovery() {
        assertEquals(-90.0, EnergyPolicy.deltaFor(SETTINGS, false, false, true, false, 1, 1, 3600), 1e-9);
        assertEquals(-300.0, EnergyPolicy.deltaFor(SETTINGS, true, true, true, false, 1, 1, 3600), 1e-9);
        assertEquals(60.0, EnergyPolicy.deltaFor(SETTINGS, false, false, false, false, 1, 1, 3600), 1e-9);
        assertEquals(240.0, EnergyPolicy.deltaFor(SETTINGS, false, false, false, true, 1, 1, 3600), 1e-9);
    }
}
