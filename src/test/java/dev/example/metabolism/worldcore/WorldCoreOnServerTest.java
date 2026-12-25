package dev.example.metabolism.worldcore;

import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.bukkit.HydrationTask;
import dev.example.metabolism.listener.StorageListener;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.testing.FakeWorldCore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.inventory.ChestInventoryMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalDouble;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The whole plugin with WorldCore and SeasonCycle installed: the season reaches cold storage, thirst and the HUD. */
class WorldCoreOnServerTest {

    private static final long HOUR_TICKS = 72_000;
    private static final Key TEMPERATURE = new Key("seasoncycle", "temperature");
    private static final Key HUD = new Key("metabolism", "hud");
    private static final Path CONFIG_NAME = Path.of("config.yml");

    private ServerMock server;
    private WorldMock world;
    private FakeWorldCore core;
    private MetabolismPlugin plugin;
    private PlayerMock player;
    private UUID id;
    /** What the SeasonCycle query returns; empty means no value. */
    private OptionalDouble season = OptionalDouble.empty();

    @BeforeEach
    void start() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("world");
        world.setDifficulty(Difficulty.NORMAL);
        Plugin seasonCycle = MockBukkit.createMockPlugin("SeasonCycle");
        core = WorldCoreServices.register(server);
        core.claim(seasonCycle).registerQuery(TEMPERATURE, (w, x, y, z) -> season);
        plugin = MockBukkit.load(MetabolismPlugin.class);
        player = server.addPlayer();
        id = player.getUniqueId();
    }

    @AfterEach
    void stop() {
        MockBukkit.unmock();
    }

    private static String text(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private Component hud() {
        return core.actionBar().line(HUD, id).orElse(null);
    }

    private void age(int hours) {
        world.setGameTime(world.getGameTime() + hours * HOUR_TICKS);
    }

    private ItemStack stamped(Material food) {
        ItemStack item = new ItemStack(food);
        plugin.spoilageService().onAcquired(item, plugin.settings().spoilage(), plugin.spoilageService().now());
        return item;
    }

    private void drain() {
        plugin.tracker().stateFor(id, 0).hydration().deplete(90, 100, 0);
    }

    private void editConfig(String from, String to) throws Exception {
        Path file = plugin.getDataFolder().toPath().resolve(CONFIG_NAME);
        Files.writeString(file, Files.readString(file).replace(from, to));
        assertEquals(List.of(), plugin.reloadSettings());
    }

    /** A chest with no ice around it, so only the season can make it cold. */
    private Inventory chestOpened(ItemStack content) {
        Block block = world.getBlockAt(0, 7, 0);
        block.setType(Material.CHEST);
        Chest state = (Chest) block.getState(false);
        Inventory chest = new ChestInventoryMock(state, 27) {
            @Override
            public InventoryHolder getHolder(boolean useSnapshot) {
                return state;
            }

            @Override
            public Location getLocation() {
                return block.getLocation();
            }
        };
        chest.setItem(0, content);
        player.openInventory(chest);
        return chest;
    }

    private boolean isSpoiledIn(Inventory chest) {
        return plugin.spoilageService().isSpoiled(chest.getItem(0), plugin.settings().spoilage());
    }

    @Test
    void theLinkIsConnectedWhenWorldCoreRuns() {
        assertNotNull(plugin.worldLink());
    }

    private double shelfLife(ItemStack food) {
        return plugin.spoilageService().shelfLifeLeft(food, plugin.settings().spoilage());
    }

    /** Whether StorageListener calls the container at this location cold. Private there, so read by reflection. */
    private boolean coldAt(Location location) throws ReflectiveOperationException {
        Method isCold = StorageListener.class.getDeclaredMethod("isCold", Location.class);
        isCold.setAccessible(true);
        return (boolean) isCold.invoke(new StorageListener(plugin), location);
    }

    @Test
    void aWinterSeasonMakesAChestColdAndASummerOneNot() throws ReflectiveOperationException {
        Location chest = new Location(world, 0, 7, 0);
        season = OptionalDouble.of(0.0);
        assertTrue(coldAt(chest), "a winter chest is cold");
        season = OptionalDouble.of(0.9);
        assertFalse(coldAt(chest), "a summer chest is not");
    }

    @Test
    void aWinterChestPausesItsFood() {
        season = OptionalDouble.of(0.0);
        Inventory chest = chestOpened(stamped(Material.BEEF));
        double before = shelfLife(chest.getItem(0));
        player.closeInventory();
        age(100);
        assertEquals(before, shelfLife(chest.getItem(0)), 1e-9, "a winter chest pauses the food");
        player.openInventory(chest);
        assertFalse(isSpoiledIn(chest));
        age(6);
        assertTrue(isSpoiledIn(chest), "it ages again once opened");
        player.closeInventory();
    }

    private double hydrationLostAt(double temperature) {
        season = OptionalDouble.of(temperature);
        double before = plugin.inspectHydration(id);
        new HydrationTask(plugin).run();
        return before - plugin.inspectHydration(id);
    }

    @Test
    void thirstFollowsTheSeasonalTemperature() {
        assertTrue(hydrationLostAt(2.0) > hydrationLostAt(0.0));
    }

    @Test
    void theHudIsALineThatIsUpdatedWhileShown() {
        plugin.displayTask().run();
        Component first = hud();
        assertTrue(text(first).contains("Water"));
        drain();
        plugin.displayTask().run();
        assertNotEquals(text(first), text(hud()), "the line is replaced, not stacked");
    }

    @Test
    void theHudEndsWhenThePlayerBecomesExempt() {
        plugin.displayTask().run();
        assertNotNull(hud());
        player.setGameMode(GameMode.CREATIVE);
        plugin.displayTask().run();
        assertNull(hud());
    }

    @Test
    void theHudEndsWhenThePlayerHidesIt() {
        plugin.displayTask().run();
        assertFalse(plugin.displayTask().toggle(player));
        assertNull(hud());
    }

    @Test
    void theHudEndsWhenTheActionBarIsDisabled() throws Exception {
        plugin.displayTask().run();
        assertNotNull(hud());
        editConfig("action-bar: true", "action-bar: false");
        plugin.displayTask().run();
        assertNull(hud());
    }
}
