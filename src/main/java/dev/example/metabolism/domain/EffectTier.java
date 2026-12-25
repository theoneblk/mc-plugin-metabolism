package dev.example.metabolism.domain;

/**
 * One step of an escalating-effect ladder: once the driving fraction (hydration, energy, ...)
 * falls below {@code belowFraction}, {@code amplifier} applies. Shared shape for hydration's
 * dehydration effect and energy's low-energy effect.
 */
public record EffectTier(double belowFraction, int amplifier) {
}
