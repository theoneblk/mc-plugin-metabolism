package dev.example.metabolism.bukkit;

import dev.example.metabolism.domain.MetabolismSettings;
import dev.example.metabolism.domain.MaterialSpoilageSettings;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Checks the potion effect and attribute names in config.yml. Kept apart from
 * {@code ConfigLoader} because the game's registries only exist on a running server.
 */
public final class ConfigNames {

    private ConfigNames() {
    }

    /** @return a problem per unknown name; empty when all are valid */
    public static List<String> check(MetabolismSettings settings) {
        return check(settings,
                effect -> EffectKeys.resolve(effect) != null,
                attribute -> {
                    NamespacedKey key = vanillaKey(attribute);
                    return key != null && Registry.ATTRIBUTE.get(key) != null;
                });
    }

    static List<String> check(MetabolismSettings settings, Predicate<String> effectExists,
            Predicate<String> attributeExists) {
        List<String> errors = new ArrayList<>();
        settings.deficiency().categories().forEach((category, nutrient) -> {
            if (nutrient.enabled() && !attributeExists.test(nutrient.attributeKey())) {
                errors.add("deficiency.categories." + category + ".attribute: unknown attribute '"
                        + nutrient.attributeKey() + "'");
            }
        });
        if (settings.hydration().dehydrationEffectEnabled()) {
            checkEffect(settings.hydration().dehydrationEffectKey(), "hydration.dehydration-effect.effect",
                    effectExists, errors);
        }
        if (settings.hydration().drinking().enabled()) {
            checkEffect(settings.hydration().drinking().sicknessEffectKey(),
                    "hydration.drink-from-water.sickness.effect", effectExists, errors);
        }
        if (settings.energy().lowEnergyEffectEnabled()) {
            checkEffect(settings.energy().lowEnergyEffectKey(), "energy.low-energy-effect.effect",
                    effectExists, errors);
        }
        for (var entry : settings.spoilage().materials().entrySet()) {
            MaterialSpoilageSettings material = entry.getValue();
            if (material.negativeEffectEnabled()) {
                checkEffect(material.negativeEffectKey(),
                        "spoilage.materials." + entry.getKey() + " negative-effect", effectExists, errors);
            }
        }
        return errors;
    }

    private static void checkEffect(String effect, String path, Predicate<String> effectExists,
            List<String> errors) {
        if (!effectExists.test(effect)) {
            errors.add(path + ": unknown potion effect '" + effect + "'");
        }
    }

    /** @return the key, or {@code null} if the name has characters a key cannot contain */
    static NamespacedKey vanillaKey(String name) {
        return NamespacedKey.fromString(NamespacedKey.MINECRAFT + ":" + name.toLowerCase(Locale.ROOT));
    }
}
