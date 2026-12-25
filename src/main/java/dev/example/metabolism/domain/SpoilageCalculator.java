package dev.example.metabolism.domain;

/** Pure freshness decay for spoilage, kept Bukkit-free for unit testing. */
public final class SpoilageCalculator {

    private SpoilageCalculator() {
    }

    /**
     * @param agedFromMillis when the item started aging (see {@link StorageClock})
     * @return freshness in {@code [0, 1]}; {@code 1.0} is perfectly fresh
     */
    public static double freshness(long agedFromMillis, long now, double halfLifeHours) {
        if (halfLifeHours <= 0) {
            return 1.0;
        }
        long ageMillis = Math.max(0, now - agedFromMillis);
        double ageHours = ageMillis / 3_600_000.0;
        return Math.pow(0.5, ageHours / halfLifeHours);
    }

    /** @return share of the shelf life left, in {@code [0, 1]}; {@code 0} once spoiled */
    public static double shelfLifeLeft(double freshness, double freshnessFloor) {
        return freshnessFloor >= 1.0 ? 0.0
                : Math.max(0.0, (freshness - freshnessFloor) / (1.0 - freshnessFloor));
    }

    /** @return hours until freshness falls to the floor; infinite if the floor is 0, as it never does */
    public static double hoursLeft(double freshness, double freshnessFloor, double halfLifeHours) {
        return Math.max(0.0, halfLifeHours * Math.log(freshness / freshnessFloor) / Math.log(2));
    }

    public static boolean isSpoiled(double freshness, double freshnessFloor) {
        return freshness < freshnessFloor;
    }
}
