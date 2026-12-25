package dev.example.metabolism.bukkit;

import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;

/** Players who cannot starve or eat, the dead included, should not accumulate deficiency/dehydration either. */
public final class HungerExemption {

    private HungerExemption() {
    }

    public static boolean isExempt(Player player) {
        GameMode mode = player.getGameMode();
        return player.isDead() || mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR
                || player.getWorld().getDifficulty() == Difficulty.PEACEFUL;
    }
}
