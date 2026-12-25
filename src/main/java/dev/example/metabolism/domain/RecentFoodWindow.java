package dev.example.metabolism.domain;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Bounded, most-recent-last history of eaten food keys for one player, used
 * to penalize repeating the same food (see {@link VarietyPolicy}).
 */
public final class RecentFoodWindow {

    private final Deque<String> recent;

    public RecentFoodWindow() {
        this.recent = new ArrayDeque<>();
    }

    public RecentFoodWindow(List<String> initial) {
        this.recent = new ArrayDeque<>(initial);
    }

    /**
     * How many times {@code foodKey} appears in the last {@code windowSize} meals, before this one.
     * More may be remembered than that if the configured size was reduced since.
     */
    public int occurrencesOf(String foodKey, int windowSize) {
        int count = 0;
        int toSkip = recent.size() - windowSize;
        for (String entry : recent) {
            if (toSkip-- > 0) {
                continue;
            }
            if (entry.equals(foodKey)) {
                count++;
            }
        }
        return count;
    }

    /** Records this meal, evicting the oldest entry once {@code windowSize} is exceeded. */
    public void record(String foodKey, int windowSize) {
        recent.addLast(foodKey);
        while (recent.size() > Math.max(0, windowSize)) {
            recent.removeFirst();
        }
    }

    public List<String> snapshot() {
        return List.copyOf(recent);
    }
}
