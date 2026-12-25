package dev.example.metabolism.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class StorageClockTest {

    private static final long HOUR = 3_600_000L;

    @Test
    void timeInStorageDoesNotAgeFood() {
        // Acquired at 0, stored from hour 1 to hour 101, eaten at hour 102: 2 hours of aging.
        StorageClock clock = new StorageClock(0, null).enter(HOUR).leave(101 * HOUR);
        assertEquals(0.5, SpoilageCalculator.freshness(clock.agedFromMillis(), 102 * HOUR, 2.0), 1e-9);
    }

    @Test
    void foodAcquiredWithinTheSameHourGetsTheSameStamp() {
        assertEquals(5 * HOUR, StorageClock.stamp(5 * HOUR));
        assertEquals(5 * HOUR, StorageClock.stamp(6 * HOUR - 1));
        assertEquals(6 * HOUR, StorageClock.stamp(6 * HOUR));
    }

    @Test
    void separateStaysAddUp() {
        StorageClock clock = new StorageClock(0, null).enter(0).leave(HOUR).enter(5 * HOUR).leave(7 * HOUR);
        assertEquals(3 * HOUR, clock.agedFromMillis());
    }

    @Test
    void repeatedEnterKeepsTheOriginalStartAndLeaveWithoutEnterDoesNothing() {
        StorageClock entered = new StorageClock(0, null).enter(HOUR);
        assertSame(entered, entered.enter(2 * HOUR));
        StorageClock outside = new StorageClock(HOUR, null);
        assertSame(outside, outside.leave(9 * HOUR));
    }

    @Test
    void checkingAChestOftenDoesNotChangeHowFastFoodAges() {
        // Reopened every 25 minutes on a clock that runs the whole time: all of it is credited.
        long step = 25 * 60_000L;
        StorageClock clock = new StorageClock(0, null);
        for (int i = 0; i < 48; i++) {
            clock = clock.enter(StorageClock.stamp(i * step)).leave(StorageClock.stamp((i + 1) * step));
        }
        assertEquals(20 * HOUR, clock.agedFromMillis());
    }

    @Test
    void equallyFreshFoodIsIdenticalWhateverItsHistory() {
        StorageClock chilled = new StorageClock(0, null).enter(HOUR).leave(6 * HOUR);
        assertEquals(new StorageClock(5 * HOUR, null), chilled);
    }

    @Test
    void preservingDoesNotMakeFoodFresher() {
        // 2 of 4 hours used, then made to keep three times as long: 6 hours left of 12.
        StorageClock preserved = new StorageClock(8 * HOUR, null).stretched(10 * HOUR, 3.0);
        double before = SpoilageCalculator.freshness(8 * HOUR, 10 * HOUR, 4.0);
        assertEquals(before, SpoilageCalculator.freshness(preserved.agedFromMillis(), 10 * HOUR, 12.0), 1e-9);
        assertEquals(0.5, SpoilageCalculator.freshness(preserved.agedFromMillis(), 16 * HOUR, 12.0), 1e-9);
    }

    @Test
    void foodOlderThanTheWorldClockCanStillBePreserved() {
        assertEquals(-20 * HOUR, new StorageClock(0, null).stretched(10 * HOUR, 3.0).agedFromMillis());
    }

    @Test
    void hoursLeftCountsDownToTheMomentFoodSpoils() {
        assertEquals(3.0, SpoilageCalculator.hoursLeft(
                SpoilageCalculator.freshness(0, HOUR, 4.0), 0.5, 4.0), 1e-9);
        assertEquals(0.0, SpoilageCalculator.hoursLeft(0.4, 0.5, 4.0), 1e-9);
        assertEquals(Double.POSITIVE_INFINITY, SpoilageCalculator.hoursLeft(0.4, 0.0, 4.0));
    }
}
