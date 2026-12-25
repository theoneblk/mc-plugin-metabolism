package dev.example.metabolism.domain;

import java.util.List;
import java.util.Map;

public record HydrationSettings(
        boolean enabled,
        double max,
        double evaluationIntervalSeconds,
        double baseDecayPerHour,
        double sprintMultiplier,
        double combatMultiplier,
        double combatWindowSeconds,
        double biomeSensitivity,
        Map<String, Double> restoreAmounts,
        boolean dehydrationEffectEnabled,
        String dehydrationEffectKey,
        List<EffectTier> dehydrationTiers,
        WaterDrinkSettings drinking) {

    public HydrationSettings {
        restoreAmounts = Map.copyOf(restoreAmounts);
        dehydrationTiers = List.copyOf(dehydrationTiers);
    }

    public double restoreAmountFor(String materialKey) {
        return restoreAmounts.getOrDefault(materialKey.toUpperCase(java.util.Locale.ROOT), 0.0);
    }
}
