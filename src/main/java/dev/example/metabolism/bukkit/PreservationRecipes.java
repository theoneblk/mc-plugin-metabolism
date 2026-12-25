package dev.example.metabolism.bukkit;

import dev.example.metabolism.domain.PreservationSettings;
import dev.example.metabolism.domain.SpoilageSettings;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.plugin.Plugin;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The recipes that preserve food, one per food. Their result is only a preview for the recipe book:
 * {@code PreservationListener} replaces it with the food actually used, so its age carries over.
 */
public final class PreservationRecipes {

    /** Crafting with these gives the bucket or bottle back, so preserving them would duplicate it. */
    private static final Set<Material> LEAVES_CONTAINER = Set.of(Material.MILK_BUCKET, Material.HONEY_BOTTLE);

    private final Plugin plugin;
    private final SpoilageService spoilage;
    private final Set<NamespacedKey> registered = new LinkedHashSet<>();

    public PreservationRecipes(Plugin plugin, SpoilageService spoilage) {
        this.plugin = plugin;
        this.spoilage = spoilage;
    }

    /** Replaces the registered recipes with those these settings ask for. */
    public void update(SpoilageSettings settings) {
        removeAll();
        PreservationSettings preservation = settings.preservation();
        Material ingredient = itemNamed(preservation.ingredient());
        if (settings.enabled() && preservation.enabled() && ingredient != null) {
            for (String food : preservation.foods()) {
                Material material = itemNamed(food);
                if (material != null && material != ingredient && settings.of(food) != null) {
                    register(material, ingredient);
                }
            }
        }
        plugin.getServer().updateRecipes();
        plugin.getServer().getOnlinePlayers().forEach(this::discover);
    }

    /** Call when the plugin stops, or the recipes would outlive the code that ages their result. */
    public void removeAll() {
        registered.forEach(plugin.getServer()::removeRecipe);
        registered.clear();
    }

    private void register(Material food, Material ingredient) {
        if (LEAVES_CONTAINER.contains(food)) {
            plugin.getLogger().warning("config.yml: spoilage.preservation.foods: " + food
                    + " leaves its container behind and cannot be preserved");
            return;
        }
        NamespacedKey key = new NamespacedKey(plugin, "preserve_" + food.name().toLowerCase(Locale.ROOT));
        ShapelessRecipe recipe = new ShapelessRecipe(key, spoilage.preservedPreview(food));
        recipe.addIngredient(food);
        recipe.addIngredient(ingredient);
        plugin.getServer().removeRecipe(key);
        if (plugin.getServer().addRecipe(recipe)) {
            registered.add(key);
        }
    }

    /** Shows the recipes in a player's recipe book. */
    public void discover(Player player) {
        player.discoverRecipes(registered);
    }

    public boolean contains(Recipe recipe) {
        return recipe instanceof Keyed keyed && registered.contains(keyed.getKey());
    }

    private static Material itemNamed(String name) {
        Material material = Material.getMaterial(name);
        return material != null && material.isItem() ? material : null;
    }
}
