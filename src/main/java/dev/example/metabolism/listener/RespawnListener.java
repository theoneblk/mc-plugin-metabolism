package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerRespawnEvent;

/** Tops up water and energy after a death, as vanilla does with hunger, and keeps nutrient changes in force. */
public final class RespawnListener implements Listener {

    private final MetabolismPlugin plugin;

    public RespawnListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        // Returning from the End also counts as a respawn, but nobody died.
        if (event.getRespawnReason() != PlayerRespawnEvent.RespawnReason.END_PORTAL) {
            plugin.tracker().recoverFromDeath(event.getPlayer().getUniqueId(), System.currentTimeMillis());
        }
        // Next tick, once the player has been set up anew.
        plugin.getServer().getScheduler().runTask(plugin, () -> plugin.refreshModifiers(event.getPlayer()));
    }
}
