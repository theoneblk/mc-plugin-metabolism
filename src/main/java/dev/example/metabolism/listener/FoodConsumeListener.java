package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.bukkit.HungerExemption;
import dev.example.metabolism.bukkit.TimedEffects;
import dev.example.metabolism.domain.MaterialSpoilageSettings;
import dev.example.metabolism.domain.SpoilageSettings;
import dev.example.metabolism.domain.VarietyPolicy;
import dev.example.worldcore.api.Notice;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class FoodConsumeListener implements Listener {

    private final MetabolismPlugin plugin;
    /** Hunger multiplier of the meal being eaten, between its consume and food-level events. */
    private final Map<UUID, Double> pendingHunger = new HashMap<>();

    public FoodConsumeListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    /** Runs last and only for meals that really happen, so a cancelled one never counts. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        if (HungerExemption.isExempt(player)) {
            pendingHunger.remove(id); // may be left from an earlier drink, and must not scale this meal
            return;
        }
        ItemStack item = event.getItem();
        String food = item.getType().name();
        SpoilageSettings spoilage = plugin.settings().spoilage();
        long now = System.currentTimeMillis();

        if (plugin.spoilageService().isSpoiled(item, spoilage)) {
            sufferSpoiledFood(player, spoilage.of(food));
        }
        pendingHunger.put(id, plugin.spoilageService().spoiledMultiplier(item, spoilage)
                * plugin.tracker().hungerMultiplier(id, food));
        plugin.recordMeal(id, food, plugin.spoilageService().nutritionMultiplier(item, spoilage), now);
        plugin.tracker().drink(id, food, now);
    }

    /** Makes repeated or spoiled food restore less hunger and saturation. Fires right after the meal. */
    @EventHandler(ignoreCancelled = true)
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (event.getItem() == null) {
            return; // ordinary hunger loss, not a meal
        }
        Double multiplier = pendingHunger.remove(event.getEntity().getUniqueId());
        if (multiplier != null && multiplier < 1.0 && event.getEntity() instanceof Player player) {
            int before = event.getEntity().getFoodLevel();
            event.setFoodLevel(before
                    + VarietyPolicy.scaledHungerGain(event.getFoodLevel() - before, multiplier));
            // The server adds saturation right after this event and offers no event for it.
            float saturationBefore = player.getSaturation();
            plugin.getServer().getScheduler().runTask(plugin, () -> player.setSaturation(
                    VarietyPolicy.scaledSaturation(saturationBefore, player.getSaturation(), multiplier)));
        }
    }

    /** Drinks and some foods never fire a food-level event, so their entry would otherwise stay. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingHunger.remove(event.getPlayer().getUniqueId());
    }

    private void sufferSpoiledFood(Player player, MaterialSpoilageSettings material) {
        plugin.worldLink().publish(Notice.answer(player)
                .chat(Component.text("That food had spoiled.", NamedTextColor.RED)));
        if (material.negativeEffectEnabled()) {
            // Next tick, as the meal has yet to take effect: milk would cure the illness it just caused.
            plugin.getServer().getScheduler().runTask(plugin, () -> TimedEffects.give(player,
                    material.negativeEffectKey(), material.negativeEffectAmplifier(),
                    material.negativeEffectDurationSeconds()));
        }
    }
}
