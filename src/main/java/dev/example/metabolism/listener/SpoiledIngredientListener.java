package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import org.bukkit.block.Crafter;
import org.bukkit.block.Furnace;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockCookEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;

/** Spoiled food cannot be cooked or crafted, which would otherwise turn it fresh again. */
public final class SpoiledIngredientListener implements Listener {

    private final MetabolismPlugin plugin;

    public SpoiledIngredientListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    /** Covers campfires and, through {@code FurnaceSmeltEvent}, every kind of furnace. */
    @EventHandler(ignoreCancelled = true)
    public void onCook(BlockCookEvent event) {
        if (isSpoiled(event.getSource())) {
            event.setCancelled(true);
        }
    }

    /** Saves the fuel that would be wasted on food {@link #onCook} refuses. */
    @EventHandler(ignoreCancelled = true)
    public void onBurn(FurnaceBurnEvent event) {
        if (event.getBlock().getState(false) instanceof Furnace furnace
                && isSpoiled(furnace.getInventory().getSmelting())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        for (ItemStack ingredient : event.getInventory().getMatrix()) {
            if (isSpoiled(ingredient)) {
                event.getInventory().setResult(null);
                return;
            }
        }
    }

    /** The crafter block crafts without a player, so it never fires {@link #onPrepareCraft}. */
    @EventHandler(ignoreCancelled = true)
    public void onCrafterCraft(CrafterCraftEvent event) {
        if (event.getBlock().getState(false) instanceof Crafter crafter) {
            for (ItemStack ingredient : crafter.getInventory().getContents()) {
                if (isSpoiled(ingredient)) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }

    private boolean isSpoiled(ItemStack item) {
        return plugin.spoilageService().isSpoiled(item, plugin.settings().spoilage());
    }
}
