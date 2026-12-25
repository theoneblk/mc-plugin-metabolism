package dev.example.metabolism.bukkit;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.potion.PotionEffectType;

/** Resolves the vanilla potion effect keys used in config.yml. */
public final class EffectKeys {

    private EffectKeys() {
    }

    /** @return the matching effect type, or {@code null} if unknown (see {@link ConfigNames}) */
    public static PotionEffectType resolve(String name) {
        NamespacedKey key = ConfigNames.vanillaKey(name);
        return key == null ? null : Registry.EFFECT.get(key);
    }
}
