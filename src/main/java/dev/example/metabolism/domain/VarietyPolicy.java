package dev.example.metabolism.domain;

/** Diminishing-returns multiplier for repeating the same food within the recent-food window. */
public final class VarietyPolicy {

    private VarietyPolicy() {
    }

    /**
     * @param occurrencesInWindow how many times this exact food already appears in the window
     * @param repeatPenalty       multiplier applied per prior occurrence, in {@code [0, 1]};
     *                            {@code 1.0} disables the penalty entirely
     */
    public static double repeatMultiplier(int occurrencesInWindow, double repeatPenalty) {
        if (repeatPenalty >= 1.0 || occurrencesInWindow <= 0) {
            return 1.0;
        }
        double clamped = Math.max(0.0, repeatPenalty);
        return Math.pow(clamped, occurrencesInWindow);
    }

    /** @return the saturation to leave a player with when a meal took it from before to after */
    public static float scaledSaturation(float before, float after, double multiplier) {
        return after <= before ? after : (float) (before + (after - before) * multiplier);
    }

    /** @return hunger points a meal gives after scaling; a meal always gives at least one */
    public static int scaledHungerGain(int vanillaGain, double multiplier) {
        return vanillaGain <= 0 ? vanillaGain : Math.max(1, (int) Math.round(vanillaGain * multiplier));
    }
}
