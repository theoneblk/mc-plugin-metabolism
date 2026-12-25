package dev.example.metabolism.domain;

/** Pure depletion-rate calculation for hydration, kept Bukkit-free for unit testing. */
public final class HydrationPolicy {

    private HydrationPolicy() {
    }

    /**
     * @param biomeTemperature a Bukkit {@code Biome} temperature, or {@code 0.8} (vanilla's
     *                         neutral-ish default) when unavailable
     */
    public static double depletionFor(HydrationSettings settings, boolean sprinting, boolean inCombat,
            double biomeTemperature, double elapsedSeconds) {
        double rate = settings.baseDecayPerHour() / 3600.0;
        if (sprinting) {
            rate *= settings.sprintMultiplier();
        }
        if (inCombat) {
            rate *= settings.combatMultiplier();
        }
        double biomeMultiplier = 1.0 + (biomeTemperature - 0.8) * settings.biomeSensitivity();
        rate *= Math.max(0.25, biomeMultiplier);
        return rate * elapsedSeconds;
    }
}
