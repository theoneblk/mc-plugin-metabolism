package dev.example.metabolism.domain;

/** A food's nutritional contribution across the five tracked categories. */
public record NutritionProfile(
        double protein,
        double carbohydrates,
        double fats,
        double vitamins,
        double minerals) {

    public static final NutritionProfile ZERO = new NutritionProfile(0, 0, 0, 0, 0);

    public double value(NutrientCategory category) {
        return switch (category) {
            case PROTEIN -> protein;
            case CARBOHYDRATES -> carbohydrates;
            case FATS -> fats;
            case VITAMINS -> vitamins;
            case MINERALS -> minerals;
        };
    }
}
