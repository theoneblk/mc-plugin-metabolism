package dev.example.metabolism.bukkit;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** When each player last did one kind of strenuous activity, such as fighting or mining. */
public final class ActivityTracker {

    private final Map<UUID, Long> lastActiveEpochMillis = new ConcurrentHashMap<>();

    public void mark(UUID player, long now) {
        lastActiveEpochMillis.put(player, now);
    }

    public void forget(UUID player) {
        lastActiveEpochMillis.remove(player);
    }

    public boolean isActive(UUID player, double windowSeconds, long now) {
        Long last = lastActiveEpochMillis.get(player);
        // A mark from the future means the system clock was set back; honouring it could last for hours.
        return last != null && now >= last && now - last <= windowSeconds * 1000.0;
    }
}
