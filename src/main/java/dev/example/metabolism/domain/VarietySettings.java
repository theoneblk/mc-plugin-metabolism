package dev.example.metabolism.domain;

/**
 * @param repeatPenalty       nutrition multiplier per prior occurrence of the same food
 * @param hungerRepeatPenalty hunger-bar multiplier per prior occurrence of the same food
 * @param minHungerMultiplier lowest the hunger-bar multiplier can go from repetition
 */
public record VarietySettings(int windowSize, double repeatPenalty, double hungerRepeatPenalty,
        double minHungerMultiplier) {
}
