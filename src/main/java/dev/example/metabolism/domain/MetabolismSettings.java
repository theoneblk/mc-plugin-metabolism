package dev.example.metabolism.domain;

/**
 * @param maxBalance      most any nutrient category can hold
 * @param startingBalance value every nutrient category begins at for a new player
 */
public record MetabolismSettings(
        NutritionRegistry registry,
        double decayHalfLifeHours,
        double startingBalance,
        double maxBalance,
        VarietySettings variety,
        DeficiencySettings deficiency,
        HydrationSettings hydration,
        EnergySettings energy,
        RegenerationSettings regeneration,
        SpoilageSettings spoilage,
        DisplaySettings display,
        RespawnSettings respawn) {
}
