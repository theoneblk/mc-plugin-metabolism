package dev.example.metabolism.bukkit;

import org.bukkit.Material;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.inventory.InventoryType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Finds names in config.yml that nothing in the game has. These are not errors, because one config may
 * be shared between game versions that do not have all the same items.
 */
public final class ConfigWarnings {

    private static final String PROFILES = "nutrition.profiles.";
    private static final String RESTORE_AMOUNTS = "hydration.restore-amounts.";
    private static final String SPOILING = "spoilage.materials.";
    private static final List<String> PER_MATERIAL = List.of(PROFILES, RESTORE_AMOUNTS, SPOILING);

    private ConfigWarnings() {
    }

    /** Options of materials, which admins may add to the ones in the jar's file. */
    public static Object example(String path, Configuration bundled) {
        if (path.equals("display.enabled")) {
            return true; // Previous name for display.action-bar.
        }
        if (path.equals("spoilage.defaults.half-life-hours") || path.startsWith(RESTORE_AMOUNTS)) {
            return 0.0;
        }
        if (path.startsWith(PROFILES)) {
            return materialExample(path.substring(PROFILES.length()), "nutrition.default-profile", bundled);
        }
        if (path.startsWith(SPOILING)) {
            return path.endsWith(".half-life-hours") ? 0.0
                    : materialExample(path.substring(SPOILING.length()), "spoilage.defaults", bundled);
        }
        return null;
    }

    /** @param path a material, or a material and one of the options in the {@code defaults} section */
    private static Object materialExample(String path, String defaults, Configuration bundled) {
        int dot = path.indexOf('.');
        return dot < 0 ? bundled : bundled.get(defaults + path.substring(dot));
    }

    public static List<String> check(ConfigurationSection config) {
        return check(config, type -> Arrays.stream(InventoryType.values())
                .anyMatch(known -> known.name().equals(type)));
    }

    static List<String> check(ConfigurationSection config, Predicate<String> inventoryTypeExists) {
        List<String> warnings = new ArrayList<>();
        for (String parent : PER_MATERIAL) {
            ConfigurationSection materials = config.getConfigurationSection(parent.substring(0, parent.length() - 1));
            if (materials != null) {
                for (String name : materials.getKeys(false)) {
                    if (Material.getMaterial(name.toUpperCase(Locale.ROOT)) == null) {
                        warnings.add(parent + name + ": unknown material");
                    }
                }
            }
        }
        for (String type : config.getStringList("spoilage.storage-inventory-types")) {
            if (!inventoryTypeExists.test(type.toUpperCase(Locale.ROOT))) {
                warnings.add("spoilage.storage-inventory-types: unknown container type '" + type + "'");
            }
        }
        checkPreservation(config, warnings);
        return warnings;
    }

    private static void checkPreservation(ConfigurationSection config, List<String> warnings) {
        String ingredient = config.getString("spoilage.preservation.ingredient");
        if (ingredient != null && Material.getMaterial(ingredient.toUpperCase(Locale.ROOT)) == null) {
            warnings.add("spoilage.preservation.ingredient: unknown material '" + ingredient + "'");
        }
        if (!config.contains("spoilage.preservation.foods", true)) {
            return; // the shipped list, which need not match an older config
        }
        ConfigurationSection spoiling = config.getConfigurationSection("spoilage.materials");
        for (String food : config.getStringList("spoilage.preservation.foods")) {
            if (spoiling == null || spoiling.getKeys(false).stream().noneMatch(food::equalsIgnoreCase)) {
                warnings.add("spoilage.preservation.foods: '" + food + "' is not listed under spoilage.materials");
            }
        }
    }
}
