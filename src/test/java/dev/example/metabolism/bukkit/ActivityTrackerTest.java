package dev.example.metabolism.bukkit;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActivityTrackerTest {

    private static final UUID PLAYER = new UUID(1, 2);

    @Test
    void activityLastsForItsWindowButNotUntilAClockThatWasSetBackCatchesUp() {
        ActivityTracker tracker = new ActivityTracker();
        tracker.mark(PLAYER, 3_600_000L);
        assertTrue(tracker.isActive(PLAYER, 10, 3_610_000L));
        assertFalse(tracker.isActive(PLAYER, 10, 3_610_001L));
        assertFalse(tracker.isActive(PLAYER, 10, 0L));
    }
}
