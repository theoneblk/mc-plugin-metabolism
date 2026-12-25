package dev.example.metabolism.domain;

/** One player's hydration value, clamped to {@code [0, max]}. Mutable; owned by the tracker. */
public final class HydrationState {

    private double value;
    private long lastUpdateEpochMillis;

    public HydrationState(double value, long lastUpdateEpochMillis) {
        this.value = value;
        this.lastUpdateEpochMillis = lastUpdateEpochMillis;
    }

    public static HydrationState full(double max, long now) {
        return new HydrationState(max, now);
    }

    public void deplete(double amount, double max, long now) {
        value = Math.max(0.0, Math.min(max, value - amount));
        lastUpdateEpochMillis = now;
    }

    public void restore(double amount, double max, long now) {
        value = Math.max(0.0, Math.min(max, value + amount));
        lastUpdateEpochMillis = now;
    }

    public double value() {
        return value;
    }

    public long lastUpdateEpochMillis() {
        return lastUpdateEpochMillis;
    }
}
