package dev.example.metabolism.service;

import dev.example.metabolism.domain.DeficiencySettings;
import dev.example.metabolism.domain.DisplaySettings;
import dev.example.metabolism.domain.EnergySettings;
import dev.example.metabolism.domain.HydrationSettings;
import dev.example.metabolism.domain.MetabolismSettings;
import dev.example.metabolism.domain.NutrientCategory;
import dev.example.metabolism.domain.NutritionProfile;
import dev.example.metabolism.domain.NutritionRegistry;
import dev.example.metabolism.domain.PlayerState;
import dev.example.metabolism.domain.PreservationSettings;
import dev.example.metabolism.domain.RegenerationSettings;
import dev.example.metabolism.domain.RespawnSettings;
import dev.example.metabolism.domain.SpoilageSettings;
import dev.example.metabolism.domain.VarietySettings;
import dev.example.metabolism.domain.WaterDrinkSettings;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MetabolismTrackerTest {

    private static MetabolismSettings settings(NutritionRegistry registry, VarietySettings variety) {
        return new MetabolismSettings(registry, 12.0, 0.0, 10.0, variety,
                new DeficiencySettings(10.0, Map.of()),
                new HydrationSettings(false, 100, 10.0, 0, 1, 1, 10, 0, Map.of(), false, "slowness", List.of(),
                        WaterDrinkSettings.NONE),
                new EnergySettings(false, 100, 10.0, 0, 0, 10, 0, 10, 0, 0, 1, 0, 0, 0, false, "weakness", List.of()),
                new RegenerationSettings(false, 1, 1, 0, Map.of()),
                new SpoilageSettings(false, Map.of(), List.of(), true, PreservationSettings.NONE),
                new DisplaySettings(false, 2.0, 0.25, false),
                new RespawnSettings(0.6, 0.5));
    }

    @Test
    void recordMealUsesRegistryLookupAndFallsBackToDefault() {
        NutritionProfile bread = new NutritionProfile(0.1, 0.6, 0.05, 0.05, 0.05);
        NutritionProfile fallback = new NutritionProfile(0.02, 0.02, 0.02, 0.02, 0.02);
        NutritionRegistry registry = new NutritionRegistry(Map.of("BREAD", bread), fallback);
        MetabolismTracker tracker = new MetabolismTracker(settings(registry, new VarietySettings(0, 1.0, 1.0, 1.0)));

        UUID player = UUID.randomUUID();
        tracker.recordMeal(player, "BREAD", 1.0, 0L);
        tracker.recordMeal(player, "UNKNOWN_ITEM", 1.0, 0L);

        Map<NutrientCategory, Double> balance = tracker.inspectBalance(player);
        assertEquals(0.62, balance.get(NutrientCategory.CARBOHYDRATES), 1e-9);
    }

    @Test
    void inspectingAnUntrackedPlayerReturnsAllZeroes() {
        NutritionRegistry registry = new NutritionRegistry(Map.of(), NutritionProfile.ZERO);
        MetabolismTracker tracker = new MetabolismTracker(settings(registry, new VarietySettings(0, 1.0, 1.0, 1.0)));

        Map<NutrientCategory, Double> balance = tracker.inspectBalance(UUID.randomUUID());
        for (NutrientCategory category : NutrientCategory.values()) {
            assertEquals(0.0, balance.get(category));
        }
    }

    @Test
    void snapshotIsUnaffectedByLaterChanges() {
        NutritionRegistry registry = new NutritionRegistry(Map.of(), new NutritionProfile(1, 1, 1, 1, 1));
        MetabolismTracker tracker = new MetabolismTracker(settings(registry, new VarietySettings(5, 1.0, 1.0, 1.0)));
        UUID player = UUID.randomUUID();
        tracker.recordMeal(player, "BREAD", 1.0, 0L);

        PlayerState saved = tracker.takeUnsaved().get(player);
        tracker.recordMeal(player, "APPLE", 1.0, 0L);
        PlayerState live = tracker.stateFor(player, 0L);
        live.hydration().deplete(50, 100, 0L);
        live.energy().adjust(-50, 100, 0L);
        live.deficiency().advance(NutrientCategory.PROTEIN, true, 10, 10, 10);

        assertEquals(1.0, saved.balance().snapshot().get(NutrientCategory.PROTEIN), 1e-9);
        assertEquals(List.of("BREAD"), saved.recentFood().snapshot());
        assertEquals(100, saved.hydration().value(), 1e-9);
        assertEquals(100, saved.energy().value(), 1e-9);
        assertEquals(0, saved.deficiency().severityOf(NutrientCategory.PROTEIN), 1e-9);
    }

    @Test
    void drinkingWaterDoesNotResetTheRepeatPenalty() {
        NutritionRegistry registry = new NutritionRegistry(
                Map.of("POTION", NutritionProfile.ZERO), new NutritionProfile(1, 1, 1, 1, 1));
        MetabolismTracker tracker = new MetabolismTracker(settings(registry, new VarietySettings(1, 0.5, 1.0, 1.0)));
        UUID player = UUID.randomUUID();
        tracker.recordMeal(player, "BREAD", 1.0, 0L);
        tracker.recordMeal(player, "POTION", 1.0, 0L);
        assertEquals(List.of("BREAD"), tracker.stateFor(player, 0L).recentFood().snapshot());
    }

    @Test
    void repeatedFoodFillsLessHungerDownToTheMinimum() {
        NutritionRegistry registry = new NutritionRegistry(Map.of(), new NutritionProfile(1, 1, 1, 1, 1));
        MetabolismTracker tracker =
                new MetabolismTracker(settings(registry, new VarietySettings(5, 0.5, 0.9, 0.85)));
        UUID player = UUID.randomUUID();
        assertEquals(1.0, tracker.hungerMultiplier(player, "BREAD"), 1e-9);
        tracker.recordMeal(player, "BREAD", 1.0, 0L);
        assertEquals(0.9, tracker.hungerMultiplier(player, "BREAD"), 1e-9);
        tracker.recordMeal(player, "BREAD", 1.0, 0L);
        assertEquals(0.85, tracker.hungerMultiplier(player, "BREAD"), 1e-9);
        assertEquals(1.0, tracker.hungerMultiplier(player, "APPLE"), 1e-9);
    }

    @Test
    void repeatingTheSameFoodDiminishesItsContribution() {
        NutritionProfile bread = new NutritionProfile(0, 1.0, 0, 0, 0);
        NutritionRegistry registry = new NutritionRegistry(Map.of("BREAD", bread), NutritionProfile.ZERO);
        // Window of 5, each repeat within the window halves the next contribution.
        MetabolismTracker tracker = new MetabolismTracker(settings(registry, new VarietySettings(5, 0.5, 0.9, 0.85)));

        UUID player = UUID.randomUUID();
        tracker.recordMeal(player, "BREAD", 1.0, 0L);
        tracker.recordMeal(player, "BREAD", 1.0, 0L);

        // First bread: multiplier 1.0 (+1.0). Second bread: one prior occurrence, multiplier 0.5 (+0.5).
        Map<NutrientCategory, Double> balance = tracker.inspectBalance(player);
        assertEquals(1.5, balance.get(NutrientCategory.CARBOHYDRATES), 1e-9);
    }

    @Test
    void turningTheWindowOffForgivesFoodAlreadyRemembered() {
        NutritionRegistry registry = new NutritionRegistry(Map.of(), new NutritionProfile(1, 1, 1, 1, 1));
        MetabolismTracker tracker = new MetabolismTracker(settings(registry, new VarietySettings(5, 0.5, 0.5, 0.1)));
        UUID player = UUID.randomUUID();
        tracker.recordMeal(player, "BREAD", 1.0, 0L);
        tracker.recordMeal(player, "APPLE", 1.0, 0L);
        tracker.updateSettings(settings(registry, new VarietySettings(1, 0.5, 0.5, 0.1)));
        assertEquals(1.0, tracker.hungerMultiplier(player, "BREAD"), 1e-9);
        assertEquals(0.5, tracker.hungerMultiplier(player, "APPLE"), 1e-9);
        tracker.updateSettings(settings(registry, new VarietySettings(0, 0.5, 0.5, 0.1)));
        assertEquals(1.0, tracker.hungerMultiplier(player, "APPLE"), 1e-9);
        tracker.recordMeal(player, "BREAD", 1.0, 0L);
        assertEquals(List.of(), tracker.stateFor(player, 0L).recentFood().snapshot());
    }

    @Test
    void onlyChangedPlayersAreSavedAndFailedSavesAreRetried() {
        NutritionRegistry registry = new NutritionRegistry(Map.of(), new NutritionProfile(1, 1, 1, 1, 1));
        MetabolismTracker tracker = new MetabolismTracker(settings(registry, new VarietySettings(0, 1.0, 1.0, 1.0)));
        UUID loaded = UUID.randomUUID();
        UUID eater = UUID.randomUUID();
        tracker.restore(loaded, PlayerState.fresh(0L, 0.5, 100, 100));
        tracker.recordMeal(eater, "BREAD", 1.0, 0L);
        tracker.inspectBalance(loaded);

        Map<UUID, PlayerState> taken = tracker.takeUnsaved();
        assertEquals(Set.of(eater), taken.keySet());
        assertEquals(Map.of(), tracker.takeUnsaved());
        tracker.markUnsaved(taken.keySet());
        assertEquals(Set.of(eater), tracker.takeUnsaved().keySet());
    }

    @Test
    void askingForHungerMultiplierDoesNotCreateOrMarkAPlayerForSaving() {
        NutritionRegistry registry = new NutritionRegistry(Map.of(), new NutritionProfile(1, 1, 1, 1, 1));
        MetabolismTracker tracker = new MetabolismTracker(settings(registry, new VarietySettings(5, 0.5, 0.9, 0.85)));
        UUID stranger = UUID.randomUUID();

        assertEquals(1.0, tracker.hungerMultiplier(stranger, "BREAD"), 1e-9);

        assertEquals(Map.of(), tracker.takeUnsaved());
        assertEquals(Map.of(), tracker.all());
    }

    @Test
    void aResetPlayerStartsOverAndIsSaved() {
        NutritionRegistry registry = new NutritionRegistry(Map.of(), new NutritionProfile(1, 1, 1, 1, 1));
        MetabolismTracker tracker = new MetabolismTracker(settings(registry, new VarietySettings(5, 1.0, 1.0, 1.0)));
        UUID player = UUID.randomUUID();
        tracker.recordMeal(player, "BREAD", 1.0, 0L);
        tracker.stateFor(player, 0L).energy().adjust(-50, 100, 0L);
        tracker.takeUnsaved();

        tracker.reset(player, 0L);

        PlayerState saved = tracker.takeUnsaved().get(player);
        assertEquals(0.0, saved.balance().snapshot().get(NutrientCategory.PROTEIN), 1e-9);
        assertEquals(100, saved.energy().value(), 1e-9);
        assertEquals(List.of(), saved.recentFood().snapshot());
    }

    @Test
    void dyingRaisesWaterAndEnergyToTheMinimumButNeverLowersThem() {
        NutritionRegistry registry = new NutritionRegistry(Map.of(), NutritionProfile.ZERO);
        MetabolismTracker tracker = new MetabolismTracker(settings(registry, new VarietySettings(0, 1.0, 1.0, 1.0)));
        UUID player = UUID.randomUUID();
        PlayerState state = tracker.stateFor(player, 0L);
        state.hydration().deplete(95, 100, 0L);
        state.energy().adjust(-20, 100, 0L);

        tracker.recoverFromDeath(player, 0L);

        assertEquals(60, state.hydration().value(), 1e-9);
        assertEquals(80, state.energy().value(), 1e-9);
    }
}
