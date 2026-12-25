package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Stops the food a player carries from aging while they are offline, applies their nutrient changes on
 * joining, and drops their short-lived tracking on leaving.
 */
public final class SessionListener implements Listener {

    private final MetabolismPlugin plugin;

    public SessionListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        plugin.spoilageService().resumeCarried(event.getPlayer());
        plugin.refreshModifiers(event.getPlayer()); // or rejoining would shake off a penalty for a while
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        plugin.combatTracker().forget(event.getPlayer().getUniqueId());
        plugin.miningTracker().forget(event.getPlayer().getUniqueId());
        if (plugin.settings().spoilage().enabled()) {
            plugin.spoilageService().pauseCarried(event.getPlayer());
        }
    }
}
