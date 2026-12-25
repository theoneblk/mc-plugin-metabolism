package dev.example.metabolism.domain;

import java.util.EnumMap;
import java.util.Map;

/**
 * One player's rolling, decaying balance across every nutrient category.
 * Mutable; owned by the tracker.
 */
public final class DietaryBalance {

    private final EnumMap<NutrientCategory, Double> balance;
    private long lastUpdateEpochMillis;

    /** @param startingValue what every category begins at */
    public DietaryBalance(double startingValue, long lastUpdateEpochMillis) {
        this.balance = new EnumMap<>(NutrientCategory.class);
        for (NutrientCategory category : NutrientCategory.values()) {
            balance.put(category, startingValue);
        }
        this.lastUpdateEpochMillis = lastUpdateEpochMillis;
    }

    public DietaryBalance(Map<NutrientCategory, Double> initial, long lastUpdateEpochMillis) {
        this.balance = new EnumMap<>(NutrientCategory.class);
        for (NutrientCategory category : NutrientCategory.values()) {
            balance.put(category, initial.getOrDefault(category, 0.0));
        }
        this.lastUpdateEpochMillis = lastUpdateEpochMillis;
    }

    /**
     * Adds the eaten food's profile scaled by {@code multiplier} (see {@link VarietyPolicy} and
     * freshness in the spoilage engine), up to {@code max} per category.
     */
    public void applyMeal(NutritionProfile profile, double multiplier, double max, long now) {
        for (NutrientCategory category : NutrientCategory.values()) {
            balance.put(category,
                    Math.min(max, balance.get(category) + profile.value(category) * multiplier));
        }
        lastUpdateEpochMillis = now;
    }

    /**
     * Decays every category toward zero. Driven by played time rather than the wall clock, so
     * nothing is lost while the player is offline.
     */
    public void decay(double decayHalfLifeHours, double elapsedSeconds, long now) {
        double factor = Math.pow(0.5, elapsedSeconds / 3600.0 / decayHalfLifeHours);
        balance.replaceAll((category, value) -> value * factor);
        lastUpdateEpochMillis = now;
    }

    public long lastUpdateEpochMillis() {
        return lastUpdateEpochMillis;
    }

    public Map<NutrientCategory, Double> snapshot() {
        return Map.copyOf(balance);
    }
}
