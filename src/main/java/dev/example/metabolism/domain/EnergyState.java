package dev.example.metabolism.domain;

/** One player's energy/stamina value, clamped to {@code [0, max]}. Mutable; owned by the tracker. */
public final class EnergyState {

    private double value;
    private long lastUpdateEpochMillis;

    public EnergyState(double value, long lastUpdateEpochMillis) {
        this.value = value;
        this.lastUpdateEpochMillis = lastUpdateEpochMillis;
    }

    public static EnergyState full(double max, long now) {
        return new EnergyState(max, now);
    }

    public void adjust(double delta, double max, long now) {
        value = Math.max(0.0, Math.min(max, value + delta));
        lastUpdateEpochMillis = now;
    }

    public double value() {
        return value;
    }

    public long lastUpdateEpochMillis() {
        return lastUpdateEpochMillis;
    }
}
