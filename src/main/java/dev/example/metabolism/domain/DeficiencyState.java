package dev.example.metabolism.domain;

import java.util.EnumMap;
import java.util.Map;

/**
 * One player's per-category deficiency severity, in {@code [0, 1]}. Severity ramps up while a
 * category's balance stays under its configured threshold and ramps back down otherwise, so
 * onset and recovery are both gradual rather than instantaneous.
 */
public final class DeficiencyState {

    private final EnumMap<NutrientCategory, Double> severity;

    public DeficiencyState() {
        this.severity = new EnumMap<>(NutrientCategory.class);
        for (NutrientCategory category : NutrientCategory.values()) {
            severity.put(category, 0.0);
        }
    }

    public DeficiencyState(Map<NutrientCategory, Double> initial) {
        this();
        initial.forEach(severity::put);
    }

    /**
     * Advances severity for {@code category} by one evaluation step.
     *
     * @param belowThreshold whether the category's projected balance is currently deficient
     * @param elapsedSeconds time since the last evaluation
     * @param onsetSeconds   time to go from severity 0 to 1 while continuously deficient
     * @param recoverySeconds time to go from severity 1 to 0 while continuously adequate
     */
    public void advance(NutrientCategory category, boolean belowThreshold, double elapsedSeconds,
            double onsetSeconds, double recoverySeconds) {
        double current = severity.get(category);
        double next;
        if (belowThreshold) {
            next = onsetSeconds <= 0 ? 1.0 : current + elapsedSeconds / onsetSeconds;
        } else {
            next = recoverySeconds <= 0 ? 0.0 : current - elapsedSeconds / recoverySeconds;
        }
        severity.put(category, Math.max(0.0, Math.min(1.0, next)));
    }

    /** Forgets a deficiency, for a category that is turned off. */
    public void clear(NutrientCategory category) {
        severity.put(category, 0.0);
    }

    public double severityOf(NutrientCategory category) {
        return severity.get(category);
    }

    public Map<NutrientCategory, Double> snapshot() {
        return Map.copyOf(severity);
    }
}
