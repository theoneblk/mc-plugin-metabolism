package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.bukkit.HungerExemption;
import dev.example.metabolism.domain.EnergyPolicy;
import dev.example.metabolism.domain.EnergySettings;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ClockTimeSkipEvent;
import org.bukkit.event.world.TimeSkipEvent;

import java.util.UUID;

/** Credits a skipped night's rest, which takes only seconds of real time, to everyone in bed. */
public final class SleepListener implements Listener {

    private final MetabolismPlugin plugin;

    public SleepListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onNightSkipped(TimeSkipEvent event) {
        EnergySettings settings = plugin.settings().energy();
        if (!settings.enabled() || event.getSkipReason() != ClockTimeSkipEvent.SkipReason.NIGHT_SKIP) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Player player : event.getWorld().getPlayers()) {
            if (!player.isSleeping() || HungerExemption.isExempt(player)) {
                continue;
            }
            UUID id = player.getUniqueId();
            plugin.tracker().stateFor(id, now).energy().adjust(EnergyPolicy.nightRecovery(settings,
                    plugin.tracker().nutritionFraction(id), plugin.tracker().hydrationFraction(id)),
                    settings.max(), now);
        }
    }
}
