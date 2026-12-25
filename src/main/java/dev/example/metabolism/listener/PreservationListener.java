package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import org.bukkit.Material;
import org.bukkit.block.Crafter;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Makes preserving a food keep that food's age. Runs before {@link SpoiledIngredientListener}, which
 * then refuses food that has already spoiled.
 */
public final class PreservationListener implements Listener {

    private final MetabolismPlugin plugin;

    public PreservationListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        plugin.preservationRecipes().discover(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        if (plugin.preservationRecipes().contains(event.getRecipe())) {
            event.getInventory().setResult(
                    preserved(event.getInventory().getMatrix(), event.getRecipe().getResult().getType()));
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCrafterCraft(CrafterCraftEvent event) {
        if (!plugin.preservationRecipes().contains(event.getRecipe())) {
            return;
        }
        ItemStack result = event.getBlock().getState(false) instanceof Crafter crafter
                ? preserved(crafter.getInventory().getContents(), event.getRecipe().getResult().getType()) : null;
        if (result == null) {
            event.setCancelled(true);
        } else {
            event.setResult(result);
        }
    }

    /** @return the food among the ingredients, preserved; {@code null} if it already was */
    private ItemStack preserved(ItemStack[] ingredients, Material food) {
        for (ItemStack ingredient : ingredients) {
            if (ingredient != null && ingredient.getType() == food) {
                return plugin.spoilageService().isPreserved(ingredient) ? null
                        : plugin.spoilageService().preserve(ingredient, plugin.settings().spoilage());
            }
        }
        return null;
    }
}
