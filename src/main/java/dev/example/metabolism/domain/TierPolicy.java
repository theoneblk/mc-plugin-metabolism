package dev.example.metabolism.domain;

import java.util.List;

/** Resolves the active amplifier for a fraction-driven effect ladder (see {@link EffectTier}). */
public final class TierPolicy {

    private TierPolicy() {
    }

    /** @return the highest-amplifier tier whose threshold the fraction has fallen below, or {@code -1} */
    public static int amplifierFor(double fraction, List<EffectTier> tiers) {
        int amplifier = -1;
        for (EffectTier tier : tiers) {
            if (fraction < tier.belowFraction() && tier.amplifier() > amplifier) {
                amplifier = tier.amplifier();
            }
        }
        return amplifier;
    }
}
