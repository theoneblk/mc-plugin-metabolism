package dev.example.metabolism.bukkit;

import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.domain.CategoryDeficiencySettings;
import dev.example.metabolism.domain.MetabolismSettings;
import dev.example.metabolism.domain.NutrientCategory;
import dev.example.metabolism.domain.SpoilageSettings;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Shows water, energy, any low nutrients, and whether held food is going bad in the sidebar and action bar. */
public final class DisplayTask implements Runnable {

    private final MetabolismPlugin plugin;
    private final NamespacedKey hiddenKey;

    public DisplayTask(MetabolismPlugin plugin) {
        this.plugin = plugin;
        this.hiddenKey = new NamespacedKey(plugin, "display_hidden");
    }

    @Override
    public void run() {
        boolean enabled = plugin.settings().display().enabled();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (enabled && isShownTo(player)) {
                Component warning = warningFor(player.getInventory().getItemInMainHand());
                show(player, warning != null ? warning : warningFor(player.getInventory().getItemInOffHand()));
            } else {
                plugin.worldLink().clearHud(player);
            }
        }
    }

    /** Shows the display at once if {@code item}, which the player just selected, is bad food. */
    public void showIfBadFood(Player player, ItemStack item) {
        Component warning = plugin.settings().display().enabled() && isShownTo(player) ? warningFor(item) : null;
        if (warning != null) {
            show(player, warning);
        }
    }

    private void show(Player player, Component foodWarning) {
        List<Component> parts = partsFor(player.getUniqueId());
        if (foodWarning != null) {
            parts.add(foodWarning);
        }
        if (parts.isEmpty()) {
            plugin.worldLink().clearHud(player);
        } else {
            plugin.worldLink().updateSidebar(player.getUniqueId(),
                    plugin.settings().display().sidebar() ? parts : List.of());
            if (plugin.settings().display().actionBar()) {
                plugin.worldLink().showHud(player, Component.join(JoinConfiguration.separator(
                        Component.text("  |  ", NamedTextColor.DARK_GRAY)), parts));
            } else {
                plugin.worldLink().clearActionBar(player);
            }
        }
    }

    /** @return a note that this food is spoiled or soon will be, or {@code null} if it is fine */
    private Component warningFor(ItemStack item) {
        SpoilageSettings spoilage = plugin.settings().spoilage();
        double warnBelow = plugin.settings().display().spoilWarning();
        double left = plugin.spoilageService().shelfLifeLeft(item, spoilage);
        if (left > 0 && left >= warnBelow) {
            return null; // nearly always, so the item is read only once
        }
        if (plugin.spoilageService().isSpoiled(item, spoilage)) {
            return Component.text("Food spoiled!", NamedTextColor.RED);
        }
        return left < warnBelow ? Component.text("Food spoils soon", NamedTextColor.GOLD) : null;
    }

    private List<Component> partsFor(UUID player) {
        MetabolismSettings settings = plugin.settings();
        List<Component> parts = new ArrayList<>();
        if (settings.hydration().enabled()) {
            parts.add(level("Water", plugin.tracker().hydrationFraction(player), NamedTextColor.AQUA));
        }
        if (settings.energy().enabled()) {
            parts.add(level("Energy", plugin.tracker().energyFraction(player),
                    NamedTextColor.YELLOW));
        }
        List<String> low = new ArrayList<>();
        Map<NutrientCategory, Double> balance = plugin.inspectBalance(player);
        for (NutrientCategory category : NutrientCategory.values()) {
            CategoryDeficiencySettings nutrient = settings.deficiency().of(category);
            if (nutrient != null && nutrient.enabled() && balance.get(category) < nutrient.threshold()) {
                low.add(category.name().toLowerCase(Locale.ROOT));
            }
        }
        if (!low.isEmpty()) {
            parts.add(Component.text("Low: " + String.join(", ", low), NamedTextColor.RED));
        }
        return parts;
    }

    private static Component level(String name, double fraction, NamedTextColor color) {
        return Component.text(name + " " + Math.round(fraction * 100) + "%",
                fraction < 0.3 ? NamedTextColor.RED : color);
    }

    private boolean isShownTo(Player player) {
        return !HungerExemption.isExempt(player) && !isHidden(player);
    }

    private boolean isHidden(Player player) {
        return player.getPersistentDataContainer().has(hiddenKey, PersistentDataType.BYTE);
    }

    /** @return whether the display is shown after the change; remembered across sessions */
    public boolean toggle(Player player) {
        if (isHidden(player)) {
            player.getPersistentDataContainer().remove(hiddenKey);
            return true;
        }
        player.getPersistentDataContainer().set(hiddenKey, PersistentDataType.BYTE, (byte) 1);
        plugin.worldLink().clearHud(player);
        return false;
    }
}
