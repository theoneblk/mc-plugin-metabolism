package dev.example.metabolism.worldcore;

import net.kyori.adventure.text.format.NamedTextColor;
import java.util.List;
import dev.example.worldcore.api.ApiVersion;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.PluginLink;
import dev.example.worldcore.api.WorldCore;
import net.kyori.adventure.text.Component;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.OptionalDouble;
import java.util.UUID;

/**
 * The WorldCore-backed parts Metabolism uses: seasonal temperature, the shared action bar and
 * player names.
 *
 * <p>A WorldCore failure is logged once per kind and then treated as if no plugin provided a temperature,
 * so it never stops Metabolism.
 */
public final class WorldLink extends PluginLink {

    private static final Key HUD = new Key("metabolism", "hud");

    private WorldLink(Plugin plugin, WorldCore core) {
        super(plugin, core);
    }

    /**
     * Connects to WorldCore, which {@code depend} in plugin.yml enables first.
     *
     * @param plugin this plugin
     * @return the link
     * @throws IllegalStateException if WorldCore did not start or its API
     *     version is incompatible
     */
    public static WorldLink connect(Plugin plugin) {
        WorldCore service = WorldCore.connect(plugin, ApiVersion.CURRENT);
        return new WorldLink(plugin, service);
    }

    /**
     * @param block the block whose temperature is wanted
     * @return the temperature at the block, seasonal when WorldCore provides it
     */
    public double temperature(Block block) {
        OptionalDouble seasonal = failures.get("read the seasonal temperature",
                () -> core.query(WorldCore.TEMPERATURE, block.getWorld().getUID(),
                        block.getX(), block.getY(), block.getZ()), OptionalDouble.empty());
        return seasonal.isPresent() ? seasonal.getAsDouble() : block.getTemperature();
    }

    /**
     * Shows the display line to a player. It stays until it is replaced or ended.
     *
     * @param player the player to show it to
     * @param text the line
     */
    public void showHud(Player player, Component text) {
        failures.run("show the HUD", () -> core.actionBar().setLine(HUD, player.getUniqueId(), text));
    }

    /**
     * Clears the display line for a player it is no longer shown to.
     *
     * @param player the player
     */
    public void clearHud(Player player) {
        updateSidebar(player.getUniqueId(), List.of());
        clearActionBar(player);
    }

    public void clearActionBar(Player player) {
        failures.run("clear the HUD", () -> core.actionBar().clearLine(HUD, player.getUniqueId()));
    }

    /** Shows the plugin's lines, or nothing if there are none. */
    public void updateSidebar(UUID player, List<Component> lines) {
        showSection(HUD, player, Component.text("Metabolism", NamedTextColor.GOLD), lines);
    }
}
