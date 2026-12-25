package dev.example.metabolism.domain;

import java.util.EnumMap;
import java.util.Map;

/**
 * Advances a player's {@link DeficiencyState} by one evaluation step and reports how much each
 * enabled category currently changes its attribute.
 */
public final class DeficiencyPolicy {

    private DeficiencyPolicy() {
    }

    /**
     * @param canEat whether the player has room to eat; without it a penalty never worsens,
     *               because they could not act on it
     * @return attribute change per enabled category as a fraction: negative penalty, positive bonus
     */
    public static Map<NutrientCategory, Double> evaluate(DeficiencyState state,
            Map<NutrientCategory, Double> balance, DeficiencySettings settings, double elapsedSeconds,
            boolean canEat) {
        Map<NutrientCategory, Double> changes = new EnumMap<>(NutrientCategory.class);
        for (NutrientCategory category : NutrientCategory.values()) {
            CategoryDeficiencySettings categorySettings = settings.of(category);
            if (categorySettings == null || !categorySettings.enabled()) {
                state.clear(category);
                continue;
            }
            double value = balance.getOrDefault(category, 0.0);
            boolean deficient = value < categorySettings.threshold();
            if (canEat || !deficient) {
                state.advance(category, deficient, elapsedSeconds,
                        categorySettings.onsetSeconds(), categorySettings.recoverySeconds());
            }
            changes.put(category, changeFor(categorySettings, state.severityOf(category), value));
        }
        return changes;
    }

    /** @return attribute change at this severity and balance: negative penalty, positive bonus */
    public static double changeFor(CategoryDeficiencySettings settings, double severity, double balance) {
        return severity > 0 ? -settings.maxPenalty() * severity : bonusFor(settings, balance);
    }

    private static double bonusFor(CategoryDeficiencySettings settings, double value) {
        double progress = (value - settings.bonusThreshold())
                / (settings.bonusFull() - settings.bonusThreshold());
        return settings.maxBonus() * Math.max(0.0, Math.min(1.0, progress));
    }
}
