package dev.example.metabolism.domain;

/**
 * When an item started aging, moved later by any time in storage that did not count. Keeping one
 * time rather than two lets food of equal freshness stack whatever its history.
 *
 * @param agedFromMillis  the moment the item's age is measured from
 * @param enteredAtMillis reading of the stay's clock when it began, or {@code null} if not in storage
 */
public record StorageClock(long agedFromMillis, Long enteredAtMillis) {

    private static final long STAMP_MILLIS = 3_600_000L;

    /**
     * Rounds a time down to the hour before it is written on an item. Items only stack when
     * their data is identical, so exact times would stop nearly all food from stacking.
     */
    public static long stamp(long now) {
        return now - Math.floorMod(now, STAMP_MILLIS);
    }

    /**
     * For food that from {@code now} on ages {@code factor} times slower: scales its age up to
     * match, so the share of its shelf life already used stays the same.
     */
    public StorageClock stretched(long now, double factor) {
        long age = Math.max(0, now - agedFromMillis);
        return new StorageClock(stamp(now - Math.round(age * factor)), enteredAtMillis);
    }

    /** Starts a stay; a no-op if one is already running. */
    public StorageClock enter(long now) {
        return enteredAtMillis != null ? this : new StorageClock(agedFromMillis, now);
    }

    /** Ends the current stay, moving the start of aging later by its length; a no-op if there is none. */
    public StorageClock leave(long now) {
        return enteredAtMillis == null ? this
                : new StorageClock(agedFromMillis + Math.max(0, now - enteredAtMillis), null);
    }
}
