package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.bukkit.HungerExemption;
import dev.example.metabolism.domain.RegenerationPolicy;
import dev.example.metabolism.domain.RegenerationSettings;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRegainHealthEvent;

/** Scales vanilla natural regeneration by current dietary balance and hydration. */
public final class RegenerationListener implements Listener {

    private final MetabolismPlugin plugin;

    public RegenerationListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onRegen(EntityRegainHealthEvent event) {
        if (event.getRegainReason() != EntityRegainHealthEvent.RegainReason.SATIATED
                || !(event.getEntity() instanceof Player player)) {
            return;
        }
        RegenerationSettings settings = plugin.settings().regeneration();
        if (!settings.enabled() || HungerExemption.isExempt(player)) {
            return;
        }
        double multiplier = RegenerationPolicy.multiplier(settings,
                plugin.tracker().nutritionFraction(player.getUniqueId()),
                plugin.tracker().hydrationFraction(player.getUniqueId()));
        event.setAmount(event.getAmount() * multiplier);
    }
}
