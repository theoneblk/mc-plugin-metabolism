package dev.example.metabolism.domain;

public record MaterialSpoilageSettings(
        double halfLifeHours,
        double freshnessFloor,
        double spoiledNutritionMultiplier,
        boolean negativeEffectEnabled,
        String negativeEffectKey,
        int negativeEffectAmplifier,
        double negativeEffectDurationSeconds) {
}
