package dev.example.metabolism.domain;

/** Pure consumption/recovery calculation for energy, kept Bukkit-free for unit testing. */
public final class EnergyPolicy {

    /** How much faster energy recovers in bed. */
    private static final double SLEEP_MULTIPLIER = 4.0;

    private EnergyPolicy() {
    }

    /**
     * @param nutritionFraction current dietary balance health, in {@code [0, 1]}
     * @param hydrationFraction current hydration fraction, in {@code [0, 1]}; {@code 1.0} when
     *                          hydration is disabled
     * @return the energy delta for this evaluation step; negative drains, positive recovers
     */
    public static double deltaFor(EnergySettings settings, boolean sprinting, boolean inCombat,
            boolean mining, boolean sleeping, double nutritionFraction, double hydrationFraction, double elapsedSeconds) {
        if (sprinting || inCombat || mining) {
            double costPerHour = (sprinting ? settings.sprintCostPerHour() : 0)
                    + (inCombat ? settings.combatCostPerHour() : 0)
                    + (mining ? settings.miningCostPerHour() : 0);
            return -(costPerHour / 3600.0) * elapsedSeconds;
        }
        double recoveryPerHour = settings.baseRecoveryPerHour();
        if (sleeping) {
            recoveryPerHour *= SLEEP_MULTIPLIER;
        }
        return recoveryPerHour / 3600.0 * elapsedSeconds
                * recoveryFactor(settings, nutritionFraction, hydrationFraction);
    }

    /** @return energy restored by sleeping until a night is skipped */
    public static double nightRecovery(EnergySettings settings, double nutritionFraction,
            double hydrationFraction) {
        return settings.max() * settings.nightRecoveryFraction()
                * recoveryFactor(settings, nutritionFraction, hydrationFraction);
    }

    private static double recoveryFactor(EnergySettings settings, double nutritionFraction,
            double hydrationFraction) {
        double nutritionFactor = lerp(1.0 - settings.nutritionInfluenceWeight(), 1.0, nutritionFraction);
        double hydrationFactor = lerp(1.0 - settings.hydrationInfluenceWeight(), 1.0, hydrationFraction);
        return nutritionFactor * hydrationFactor;
    }

    private static double lerp(double floor, double ceiling, double fraction) {
        double clamped = Math.max(0.0, Math.min(1.0, fraction));
        return floor + (ceiling - floor) * clamped;
    }
}
