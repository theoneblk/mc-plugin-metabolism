package dev.example.metabolism.domain;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeficiencyPolicyTest {

    private static DeficiencySettings settings(boolean enabled) {
        return new DeficiencySettings(10.0, Map.of(NutrientCategory.PROTEIN, new CategoryDeficiencySettings(
                enabled, 0.2, 100.0, 100.0, "attack_damage", 0.2, 0.6, 1.0, 0.1)));
    }

    private static double change(DeficiencyState state, double balance, double elapsedSeconds) {
        return DeficiencyPolicy.evaluate(state, Map.of(NutrientCategory.PROTEIN, balance),
                settings(true), elapsedSeconds, true).get(NutrientCategory.PROTEIN);
    }

    @Test
    void anAdequateDietChangesNothing() {
        assertEquals(0.0, change(new DeficiencyState(), 0.4, 50.0), 1e-9);
    }

    @Test
    void theBonusGrowsWithBalanceAndIsCapped() {
        assertEquals(0.05, change(new DeficiencyState(), 0.8, 10.0), 1e-9);
        assertEquals(0.1, change(new DeficiencyState(), 5.0, 10.0), 1e-9);
    }

    @Test
    void thePenaltyRampsUpWithSustainedDeficiencyAndIsCapped() {
        DeficiencyState state = new DeficiencyState();
        assertEquals(-0.02, change(state, 0.0, 10.0), 1e-9);
        assertEquals(-0.1, change(state, 0.0, 40.0), 1e-9);
        assertEquals(-0.2, change(state, 0.0, 1000.0), 1e-9);
    }

    @Test
    void thereIsNoBonusUntilADeficiencyHasHealed() {
        DeficiencyState state = new DeficiencyState();
        change(state, 0.0, 100.0);
        assertEquals(-0.1, change(state, 1.0, 50.0), 1e-9);
        assertEquals(0.1, change(state, 1.0, 50.0), 1e-9);
    }

    @Test
    void aPlayerTooFullToEatGetsNoWorseButStillHeals() {
        DeficiencyState state = new DeficiencyState();
        change(state, 0.0, 50.0);
        assertEquals(-0.1, changeWhileFull(state, 0.0, 1000.0), 1e-9);
        assertEquals(-0.05, changeWhileFull(state, 0.4, 25.0), 1e-9);
    }

    /** Otherwise turning the nutrient back on later would punish a player who eats well. */
    @Test
    void turningANutrientOffForgetsItsDeficiency() {
        DeficiencyState state = new DeficiencyState();
        change(state, 0.0, 100.0);
        assertTrue(DeficiencyPolicy.evaluate(state, Map.of(NutrientCategory.PROTEIN, 0.0),
                settings(false), 10.0, true).isEmpty());
        assertEquals(0.0, change(state, 0.4, 0.0), 1e-9);
    }

    private static double changeWhileFull(DeficiencyState state, double balance, double elapsedSeconds) {
        return DeficiencyPolicy.evaluate(state, Map.of(NutrientCategory.PROTEIN, balance),
                settings(true), elapsedSeconds, false).get(NutrientCategory.PROTEIN);
    }

    @Test
    void disabledCategoryIsNeverReported() {
        assertTrue(DeficiencyPolicy.evaluate(new DeficiencyState(),
                Map.of(NutrientCategory.PROTEIN, 0.0), settings(false), 1000.0, true).isEmpty());
    }
}
