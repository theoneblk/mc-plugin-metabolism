package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemHeldEvent;

/** Warns about bad food as soon as it is selected; by the next display update it could be eaten. */
public final class HeldFoodListener implements Listener {

    private final MetabolismPlugin plugin;

    public HeldFoodListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        plugin.displayTask().showIfBadFood(player, player.getInventory().getItem(event.getNewSlot()));
    }
}
