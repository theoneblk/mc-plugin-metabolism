package dev.example.metabolism.domain;

import java.util.Map;

public record RegenerationSettings(
        boolean enabled,
        double minMultiplier,
        double maxMultiplier,
        double hydrationWeight,
        Map<NutrientCategory, Double> healthyTargets) {

    public RegenerationSettings {
        healthyTargets = Map.copyOf(healthyTargets);
    }

    public double healthyTargetFor(NutrientCategory category) {
        return healthyTargets.getOrDefault(category, 1.0);
    }
}
