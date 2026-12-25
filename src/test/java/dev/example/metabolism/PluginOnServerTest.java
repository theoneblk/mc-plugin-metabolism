package dev.example.metabolism;

import dev.example.metabolism.bukkit.DeficiencyTask;
import dev.example.metabolism.bukkit.EnergyTask;
import dev.example.metabolism.domain.NutrientCategory;
import dev.example.metabolism.storage.H2MetabolismRepository;
import dev.example.metabolism.worldcore.WorldCoreServices;
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.testing.FakeWorldCore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Difficulty;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.Crafter;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Wolf;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent.RegainReason;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.CraftingRecipe;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.inventory.ChestInventoryMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs the whole plugin, with its real config and database, on a simulated server. */
class PluginOnServerTest {

    private static final long HOUR_TICKS = 72_000;
    private static final Key HUD = new Key("metabolism", "hud");

    private ServerMock server;
    private WorldMock world;
    private MetabolismPlugin plugin;
    private PlayerMock player;
    private UUID id;
    private FakeWorldCore core;

    @BeforeEach
    void start() {
        server = MockBukkit.mock();
        world = server.addSimpleWorld("world");
        world.setDifficulty(Difficulty.NORMAL);
        core = WorldCoreServices.register(server);
        plugin = MockBukkit.load(MetabolismPlugin.class);
        player = server.addPlayer();
        id = player.getUniqueId();
    }

    @Test
    void disablesItselfWhenWorldCoreIsNotRunning() {
        // The server from start() has WorldCore; a fresh one does not. onDisable then runs on a plugin
        // that never connected, so it must not throw.
        assertDoesNotThrow(MockBukkit::unmock);
        server = MockBukkit.mock();
        server.addSimpleWorld("world");
        plugin = MockBukkit.load(MetabolismPlugin.class);
        assertFalse(plugin.isEnabled());
    }

    private void hit(Entity damager, PlayerMock victim) {
        server.getPluginManager().callEvent(new EntityDamageByEntityEvent(damager, victim,
                DamageCause.ENTITY_ATTACK, DamageSource.builder(DamageType.MOB_ATTACK).build(), 1.0));
    }

    private boolean inCombat(PlayerMock who) {
        return plugin.combatTracker().isActive(who.getUniqueId(), 60, System.currentTimeMillis());
    }

    @Test
    void anAttackByAPetIsCombatForItsOwnerAndTheVictim() {
        PlayerMock victim = server.addPlayer();
        PlayerMock bystander = server.addPlayer();
        Wolf pet = world.spawn(player.getLocation(), Wolf.class);
        pet.setOwner(player);

        hit(pet, victim);

        assertTrue(inCombat(player));
        assertTrue(inCombat(victim));
        assertFalse(inCombat(bystander));
    }

    @Test
    void hurtingYourselfIsNotCombat() {
        hit(player, player);
        assertFalse(inCombat(player));
    }

    @AfterEach
    void stop() {
        MockBukkit.unmock();
    }

    private double protein() {
        return plugin.inspectBalance(id).get(NutrientCategory.PROTEIN);
    }

    private void drain() {
        plugin.tracker().stateFor(id, 0).hydration().deplete(90, 100, 0);
        plugin.tracker().stateFor(id, 0).energy().adjust(-90, 100, 0);
    }

    private ItemStack stamped(Material food) {
        ItemStack item = new ItemStack(food);
        plugin.spoilageService().onAcquired(item, plugin.settings().spoilage(), plugin.spoilageService().now());
        return item;
    }

    private void age(int hours) {
        world.setGameTime(world.getGameTime() + hours * HOUR_TICKS);
    }

    private void eat(ItemStack food) {
        new PlayerItemConsumeEvent(player, food, EquipmentSlot.HAND).callEvent();
    }

    private static String text(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    @Test
    void theClockFoodAgesByCanBeMoved() {
        long before = plugin.spoilageService().now();
        age(1);
        assertEquals(3_600_000L, plugin.spoilageService().now() - before);
    }

    @Test
    void eatingAddsNutrients() {
        double before = protein();
        eat(new ItemStack(Material.COOKED_BEEF));
        assertEquals(before + 0.6, protein(), 1e-9);
    }

    @Test
    void preservedFoodKeepsItsAgeLastsLongerAndFeedsLess() {
        ItemStack beef = stamped(Material.BEEF);
        age(2);
        double left = plugin.spoilageService().shelfLifeLeft(beef, plugin.settings().spoilage());
        ItemStack preserved = plugin.spoilageService().preserve(beef, plugin.settings().spoilage());
        assertTrue(plugin.spoilageService().isPreserved(preserved));
        assertEquals("Preserved", text(preserved.lore().getFirst()));
        assertEquals(left, plugin.spoilageService().shelfLifeLeft(preserved, plugin.settings().spoilage()), 1e-9);

        age(3);
        assertTrue(plugin.spoilageService().isSpoiled(beef, plugin.settings().spoilage()));
        assertFalse(plugin.spoilageService().isSpoiled(preserved, plugin.settings().spoilage()));

        double before = protein();
        eat(preserved);
        assertEquals(before + 0.3 * 0.8, protein(), 1e-9);
    }

    @Test
    void preservingRecipesExistOnlyWhileThePluginRuns() {
        NamespacedKey key = new NamespacedKey(plugin, "preserve_beef");
        assertNotNull(server.getRecipe(key));
        assertTrue(player.hasDiscoveredRecipe(key));
        server.getPluginManager().disablePlugin(plugin);
        assertNull(server.getRecipe(key));
    }

    /** Crafts the food with kelp at a crafting table and returns what the table then offers. */
    private ItemStack craftWithKelp(ItemStack food) {
        Recipe recipe = server.getRecipe(new NamespacedKey(plugin, "preserve_beef"));
        ItemStack[] result = {recipe.getResult()};
        CraftingInventory table = (CraftingInventory) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {CraftingInventory.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getMatrix" -> new ItemStack[] {food, new ItemStack(Material.DRIED_KELP), null, null};
                    case "getRecipe" -> recipe;
                    case "setResult" -> result[0] = (ItemStack) args[0];
                    default -> null;
                });
        new PrepareItemCraftEvent(table, player.getOpenInventory(), false).callEvent();
        return result[0];
    }

    @Test
    void craftingWithKelpPreservesFreshFoodOnly() {
        ItemStack beef = stamped(Material.BEEF);
        age(1);
        ItemStack preserved = craftWithKelp(beef);
        assertTrue(plugin.spoilageService().isPreserved(preserved));
        assertTrue(plugin.spoilageService().shelfLifeLeft(preserved, plugin.settings().spoilage()) < 1);
        assertNull(craftWithKelp(preserved), "already preserved");
        age(6);
        assertNull(craftWithKelp(beef), "spoiled");
    }

    private CrafterCraftEvent crafterEvent(ItemStack food) {
        Block block = world.getBlockAt(0, 6, 0);
        block.setType(Material.CRAFTER);
        Crafter crafter = (Crafter) block.getState(false);
        crafter.getInventory().setItem(0, food);
        crafter.getInventory().setItem(1, new ItemStack(Material.DRIED_KELP));
        CraftingRecipe recipe = (CraftingRecipe) server.getRecipe(new NamespacedKey(plugin, "preserve_beef"));
        CrafterCraftEvent event = new CrafterCraftEvent(block, recipe, recipe.getResult());
        event.callEvent();
        return event;
    }

    @Test
    void crafterBlocksFollowTheSameRules() {
        ItemStack beef = stamped(Material.BEEF);
        age(1);
        CrafterCraftEvent event = crafterEvent(beef);
        assertFalse(event.isCancelled());
        assertTrue(plugin.spoilageService().shelfLifeLeft(event.getResult(), plugin.settings().spoilage()) < 1);
        assertTrue(crafterEvent(event.getResult()).isCancelled(), "already preserved");
        age(6);
        assertTrue(crafterEvent(beef).isCancelled(), "spoiled");
    }

    /** A player looking at water, which the simulated server cannot work out by itself. */
    private void joinFacingWater() {
        world.getBlockAt(0, 9, 0).setType(Material.WATER);
        player = new PlayerMock(server, "Drinker", UUID.randomUUID()) {
            @Override
            public Block getTargetBlockExact(int maxDistance, FluidCollisionMode fluids) {
                return fluids == FluidCollisionMode.ALWAYS ? world.getBlockAt(0, 9, 0) : null;
            }
        };
        server.addPlayer(player);
        id = player.getUniqueId();
    }

    private void clickWater(Material behind, ItemStack held) {
        world.getBlockAt(0, 8, 0).setType(behind);
        new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, held,
                world.getBlockAt(0, 8, 0), BlockFace.UP, EquipmentSlot.HAND).callEvent();
    }

    @Test
    void aSneakingPlayerDrinksFromWaterOneSipAtATime() {
        joinFacingWater();
        drain();
        clickWater(Material.STONE, null);
        assertEquals(10, plugin.inspectHydration(id), 1e-9, "standing");
        player.setSneaking(true);
        clickWater(Material.STONE, new ItemStack(Material.STICK));
        assertEquals(10, plugin.inspectHydration(id), 1e-9, "holding something");
        clickWater(Material.CHEST, null);
        assertEquals(10, plugin.inspectHydration(id), 1e-9, "opening a chest");
        clickWater(Material.STONE, null);
        clickWater(Material.STONE, null);
        assertEquals(15, plugin.inspectHydration(id), 1e-9, "the second sip is within the cooldown");
    }

    @Test
    void coldStorageStopsFoodAgingUntilItIsTakenOut() {
        ItemStack beef = stamped(Material.BEEF);
        plugin.spoilageService().pause(beef);
        age(100);
        plugin.spoilageService().markLeftStorage(beef);
        assertEquals(1.0, plugin.spoilageService().shelfLifeLeft(beef, plugin.settings().spoilage()), 1e-9);
        age(6);
        assertTrue(plugin.spoilageService().isSpoiled(beef, plugin.settings().spoilage()));
    }

    /** A hopper can drop food from cold storage into a container the player has open. */
    @Test
    void foodTakenFromStorageByAHopperAgesOnceCarried() {
        ItemStack beef = stamped(Material.BEEF);
        plugin.spoilageService().pause(beef);
        player.openInventory(server.createInventory(null, InventoryType.HOPPER));
        player.getInventory().setItem(3, beef);
        new InventoryCloseEvent(player.getOpenInventory()).callEvent();
        age(6);
        assertTrue(plugin.spoilageService().isSpoiled(
                player.getInventory().getItem(3), plugin.settings().spoilage()));
    }

    /**
     * A cold chest, open to the player. The simulated server knows neither where a chest is nor how cold
     * its block is, so the first is filled in here and the config makes the second not matter.
     */
    private Inventory openColdChest(ItemStack content) throws Exception {
        editConfig("cold-storage-needs-ice: true", "cold-storage-needs-ice: false");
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
    void aColdChestStopsFoodAgingOnlyWhileClosed() throws Exception {
        Inventory chest = openColdChest(stamped(Material.BEEF));
        player.closeInventory();
        age(100);
        player.openInventory(chest);
        assertFalse(isSpoiledIn(chest));
        age(6);
        assertTrue(isSpoiledIn(chest), "it ages again once opened");
    }

    @Test
    void aChestLeftOpenWhenTheServerStopsStillKeepsItsFood() throws Exception {
        Inventory chest = openColdChest(stamped(Material.BEEF));
        server.getPluginManager().disablePlugin(plugin);
        age(100);
        assertFalse(isSpoiledIn(chest));
    }

    /** Drinking milk clears every effect just after its consume event. */
    @Test
    void spoiledMilkDoesNotCureTheIllnessItCauses() {
        ItemStack milk = stamped(Material.MILK_BUCKET);
        age(7);
        eat(milk);
        player.clearActivePotionEffects();
        server.getScheduler().performOneTick();
        assertTrue(player.hasPotionEffect(PotionEffectType.HUNGER));
    }

    @Test
    void nothingDrainsOnTheDeathScreen() {
        player.setFoodLevel(10);
        player.setHealth(0);
        player.setSprinting(true);
        double before = protein();
        new DeficiencyTask(plugin).run();
        new EnergyTask(plugin).run();
        assertEquals(before, protein(), 1e-9);
        assertEquals(100, plugin.inspectEnergy(id), 1e-9);
    }

    @Test
    void playersAreRememberedAcrossARestart() {
        drain();
        server.getPluginManager().disablePlugin(plugin);
        server.getPluginManager().enablePlugin(plugin);
        assertEquals(10, plugin.inspectHydration(id), 1e-9);
        assertEquals(10, plugin.inspectEnergy(id), 1e-9);
    }

    @Test
    void aSliceOfCakeIsAMealButOtherHungerGainsAreNot() {
        player.setFoodLevel(10);
        double before = protein();
        new FoodLevelChangeEvent(player, 12, null).callEvent();
        assertEquals(before, protein(), 1e-9);

        eatCake();
        assertEquals(before + 0.04, protein(), 1e-9);
    }

    private void eatCake() {
        world.getBlockAt(0, 5, 0).setType(Material.CAKE);
        new PlayerInteractEvent(player, Action.RIGHT_CLICK_BLOCK, null, world.getBlockAt(0, 5, 0),
                BlockFace.UP, EquipmentSlot.HAND).callEvent();
        new FoodLevelChangeEvent(player, 12, null).callEvent();
    }

    @Test
    void selectingSpoiledFoodWarnsAtOnce() {
        player.getInventory().setItem(3, stamped(Material.BEEF));
        age(6);
        while (player.nextActionBar() != null) {
            // drop what the periodic display sent
        }
        new PlayerItemHeldEvent(player, 0, 3).callEvent();
        assertTrue(text(core.actionBar().line(HUD, id).orElse(null)).contains("Food spoiled!"));
    }

    @Test
    void respawningRestoresWaterAndEnergy() {
        drain();
        player.setHealth(0);
        player.respawn();
        assertEquals(60, plugin.inspectHydration(id), 1e-9);
        assertEquals(50, plugin.inspectEnergy(id), 1e-9);
    }

    @Test
    void nothingDrainsOnPeaceful() {
        player.setSprinting(true);
        new EnergyTask(plugin).run();
        double afterNormal = plugin.inspectEnergy(id);
        assertTrue(afterNormal < 100);
        world.setDifficulty(Difficulty.PEACEFUL);
        new EnergyTask(plugin).run();
        assertEquals(afterNormal, plugin.inspectEnergy(id), 1e-9);
    }

    @Test
    void statusSaysWhatEachNutrientDoes() {
        plugin.recordMeal(id, "COOKED_BEEF", 1.0, 0L);
        plugin.tracker().stateFor(id, 0L).deficiency().advance(NutrientCategory.FATS, true, 300, 600, 300);
        player.performCommand("metabolism status");
        List<String> lines = new ArrayList<>();
        for (Component line = player.nextComponentMessage(); line != null; line = player.nextComponentMessage()) {
            lines.add(text(line));
        }
        assertTrue(lines.contains(" - PROTEIN: +10% attack damage"), lines.toString());
        assertTrue(lines.contains(" - FATS: -10% max health"), lines.toString());
    }

    @Test
    void commandsRespectPermissions() {
        PlayerMock other = server.addPlayer("Other");
        drain();
        player.performCommand("metabolism status Other");
        assertEquals("You can only view your own.", text(player.nextComponentMessage()));
        player.performCommand("metabolism reset " + player.getName());
        assertEquals("You do not have permission to do that.", text(player.nextComponentMessage()));
        assertEquals(10, plugin.inspectHydration(id), 1e-9);

        core.putPlayer(id, player.getName());
        other.setOp(true);
        other.performCommand("metabolism reset " + player.getName());
        assertEquals(100, plugin.inspectHydration(id), 1e-9);
    }

    @Test
    void aBackupHoldsChangesThatWereNotSavedYet() throws Exception {
        eat(new ItemStack(Material.COOKED_BEEF));
        double protein = protein();
        Path folder = plugin.getDataFolder().toPath();
        CompletableFuture<?> done = core.backupParts().get("Metabolism").backUp(folder.resolve("backup.zip"));
        for (int i = 0; i < 1000 && !done.isDone(); i++) {
            server.getScheduler().performOneTick();
            Thread.sleep(5);
        }
        done.get(1, TimeUnit.SECONDS);

        Path copy = folder.resolve("copy.mv.db");
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(folder.resolve("backup.zip")))) {
            assertEquals("metabolism.mv.db", zip.getNextEntry().getName());
            Files.copy(zip, copy);
        }
        try (H2MetabolismRepository restored = new H2MetabolismRepository(folder.resolve("copy"))) {
            assertEquals(protein, restored.loadAll().get(id).balance().snapshot().get(NutrientCategory.PROTEIN), 1e-3);
        }
    }

    @Test
    void reloadingAppliesTheShippedConfigCleanly() throws Exception {
        assertEquals(List.of(), plugin.reloadSettings());
    }

    private double attackDamageChange() {
        AttributeModifier modifier = player.getAttribute(Attribute.ATTACK_DAMAGE)
                .getModifier(new NamespacedKey(plugin, "nutrient_protein"));
        return modifier == null ? 0 : modifier.getAmount();
    }

    private void starveOfProtein() {
        player.registerAttribute(Attribute.ATTACK_DAMAGE); // simulated players start without it
        plugin.tracker().stateFor(id, 0L).deficiency().advance(NutrientCategory.PROTEIN, true, 600, 600, 300);
    }

    @Test
    void joiningAppliesNutrientChangesAtOnce() {
        starveOfProtein();
        assertEquals(0, attackDamageChange(), 1e-9);
        new PlayerJoinEvent(player, Component.empty()).callEvent();
        assertEquals(-0.2, attackDamageChange(), 1e-9);
    }

    @Test
    void respawningAppliesNutrientChangesAtOnce() {
        starveOfProtein();
        player.setHealth(0);
        player.respawn();
        server.getScheduler().performOneTick();
        assertEquals(-0.2, attackDamageChange(), 1e-9);
    }

    @Test
    void reloadingLeavesNoGapInNutrientChanges() throws Exception {
        starveOfProtein();
        new DeficiencyTask(plugin).run();
        double before = attackDamageChange();
        assertTrue(before < 0);
        plugin.reloadSettings();
        assertEquals(before, attackDamageChange(), 1e-9);
    }

    @Test
    void creativePlayersGetNoNutrientChanges() throws Exception {
        starveOfProtein();
        new DeficiencyTask(plugin).run();
        player.setGameMode(GameMode.CREATIVE);
        plugin.reloadSettings();
        assertEquals(0, attackDamageChange(), 1e-9);
    }

    @Test
    void mealsDoNotCountInCreative() {
        drain();
        player.setGameMode(GameMode.CREATIVE);
        player.setFoodLevel(10);
        double before = protein();
        eatCake();
        eat(new ItemStack(Material.COOKED_BEEF));
        eat(new ItemStack(Material.POTION));
        assertEquals(before, protein(), 1e-9);
        assertEquals(10, plugin.inspectHydration(id), 1e-9);
    }

    @Test
    void aPoorDietSlowsHealingExceptOnPeaceful() {
        for (int i = 0; i < 20; i++) {
            plugin.tracker().stateFor(id, 0L).balance().decay(1, 3600, 0L);
        }
        assertTrue(healing() < 1);
        world.setDifficulty(Difficulty.PEACEFUL);
        assertEquals(1, healing(), 1e-9);
    }

    private double healing() {
        EntityRegainHealthEvent event = new EntityRegainHealthEvent(player, 1, RegainReason.SATIATED);
        event.callEvent();
        return event.getAmount();
    }

    /** A dated item would not stack with the next one, so an allay could carry only one at a time. */
    @Test
    void onlyFoodPickedUpByPlayersIsDated() {
        Item drop = world.dropItem(new Location(world, 0, 10, 0), new ItemStack(Material.BEEF));
        new EntityPickupItemEvent(world.spawn(new Location(world, 0, 10, 0), Cow.class), drop, 0).callEvent();
        assertEquals(new ItemStack(Material.BEEF), drop.getItemStack());
        new EntityPickupItemEvent(player, drop, 0).callEvent();
        assertEquals(stamped(Material.BEEF), drop.getItemStack());
    }

    private Path configFile() {
        return plugin.getDataFolder().toPath().resolve("config.yml");
    }

    private void editConfig(String from, String to) throws Exception {
        Files.writeString(configFile(), Files.readString(configFile()).replace(from, to));
        assertEquals(List.of(), plugin.reloadSettings());
    }

    @Test
    void reloadingAFileThatIsNotYamlKeepsTheOldSettings() throws Exception {
        editConfig("jump-cost: 0.01", "jump-cost: 0.5");
        Files.writeString(configFile(), "energy: [\n" + Files.readString(configFile()));
        assertThrows(ConfigException.class, plugin::reloadSettings);
        assertEquals(0.5, plugin.settings().energy().jumpCost(), 1e-9);
    }

    private List<String> foodCommand(ItemStack held) {
        player.getInventory().setItemInMainHand(held);
        player.performCommand("metabolism food");
        List<String> lines = new ArrayList<>();
        for (Component line = player.nextComponentMessage(); line != null; line = player.nextComponentMessage()) {
            lines.add(text(line));
        }
        return lines;
    }

    @Test
    void theFoodCommandCountsSpoilageAndRepetition() {
        ItemStack beef = stamped(Material.BEEF);
        assertTrue(foodCommand(beef).contains(" - PROTEIN: 0.30"));
        age(1);
        assertTrue(foodCommand(beef).toString().contains("(keeps 3.0 more hours)"));
        age(5);
        assertTrue(foodCommand(beef).contains(" - PROTEIN: 0.15"));

        assertFalse(foodCommand(beef).toString().contains("Eaten recently"));
        plugin.recordMeal(id, "BEEF", 1.0, 0L);
        assertTrue(foodCommand(beef).contains(" - Eaten recently: 60% of the nutrients, 90% of the hunger"));
    }
}
