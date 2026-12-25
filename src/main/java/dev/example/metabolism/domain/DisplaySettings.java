package dev.example.metabolism.domain;

/**
 * The readout of hydration, energy, low nutrients, and bad food in hand.
 *
 * @param spoilWarning share of its shelf life below which held food is said to spoil soon
 */
public record DisplaySettings(boolean actionBar, double updateSeconds, double spoilWarning, boolean sidebar) {
    public boolean enabled() {
        return actionBar || sidebar;
    }
}
