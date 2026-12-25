package dev.example.metabolism.bukkit;

import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.domain.HydrationPolicy;
import dev.example.metabolism.domain.HydrationSettings;
import dev.example.metabolism.domain.HydrationState;
import dev.example.metabolism.domain.TierPolicy;
import org.bukkit.entity.Player;

import java.util.UUID;

/** Periodically depletes hydration and applies the escalating dehydration effect. */
public final class HydrationTask implements Runnable {

    private final MetabolismPlugin plugin;

    public HydrationTask(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        HydrationSettings settings = plugin.settings().hydration();
        if (!settings.enabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (HungerExemption.isExempt(player)) {
                continue;
            }
            UUID id = player.getUniqueId();
            HydrationState hydration = plugin.tracker().stateFor(id, now).hydration();
            boolean inCombat = plugin.combatTracker().isActive(id, settings.combatWindowSeconds(), now);
            double temperature = plugin.worldLink().temperature(player.getLocation().getBlock());
            double depletion = HydrationPolicy.depletionFor(settings, player.isSprinting(), inCombat,
                    temperature, settings.evaluationIntervalSeconds());
            hydration.deplete(depletion, settings.max(), now);

            if (settings.dehydrationEffectEnabled()) {
                TimedEffects.renew(player, settings.dehydrationEffectKey(),
                        TierPolicy.amplifierFor(hydration.value() / settings.max(), settings.dehydrationTiers()),
                        settings.evaluationIntervalSeconds());
            }
        }
    }
}
