package dev.example.metabolism.domain;


public record RegenerationSettings(
        boolean enabled,
        double minMultiplier,
        double maxMultiplier,
        double hydrationWeight) {
}
