package dev.example.metabolism.bukkit;

import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Applies a recurring task's potion effect for two evaluation intervals, so it never lapses between them.
 *
 * <p>Effects are never removed explicitly: one that is no longer renewed simply runs out.
 * Several tasks (and vanilla, and other plugins) can share an effect type, so removing it
 * here could cancel an effect this task never applied.
 */
public final class TimedEffects {

    private TimedEffects() {
    }

    /** @param amplifier negative means no effect is due, leaving the player untouched */
    static void renew(Player player, String effectKey, int amplifier, double intervalSeconds) {
        if (amplifier >= 0) {
            give(player, effectKey, amplifier, intervalSeconds * 2);
        }
    }

    /** Applies the effect named in config.yml; ConfigNames has already rejected unknown names. */
    public static void give(Player player, String effectKey, int amplifier, double seconds) {
        PotionEffectType type = EffectKeys.resolve(effectKey);
        if (type != null) {
            player.addPotionEffect(new PotionEffect(type, (int) Math.round(seconds * 20), amplifier));
        }
    }
}
