package dev.example.metabolism.worldcore;

import net.kyori.adventure.text.format.NamedTextColor;
import java.util.List;
import dev.example.worldcore.api.ApiVersion;
import dev.example.worldcore.api.Attackers;
import dev.example.worldcore.api.BackupPart;
import dev.example.worldcore.api.FailureLog;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.Notice;
import dev.example.worldcore.api.WorldCore;
import net.kyori.adventure.text.Component;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * The WorldCore-backed parts Metabolism uses: seasonal temperature, the shared action bar and
 * player names.
 *
 * <p>A WorldCore failure is logged once per kind and then treated as if SeasonCycle were absent,
 * so it never stops Metabolism.
 */
public final class WorldLink {

    /** Written by SeasonCycle; empty when SeasonCycle is absent or its query is not registered. */
    private static final Key SEASON_TEMPERATURE = new Key("seasoncycle", "temperature");
    private static final Key HUD = new Key("metabolism", "hud");

    private final WorldCore core;
    private final FailureLog failures;

    private WorldLink(WorldCore core, Logger logger) {
        this.core = core;
        this.failures = new FailureLog(logger);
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
        return new WorldLink(service, plugin.getLogger());
    }

    /**
     * @param block the block whose temperature is wanted
     * @return the temperature at the block, seasonal when WorldCore provides it
     */
    public double temperature(Block block) {
        OptionalDouble seasonal = failures.get("read the seasonal temperature",
                () -> core.query(SEASON_TEMPERATURE, block.getWorld().getUID(),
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

    /** Who is behind damage, a kill or an explosion. */
    public Attackers attackers() {
        return core.attackers();
    }

    /** The name a player last joined with, or their id if it is not known. */
    public String nameOf(UUID player) {
        return core.playerName(player).orElseGet(player::toString);
    }

    /** Finds a player who has joined this server, ignoring case. */
    public Optional<UUID> playerId(String name) {
        return core.playerId(name);
    }

    /** Adds the plugin's database to WorldCore's backups. */
    public void includeInBackup(Plugin plugin, BackupPart part) {
        core.includeInBackup(plugin, part);
    }

    /** Tells players something; WorldCore decides who sees it. */
    public void publish(Notice notice) {
        failures.run("publish a notice", () -> core.publish(notice));
    }

    public void updateSidebar(UUID player, List<Component> lines) {
        failures.run("update the sidebar", () -> {
            if (lines.isEmpty()) {
                core.sidebar().clearSection(HUD, player);
            } else {
                core.sidebar().setSection(HUD, player, Component.text("Metabolism", NamedTextColor.GOLD), lines);
            }
        });
    }
}
