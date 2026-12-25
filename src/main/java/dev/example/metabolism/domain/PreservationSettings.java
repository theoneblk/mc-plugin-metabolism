package dev.example.metabolism.domain;

import java.util.List;

/**
 * Crafting a food with {@code ingredient} to make it keep longer.
 *
 * @param enabled             whether it can be crafted; food already preserved stays so regardless
 * @param shelfLifeMultiplier how many times longer preserved food keeps, at least 1
 * @param nutritionMultiplier share of its nutrients preserved food still gives
 */
public record PreservationSettings(
        boolean enabled,
        String ingredient,
        List<String> foods,
        double shelfLifeMultiplier,
        double nutritionMultiplier) {

    public static final PreservationSettings NONE = new PreservationSettings(false, "", List.of(), 1, 1);

    public PreservationSettings {
        foods = List.copyOf(foods);
    }
}
