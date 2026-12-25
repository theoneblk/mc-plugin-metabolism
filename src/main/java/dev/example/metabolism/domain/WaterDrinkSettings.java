package dev.example.metabolism.domain;

/**
 * Drinking straight from a water block by hand.
 *
 * @param amount         hydration per sip
 * @param sicknessChance chance per sip of the sickness effect, in {@code [0, 1]}
 */
public record WaterDrinkSettings(
        boolean enabled,
        double amount,
        double cooldownSeconds,
        double sicknessChance,
        String sicknessEffectKey,
        int sicknessAmplifier,
        double sicknessDurationSeconds) {

    public static final WaterDrinkSettings NONE = new WaterDrinkSettings(false, 0, 0, 0, "hunger", 0, 0);
}
