package dev.example.metabolism.bukkit;

import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.domain.DeficiencyPolicy;
import dev.example.metabolism.domain.DeficiencySettings;
import dev.example.metabolism.domain.PlayerState;
import org.bukkit.entity.Player;

/** Periodically decays each online player's nutrients and applies the resulting bonus or penalty. */
public final class DeficiencyTask implements Runnable {

    /** A full vanilla hunger bar, at which most foods cannot be eaten. */
    private static final int FULL_FOOD_LEVEL = 20;

    private final MetabolismPlugin plugin;

    public DeficiencyTask(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        DeficiencySettings settings = plugin.settings().deficiency();
        double elapsedSeconds = settings.evaluationIntervalSeconds();
        long now = System.currentTimeMillis();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (HungerExemption.isExempt(player)) {
                plugin.nutrientModifiers().clear(player, settings);
                continue;
            }
            PlayerState state = plugin.tracker().stateFor(player.getUniqueId(), now);
            // Nutrients hold steady while the player is too full to eat and so cannot replace them.
            boolean canEat = player.getFoodLevel() < FULL_FOOD_LEVEL;
            if (canEat) {
                state.balance().decay(plugin.settings().decayHalfLifeHours(), elapsedSeconds, now);
            }
            plugin.nutrientModifiers().apply(player, DeficiencyPolicy.evaluate(state.deficiency(),
                    state.balance().snapshot(), settings, elapsedSeconds, canEat), settings);
        }
    }
}
