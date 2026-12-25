package dev.example.metabolism.domain;

/**
 * How one nutrient category changes a player: a penalty while deficient, a bonus while plentiful.
 *
 * @param threshold      balance below which the category is deficient
 * @param attributeKey   a vanilla attribute key (e.g. {@code "attack_damage"}), resolved to an
 *                       {@code Attribute} by the Bukkit-facing code, not here
 * @param maxPenalty     fraction of the attribute lost at full severity
 * @param bonusThreshold balance above which a bonus starts
 * @param bonusFull      balance at which the bonus reaches {@code maxBonus}
 * @param maxBonus       fraction of the attribute gained at most
 */
public record CategoryDeficiencySettings(
        boolean enabled,
        double threshold,
        double onsetSeconds,
        double recoverySeconds,
        String attributeKey,
        double maxPenalty,
        double bonusThreshold,
        double bonusFull,
        double maxBonus) {
}
