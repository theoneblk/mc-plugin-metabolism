package dev.example.metabolism.listener;

import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.bukkit.HungerExemption;
import dev.example.metabolism.domain.EnergySettings;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;

/** Makes breaking blocks and jumping cost energy. */
public final class ExertionListener implements Listener {

    private final MetabolismPlugin plugin;

    public ExertionListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    /** Only notes that the player is mining: the cost is by time, so fast tools are not punished. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        plugin.miningTracker().mark(event.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJump(PlayerJumpEvent event) {
        EnergySettings settings = plugin.settings().energy();
        Player player = event.getPlayer();
        if (!settings.enabled() || HungerExemption.isExempt(player)) {
            return;
        }
        long now = System.currentTimeMillis();
        plugin.tracker().stateFor(player.getUniqueId(), now).energy()
                .adjust(-settings.jumpCost(), settings.max(), now);
    }
}
