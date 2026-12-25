package dev.example.metabolism.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DietaryBalanceTest {

    private static final NutritionProfile BREAD =
            new NutritionProfile(0.1, 0.6, 0.05, 0.05, 0.05);

    @Test
    void applyingAMealAddsItsProfile() {
        DietaryBalance balance = new DietaryBalance(0.0, 0L);
        balance.applyMeal(BREAD, 1.0, 1.2, 0L);
        assertEquals(0.6, balance.snapshot().get(NutrientCategory.CARBOHYDRATES), 1e-9);
    }

    @Test
    void multiplierScalesTheProfile() {
        DietaryBalance balance = new DietaryBalance(0.0, 0L);
        balance.applyMeal(BREAD, 0.5, 1.2, 0L);
        assertEquals(0.3, balance.snapshot().get(NutrientCategory.CARBOHYDRATES), 1e-9);
    }

    @Test
    void balanceHalvesAfterOneHalfLifeOfPlay() {
        DietaryBalance balance = new DietaryBalance(0.6, 0L);
        for (int i = 0; i < 360; i++) {
            balance.decay(1.0, 10.0, 0L);
        }
        assertEquals(0.3, balance.snapshot().get(NutrientCategory.CARBOHYDRATES), 1e-9);
    }

    @Test
    void timeAwayDoesNotDecayTheBalance() {
        DietaryBalance balance = new DietaryBalance(0.6, 0L);
        balance.applyMeal(NutritionProfile.ZERO, 1.0, 1.2, 48L * 3_600_000L);
        assertEquals(0.6, balance.snapshot().get(NutrientCategory.PROTEIN), 1e-9);
    }

    @Test
    void feastingStopsAtTheMaximum() {
        DietaryBalance balance = new DietaryBalance(0.0, 0L);
        for (int i = 0; i < 10; i++) {
            balance.applyMeal(BREAD, 1.0, 1.2, 0L);
        }
        assertEquals(1.2, balance.snapshot().get(NutrientCategory.CARBOHYDRATES), 1e-9);
        assertEquals(0.5, balance.snapshot().get(NutrientCategory.FATS), 1e-9);
    }
}
