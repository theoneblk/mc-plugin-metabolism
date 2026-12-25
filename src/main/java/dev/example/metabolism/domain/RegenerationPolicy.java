package dev.example.metabolism.domain;

import java.util.Map;

/** Pure bounded multiplier on natural regeneration from dietary balance and hydration. */
public final class RegenerationPolicy {

    private RegenerationPolicy() {
    }

    /** @return fraction in {@code [0, 1]}: the average of each category's balance over its healthy target */
    public static double nutritionFraction(RegenerationSettings settings, Map<NutrientCategory, Double> balance) {
        double sum = 0.0;
        int count = 0;
        for (NutrientCategory category : NutrientCategory.values()) {
            double target = settings.healthyTargetFor(category);
            double fraction = target <= 0 ? 1.0 : balance.getOrDefault(category, 0.0) / target;
            sum += Math.max(0.0, Math.min(1.0, fraction));
            count++;
        }
        return count == 0 ? 1.0 : sum / count;
    }

    /**
     * @param hydrationFraction {@code 1.0} when hydration is disabled, so it never penalizes
     *                          servers that don't run that system
     */
    public static double multiplier(RegenerationSettings settings, double nutritionFraction, double hydrationFraction) {
        double combined = (1 - settings.hydrationWeight()) * nutritionFraction
                + settings.hydrationWeight() * hydrationFraction;
        return settings.minMultiplier() + (settings.maxMultiplier() - settings.minMultiplier()) * combined;
    }
}
