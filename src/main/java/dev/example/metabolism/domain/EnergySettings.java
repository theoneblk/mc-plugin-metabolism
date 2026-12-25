package dev.example.metabolism.domain;

import java.util.List;

public record EnergySettings(
        boolean enabled,
        double max,
        double evaluationIntervalSeconds,
        double sprintCostPerHour,
        double combatCostPerHour,
        double combatWindowSeconds,
        double miningCostPerHour,
        double miningWindowSeconds,
        double jumpCost,
        double baseRecoveryPerHour,
        double sleepRecoveryMultiplier,
        double nightRecoveryFraction,
        double nutritionInfluenceWeight,
        double hydrationInfluenceWeight,
        boolean lowEnergyEffectEnabled,
        String lowEnergyEffectKey,
        List<EffectTier> lowEnergyTiers) {

    public EnergySettings {
        lowEnergyTiers = List.copyOf(lowEnergyTiers);
    }
}
