package dev.example.metabolism.domain;

import java.util.EnumMap;
import java.util.Map;

public record DeficiencySettings(
        double evaluationIntervalSeconds,
        Map<NutrientCategory, CategoryDeficiencySettings> categories) {

    public DeficiencySettings {
        categories = Map.copyOf(categories);
    }

    public CategoryDeficiencySettings of(NutrientCategory category) {
        return categories.get(category);
    }

    public static Map<NutrientCategory, CategoryDeficiencySettings> emptyCategories() {
        return new EnumMap<>(NutrientCategory.class);
    }
}
