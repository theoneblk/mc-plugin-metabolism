package dev.example.metabolism.domain;

/**
 * The least a player has after dying, as fractions of the maximum. {@code 0} leaves a value as it was.
 */
public record RespawnSettings(double minHydration, double minEnergy) {
}
