package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.bukkit.HungerExemption;
import dev.example.metabolism.domain.VarietyPolicy;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.UUID;

/**
 * Counts each slice of cake as a meal. Cake is a block, so it fires no consume event: a slice shows
 * only as a click on the cake followed at once by a rise in hunger with no item behind it.
 */
public final class CakeListener implements Listener {

    static final String CAKE = Material.CAKE.name();

    private final MetabolismPlugin plugin;
    /** The last player to click a cake, and when. One is enough: the hunger follows within the click. */
    private UUID clickedBy;
    private int clickedAtTick;

    public CakeListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClick(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && block != null && isCake(block.getType())
                && event.useInteractedBlock() != Event.Result.DENY) {
            clickedBy = event.getPlayer().getUniqueId();
            clickedAtTick = plugin.getServer().getCurrentTick();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        int before = event.getEntity().getFoodLevel();
        if (event.getItem() != null || event.getFoodLevel() <= before
                || !(event.getEntity() instanceof Player player)
                || !player.getUniqueId().equals(clickedBy)
                || clickedAtTick != plugin.getServer().getCurrentTick()) {
            return;
        }
        clickedBy = null;
        if (HungerExemption.isExempt(player)) {
            return;
        }
        long now = System.currentTimeMillis();
        double multiplier = plugin.tracker().hungerMultiplier(player.getUniqueId(), CAKE);
        // The server derives a slice's saturation from this, so unlike other food it needs no scaling.
        event.setFoodLevel(before + VarietyPolicy.scaledHungerGain(event.getFoodLevel() - before, multiplier));
        plugin.recordMeal(player.getUniqueId(), CAKE, 1.0, now);
        plugin.tracker().drink(player.getUniqueId(), CAKE, now);
    }

    static boolean isCake(Material material) {
        return material == Material.CAKE || material.name().endsWith("CANDLE_CAKE");
    }
}
