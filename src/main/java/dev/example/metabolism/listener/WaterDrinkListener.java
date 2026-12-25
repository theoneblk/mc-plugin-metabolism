package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.bukkit.ActivityTracker;
import dev.example.metabolism.bukkit.HungerExemption;
import dev.example.metabolism.bukkit.TimedEffects;
import dev.example.metabolism.domain.HydrationSettings;
import dev.example.metabolism.domain.WaterDrinkSettings;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Lets a sneaking player drink from water with an empty hand. The game never reports an empty hand
 * clicking on nothing, and water counts as nothing, so a block must be in reach behind the water.
 */
public final class WaterDrinkListener implements Listener {

    private static final int REACH_BLOCKS = 4;

    private final MetabolismPlugin plugin;
    private final ActivityTracker recentSips = new ActivityTracker();

    public WaterDrinkListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClick(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        HydrationSettings hydration = plugin.settings().hydration();
        WaterDrinkSettings drinking = hydration.drinking();
        if (!hydration.enabled() || !drinking.enabled()
                || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND
                || event.getItem() != null || event.useInteractedBlock() == Event.Result.DENY
                || !player.isSneaking() || HungerExemption.isExempt(player)) {
            return;
        }
        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();
        if (recentSips.isActive(id, drinking.cooldownSeconds(), now)
                || plugin.tracker().hydrationFraction(id) >= 1.0
                || !isFacingWater(player)
                // An underwater chest is being opened, not drunk from.
                || event.getClickedBlock().getState(false) instanceof TileState) {
            return;
        }
        recentSips.mark(id, now);
        plugin.tracker().sipWater(id, now);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_GENERIC_DRINK, 0.5f, 1.0f);
        if (ThreadLocalRandom.current().nextDouble() < drinking.sicknessChance()) {
            TimedEffects.give(player, drinking.sicknessEffectKey(), drinking.sicknessAmplifier(),
                    drinking.sicknessDurationSeconds());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        recentSips.forget(event.getPlayer().getUniqueId());
    }

    private static boolean isFacingWater(Player player) {
        Block target = player.getTargetBlockExact(REACH_BLOCKS, FluidCollisionMode.ALWAYS);
        return target != null && target.getType() == Material.WATER;
    }
}
