package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

/**
 * Feeds the combat {@code ActivityTracker} so hydration and energy can react to recent combat. Only damage
 * dealt by another entity counts; falling, drowning, and hurting oneself do not.
 */
public final class CombatListener implements Listener {

    private final MetabolismPlugin plugin;

    public CombatListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Entity attacker = plugin.worldLink().attackers().responsible(event);
        if (!(event.getEntity() instanceof LivingEntity) || event.getEntity().equals(attacker)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (event.getEntity() instanceof Player victim) {
            plugin.combatTracker().mark(victim.getUniqueId(), now);
        }
        if (attacker instanceof Player player) {
            plugin.combatTracker().mark(player.getUniqueId(), now);
        }
    }
}
