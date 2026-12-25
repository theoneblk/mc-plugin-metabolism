package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Stamps a tracked food item's acquisition time via persistent data, at the points a player
 * first comes to hold one: picking it up, crafting it, or closing a container they may have
 * taken it from (furnace output, chest loot, trades). Furnace output is stamped in the player's
 * inventory rather than in the furnace, because a stamped item left in the result slot would
 * not stack with the next one smelted and would stall the furnace.
 */
public final class SpoilageAcquisitionListener implements Listener {

    private final MetabolismPlugin plugin;

    public SpoilageAcquisitionListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    /** Players only: a dated item would not stack for a mob, so an allay could carry just one at a time. */
    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player)) {
            return;
        }
        ItemStack item = event.getItem().getItemStack();
        stamp(item);
        if (plugin.settings().spoilage().enabled()) {
            // Dropped from a broken container: its time in storage ends here.
            plugin.spoilageService().markLeftStorage(item);
        }
    }

    @EventHandler
    public void onCraft(CraftItemEvent event) {
        if (event.getWhoClicked() instanceof Player) {
            stamp(event.getCurrentItem());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (!plugin.settings().spoilage().enabled()) {
            return;
        }
        for (ItemStack item : event.getPlayer().getInventory().getContents()) {
            stamp(item);
        }
    }

    private void stamp(ItemStack item) {
        plugin.spoilageService().onAcquired(item, plugin.settings().spoilage(), plugin.spoilageService().now());
    }
}
