package dev.example.metabolism.bukkit;

import dev.example.metabolism.domain.DeficiencySettings;
import dev.example.metabolism.domain.NutrientCategory;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Locale;
import java.util.Map;

/**
 * Applies each nutrient's bonus or penalty as an attribute modifier. Modifiers are transient, so
 * they are never written to the player's save file and cannot outlive the plugin.
 */
public final class NutrientModifiers {

    private final Plugin plugin;

    public NutrientModifiers(Plugin plugin) {
        this.plugin = plugin;
    }

    /** @param changes fraction of its attribute each enabled category adds or removes */
    public void apply(Player player, Map<NutrientCategory, Double> changes, DeficiencySettings settings) {
        changes.forEach((category, change) ->
                apply(player, category, settings.of(category).attributeKey(), change));
    }

    /** @param change fraction of the attribute to add or remove; {@code 0} removes the modifier */
    private void apply(Player player, NutrientCategory category, String attributeKey, double change) {
        // ConfigNames has already rejected unknown attributes.
        Attribute attribute = Registry.ATTRIBUTE.get(ConfigNames.vanillaKey(attributeKey));
        AttributeInstance instance = attribute == null ? null : player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        // Whole percents, so a slowly drifting balance does not resend attributes every time.
        double amount = Math.round(change * 100) / 100.0;
        NamespacedKey key = keyFor(category);
        AttributeModifier existing = instance.getModifier(key);
        if (existing != null) {
            if (existing.getAmount() == amount) {
                return;
            }
            instance.removeModifier(key);
        }
        if (amount != 0) {
            instance.addTransientModifier(new AttributeModifier(key, amount,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1));
        }
    }

    /** Removes everything {@link #apply} added under these settings. */
    public void clear(Player player, DeficiencySettings settings) {
        settings.categories().forEach((category, categorySettings) -> {
            if (categorySettings.enabled()) {
                apply(player, category, categorySettings.attributeKey(), 0);
            }
        });
    }

    private NamespacedKey keyFor(NutrientCategory category) {
        return new NamespacedKey(plugin, "nutrient_" + category.name().toLowerCase(Locale.ROOT));
    }
}
