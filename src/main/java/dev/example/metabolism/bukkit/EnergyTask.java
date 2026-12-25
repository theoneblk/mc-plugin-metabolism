package dev.example.metabolism.bukkit;

import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.domain.EnergyPolicy;
import dev.example.metabolism.domain.EnergySettings;
import dev.example.metabolism.domain.EnergyState;
import dev.example.metabolism.domain.TierPolicy;
import org.bukkit.entity.Player;

import java.util.UUID;

/** Periodically consumes/recovers energy and applies the escalating low-energy effect. */
public final class EnergyTask implements Runnable {

    private final MetabolismPlugin plugin;

    public EnergyTask(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        EnergySettings settings = plugin.settings().energy();
        if (!settings.enabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (HungerExemption.isExempt(player)) {
                continue;
            }
            UUID id = player.getUniqueId();
            EnergyState energy = plugin.tracker().stateFor(id, now).energy();
            boolean inCombat = plugin.combatTracker().isActive(id, settings.combatWindowSeconds(), now);

            boolean mining = plugin.miningTracker().isActive(id, settings.miningWindowSeconds(), now);
            double delta = EnergyPolicy.deltaFor(settings, player.isSprinting(), inCombat, mining,
                    player.isSleeping(),
                    plugin.tracker().nutritionFraction(id), plugin.tracker().hydrationFraction(id),
                    settings.evaluationIntervalSeconds());
            energy.adjust(delta, settings.max(), now);

            if (settings.lowEnergyEffectEnabled()) {
                TimedEffects.renew(player, settings.lowEnergyEffectKey(),
                        TierPolicy.amplifierFor(energy.value() / settings.max(), settings.lowEnergyTiers()),
                        settings.evaluationIntervalSeconds());
            }
        }
    }
}
