package dev.example.metabolism.command;

import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.domain.NutrientCategory;
import dev.example.metabolism.domain.NutritionProfile;
import dev.example.metabolism.domain.SpoilageSettings;
import dev.example.worldcore.api.Commands;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class MetabolismCommand implements CommandExecutor, TabCompleter {

    /** Needed, on top of metabolism.balance, to view someone else. */
    private static final String OTHERS = "metabolism.balance.others";

    private final MetabolismPlugin plugin;

    public MetabolismCommand(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "balance";
        switch (sub) {
            case "balance" -> balance(sender, args);
            case "status" -> status(sender, args);
            case "food" -> food(sender);
            case "display" -> display(sender);
            case "reset" -> reset(sender, args);
            case "reload" -> reload(sender);
            default -> Commands.error(sender, "Usage: /metabolism [balance <player>|status <player>|food|display"
                            + "|reset <player>|reload]");
        }
        return true;
    }

    private void balance(CommandSender sender, String[] args) {
        UUID target = resolveTarget(sender, args);
        if (target == null) {
            return;
        }
        Map<NutrientCategory, Double> balance = plugin.inspectBalance(target);
        Commands.success(sender, "Dietary balance for " + plugin.worldLink().nameOf(target) + ":");
        for (NutrientCategory category : NutrientCategory.values()) {
            Commands.info(sender, " - " + category + ": "
                    + String.format(Locale.ROOT, "%.2f", balance.get(category)));
        }
    }

    private void status(CommandSender sender, String[] args) {
        UUID target = resolveTarget(sender, args);
        if (target == null) {
            return;
        }
        Commands.success(sender, "Status for " + plugin.worldLink().nameOf(target) + ":");
        if (plugin.settings().hydration().enabled()) {
            Commands.reply(sender, String.format(Locale.ROOT, " - Hydration: %.1f / %.1f",
                    plugin.inspectHydration(target), plugin.settings().hydration().max()), NamedTextColor.AQUA);
        }
        if (plugin.settings().energy().enabled()) {
            Commands.warn(sender, String.format(Locale.ROOT, " - Energy: %.1f / %.1f",
                    plugin.inspectEnergy(target), plugin.settings().energy().max()));
        }
        plugin.tracker().inspectChanges(target).forEach((category, change) -> {
            long percent = Math.round(change * 100); // as applied, see NutrientModifiers
            if (percent != 0) {
                String attribute = plugin.settings().deficiency().of(category).attributeKey().replace('_', ' ');
                Commands.reply(sender, String.format(Locale.ROOT, " - %s: %+d%% %s",
                        category, percent, attribute), percent < 0 ? NamedTextColor.RED : NamedTextColor.GREEN);
            }
        });
    }

    private UUID resolveTarget(CommandSender sender, String[] args) {
        if (!Commands.allowed(sender, "metabolism.balance")) {
            return null;
        }
        if (args.length > 1) {
            if (sender instanceof Player player && player.getName().equalsIgnoreCase(args[1])) {
                return player.getUniqueId();
            }
            if (!sender.hasPermission(OTHERS)) {
                Commands.error(sender, "You can only view your own.");
                return null;
            }
            return knownPlayer(sender, args[1]);
        } else if (sender instanceof Player player) {
            return player.getUniqueId();
        } else {
            Commands.error(sender, "Specify a player: /metabolism <balance|status> <player>");
            return null;
        }
    }

    private UUID knownPlayer(CommandSender sender, String name) {
        UUID found = plugin.worldLink().playerId(name).orElse(null);
        if (found == null) {
            Commands.error(sender, "No known player named " + name + ".");
        }
        return found;
    }

    /** Describes the food in the player's hand: what it gives, how fresh it is, and any penalty for repeating it. */
    private void food(CommandSender sender) {
        Player player = Commands.player(sender);
        if (player == null) {
            return;
        }
        ItemStack item = player.getInventory().getItemInMainHand();
        String material = item.getType().name();
        double water = plugin.settings().hydration().enabled()
                ? plugin.settings().hydration().restoreAmountFor(material) : 0;
        boolean cake = item.getType() == Material.CAKE; // eaten as a block, so not itself edible
        if (!item.getType().isEdible() && !cake && water <= 0) {
            Commands.error(sender, "Hold a food or drink first.");
            return;
        }
        Commands.success(sender, material.toLowerCase(Locale.ROOT).replace('_', ' ')
                        + (cake ? " (per slice):" : ":"));
        NutritionProfile profile = plugin.settings().registry().lookup(material);
        double share = plugin.spoilageService().nutritionMultiplier(item, plugin.settings().spoilage());
        for (NutrientCategory category : NutrientCategory.values()) {
            if (profile.value(category) > 0) {
                Commands.info(sender, String.format(Locale.ROOT, " - %s: %.2f",
                        category, profile.value(category) * share));
            }
        }
        if (water > 0) {
            Commands.reply(sender, String.format(Locale.ROOT, " - Water: %.0f", water), NamedTextColor.AQUA);
        }
        double variety = plugin.tracker().varietyMultiplier(player.getUniqueId(), material);
        double hunger = plugin.tracker().hungerMultiplier(player.getUniqueId(), material);
        if (variety < 1 || hunger < 1) {
            Commands.reply(sender, String.format(Locale.ROOT,
                    " - Eaten recently: %.0f%% of the nutrients, %.0f%% of the hunger", variety * 100, hunger * 100), NamedTextColor.GOLD);
        }
        SpoilageSettings spoilage = plugin.settings().spoilage();
        if (spoilage.enabled() && spoilage.of(material) != null) {
            if (plugin.spoilageService().isSpoiled(item, spoilage)) {
                Commands.error(sender, " - Spoiled");
            } else {
                double hours = plugin.spoilageService().hoursLeft(item, spoilage);
                Commands.success(sender, String.format(Locale.ROOT, " - Freshness: %.0f%%",
                        100 * plugin.spoilageService().shelfLifeLeft(item, spoilage))
                        + (Double.isFinite(hours) ? String.format(Locale.ROOT, " (keeps %.1f more hours)", hours) : ""));
            }
        }
    }

    private void display(CommandSender sender) {
        Player player = Commands.player(sender);
        if (player == null) {
            return;
        }
        if (!plugin.settings().display().enabled()) {
            Commands.error(sender, "The display is turned off on this server.");
            return;
        }
        boolean shown = plugin.displayTask().toggle(player);
        Commands.success(sender, "Metabolism display " + (shown ? "shown." : "hidden."));
    }

    /** Always names its target, so an admin cannot wipe their own state by leaving the name out. */
    private void reset(CommandSender sender, String[] args) {
        if (!Commands.allowed(sender, "metabolism.admin")) {
            return;
        }
        if (args.length < 2) {
            Commands.error(sender, "Specify a player: /metabolism reset <player>");
            return;
        }
        UUID target = knownPlayer(sender, args[1]);
        if (target != null) {
            plugin.resetPlayer(target);
            Commands.success(sender, "Reset the metabolism of " + plugin.worldLink().nameOf(target) + ".");
        }
    }

    private void reload(CommandSender sender) {
        if (Commands.allowed(sender, "metabolism.admin")) {
            Commands.reload(sender, plugin::reloadSettings);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias,
            String[] args) {
        if (args.length == 1) {
            return Commands.complete(subcommandsFor(sender), args[0]);
        }
        boolean takesPlayer = args.length == 2 && switch (args[0].toLowerCase(Locale.ROOT)) {
            case "balance", "status" -> sender.hasPermission("metabolism.balance") && sender.hasPermission(OTHERS);
            case "reset" -> sender.hasPermission("metabolism.admin");
            default -> false;
        };
        return takesPlayer ? null : List.of(); // null: Bukkit suggests online player names
    }

    private static List<String> subcommandsFor(CommandSender sender) {
        List<String> names = new ArrayList<>();
        if (sender.hasPermission("metabolism.balance")) {
            names.addAll(List.of("balance", "status"));
        }
        names.addAll(List.of("food", "display"));
        if (sender.hasPermission("metabolism.admin")) {
            names.addAll(List.of("reset", "reload"));
        }
        return names;
    }
}
