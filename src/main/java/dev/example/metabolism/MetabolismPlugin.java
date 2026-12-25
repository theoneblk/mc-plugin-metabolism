package dev.example.metabolism;

import dev.example.metabolism.bukkit.ActivityTracker;
import dev.example.metabolism.bukkit.ConfigNames;
import dev.example.metabolism.bukkit.ConfigWarnings;
import dev.example.metabolism.bukkit.DeficiencyTask;
import dev.example.metabolism.bukkit.DisplayTask;
import dev.example.metabolism.bukkit.EnergyTask;
import dev.example.metabolism.bukkit.HungerExemption;
import dev.example.metabolism.bukkit.HydrationTask;
import dev.example.metabolism.bukkit.NutrientModifiers;
import dev.example.metabolism.bukkit.PreservationRecipes;
import dev.example.metabolism.bukkit.SpoilageService;
import dev.example.metabolism.command.MetabolismCommand;
import dev.example.metabolism.config.ConfigLoader;
import dev.example.metabolism.domain.DeficiencySettings;
import dev.example.metabolism.domain.MetabolismSettings;
import dev.example.metabolism.domain.NutrientCategory;
import dev.example.metabolism.domain.PlayerState;
import dev.example.metabolism.listener.StorageListener;
import dev.example.metabolism.listener.CakeListener;
import dev.example.metabolism.listener.CombatListener;
import dev.example.metabolism.listener.ExertionListener;
import dev.example.metabolism.listener.FoodConsumeListener;
import dev.example.metabolism.listener.HeldFoodListener;
import dev.example.metabolism.listener.PreservationListener;
import dev.example.metabolism.listener.RegenerationListener;
import dev.example.metabolism.listener.RespawnListener;
import dev.example.metabolism.listener.SessionListener;
import dev.example.metabolism.listener.SleepListener;
import dev.example.metabolism.listener.SpoilageAcquisitionListener;
import dev.example.metabolism.listener.SpoiledIngredientListener;
import dev.example.metabolism.listener.WaterDrinkListener;
import dev.example.metabolism.service.MetabolismTracker;
import dev.example.metabolism.storage.H2MetabolismRepository;
import dev.example.metabolism.storage.MetabolismRepository;
import dev.example.metabolism.worldcore.WorldLink;
import dev.example.worldcore.api.BatchSaver;
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.ConfigFile;
import dev.example.worldcore.api.Database;
import dev.example.worldcore.api.SaveQueue;
import dev.example.worldcore.api.StorageException;
import dev.example.worldcore.api.WorldCore;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Not final only because MockBukkit subclasses it in tests. */
public class MetabolismPlugin extends JavaPlugin {

    /** How often per-player state is written to disk between startup and shutdown. */
    /** How often nutrients, hydration and energy change. Rates and effects are scaled to it. */
    public static final int EVALUATION_SECONDS = 10;
    /** The action bar fades after about 3 seconds, so this must stay below that. */
    private static final long DISPLAY_INTERVAL_TICKS = 40L;
    private static final long AUTOSAVE_INTERVAL_TICKS = 20L * 60 * 5;

    private static final long SHUTDOWN_WAIT_SECONDS = 30;

    private BatchSaver<Map<UUID, PlayerState>> saver;
    private MetabolismTracker tracker;
    /** {@code null} while storage is closed. */
    private MetabolismRepository repository;
    private SpoilageService spoilageService;
    private PreservationRecipes preservationRecipes;
    private NutrientModifiers nutrientModifiers;
    private DisplayTask displayTask;
    private StorageListener storageListener;
    /** Connected first in onEnable; {@code null} until then. */
    private WorldLink worldLink;
    private final ActivityTracker combatTracker = new ActivityTracker();
    private final ActivityTracker miningTracker = new ActivityTracker();
    private final List<BukkitTask> evaluationTasks = new ArrayList<>();
    private BukkitTask autosaveTask;

    @Override
    public void onEnable() {
        worldLink = WorldCore.connectOrDisable(this, () -> WorldLink.connect(this));
        if (worldLink == null) {
            return;
        }

        MetabolismSettings settings = ConfigFile.loadOrDisable(this, this::loadSettings);
        if (settings == null) {
            return;
        }

        tracker = new MetabolismTracker(settings);
        spoilageService = new SpoilageService(this);
        preservationRecipes = new PreservationRecipes(this, spoilageService);
        nutrientModifiers = new NutrientModifiers(this);
        displayTask = new DisplayTask(this);
        storageListener = new StorageListener(this);

        try {
            repository = new H2MetabolismRepository(Database.fileFor(this));
            // Blocking read is acceptable here: this runs once, before any listener
            // or command can touch the main thread.
            repository.loadAll().forEach(tracker::restore);
            saver = new BatchSaver<>(this, new SaveQueue(this), "player states", new Changes());
        } catch (StorageException e) {
            getLogger().severe("Could not start storage: " + e.getMessage());
            if (repository != null) {
                repository.close();
                repository = null;
            }
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        registerListeners();
        preservationRecipes.update(settings.spoilage());
        // Only non-empty after /reload, which sends no join or open events.
        for (Player player : getServer().getOnlinePlayers()) {
            spoilageService.resumeCarried(player);
            withOpenContainer(player, storageListener::endStays);
        }
        scheduleEvaluations();
        scheduleAutosave();
        worldLink.includeInBackup(file -> saver.saveThen(() -> repository.backUpTo(file)));

        PluginCommand command = getCommand("metabolism");
        if (command != null) {
            MetabolismCommand handler = new MetabolismCommand(this);
            command.setExecutor(handler);
            command.setTabCompleter(handler);
        }

        getLogger().info("Metabolism enabled. Tracking " + tracker.all().size() + " player state(s).");
    }

    private ConfigFile.Loaded<MetabolismSettings> loadSettings() throws ConfigException {
        return ConfigFile.load(this, ConfigWarnings::example, (config, warnings) -> {
            warnings.addAll(ConfigWarnings.check(config));
            MetabolismSettings settings = ConfigLoader.load(config);
            List<String> unknownNames = ConfigNames.check(settings);
            if (!unknownNames.isEmpty()) {
                throw new ConfigException(unknownNames);
            }
            return settings;
        });
    }

    private void registerListeners() {
        for (Listener listener : List.of(
                new FoodConsumeListener(this),
                new CakeListener(this),
                new RespawnListener(this),
                new WaterDrinkListener(this),
                new HeldFoodListener(this),
                new PreservationListener(this),
                storageListener,
                new SpoilageAcquisitionListener(this),
                new CombatListener(this),
                new ExertionListener(this),
                new RegenerationListener(this),
                new SleepListener(this),
                new SpoiledIngredientListener(this),
                new SessionListener(this))) {
            getServer().getPluginManager().registerEvents(listener, this);
        }
    }

    private void scheduleEvaluations() {
        for (Runnable task : List.of(new DeficiencyTask(this), new HydrationTask(this), new EnergyTask(this))) {
            evaluationTasks.add(getServer().getScheduler().runTaskTimer(this, task, 20L, 20L * EVALUATION_SECONDS));
        }
        evaluationTasks.add(getServer().getScheduler().runTaskTimer(this, displayTask, 20L, DISPLAY_INTERVAL_TICKS));
    }

    private void scheduleAutosave() {
        autosaveTask = getServer().getScheduler().runTaskTimer(this, saver::save,
                AUTOSAVE_INTERVAL_TICKS, AUTOSAVE_INTERVAL_TICKS);
    }

    /** The player states that are not saved yet. Copying them is cheap, so that happens on the main thread. */
    private final class Changes implements BatchSaver.Changes<Map<UUID, PlayerState>> {

        @Override
        public Map<UUID, PlayerState> take() {
            return tracker.takeUnsaved();
        }

        @Override
        public boolean isEmpty(Map<UUID, PlayerState> batch) {
            return batch.isEmpty();
        }

        @Override
        public void putBack(Map<UUID, PlayerState> batch) {
            tracker.markUnsaved(batch.keySet());
        }

        @Override
        public void write(Map<UUID, PlayerState> batch) throws StorageException {
            repository.save(batch);
        }
    }

    @Override
    public void onDisable() {
        evaluationTasks.forEach(BukkitTask::cancel);
        evaluationTasks.clear();
        if (autosaveTask != null) {
            autosaveTask.cancel();
        }
        // Before the cleanup below, so that nothing going wrong there can cost anyone their state.
        saveAndCloseStorage();
        if (tracker != null) {
            // Players are still online here, and get no quit event once the plugin is disabled.
            for (Player player : getServer().getOnlinePlayers()) {
                nutrientModifiers.clear(player, settings().deficiency());
                if (settings().spoilage().enabled()) {
                    spoilageService.pauseCarried(player);
                    withOpenContainer(player, storageListener::beginStays);
                }
            }
        }
        if (preservationRecipes != null) {
            preservationRecipes.removeAll();
        }
    }

    /** Nothing happens for a player with no container open. */
    private static void withOpenContainer(Player player, Consumer<Inventory> action) {
        InventoryView view = player.getOpenInventory();
        if (view.getType() != InventoryType.CRAFTING) {
            action.accept(view.getTopInventory());
        }
    }

    private void saveAndCloseStorage() {
        if (repository == null) {
            return;
        }
        saver.finish(SHUTDOWN_WAIT_SECONDS);
        repository.close();
        repository = null;
    }

    public MetabolismTracker tracker() {
        return tracker;
    }

    public MetabolismSettings settings() {
        return tracker.settings();
    }

    public SpoilageService spoilageService() {
        return spoilageService;
    }

    public PreservationRecipes preservationRecipes() {
        return preservationRecipes;
    }

    public NutrientModifiers nutrientModifiers() {
        return nutrientModifiers;
    }

    public DisplayTask displayTask() {
        return displayTask;
    }

    /** The WorldCore link. Set at the start of onEnable, so it is {@code null} before then. */
    public WorldLink worldLink() {
        return worldLink;
    }

    public ActivityTracker combatTracker() {
        return combatTracker;
    }

    public ActivityTracker miningTracker() {
        return miningTracker;
    }

    public void recordMeal(UUID player, String materialKey, double freshnessMultiplier, long now) {
        tracker.recordMeal(player, materialKey, freshnessMultiplier, now);
    }

    public Map<NutrientCategory, Double> inspectBalance(UUID player) {
        return tracker.inspectBalance(player);
    }

    public double inspectHydration(UUID player) {
        return tracker.inspectHydration(player);
    }

    public double inspectEnergy(UUID player) {
        return tracker.inspectEnergy(player);
    }

    /** Puts a player back to how a new player starts, online or not. */
    public void resetPlayer(UUID id) {
        tracker.reset(id, System.currentTimeMillis());
        Player online = getServer().getPlayer(id);
        if (online != null) {
            refreshModifiers(online);
        }
    }

    /** Brings a player's bonuses and penalties up to date now instead of at the next evaluation. */
    public void refreshModifiers(Player player) {
        DeficiencySettings deficiency = settings().deficiency();
        if (HungerExemption.isExempt(player)) {
            nutrientModifiers.clear(player, deficiency);
        } else {
            nutrientModifiers.apply(player, tracker.inspectChanges(player.getUniqueId()), deficiency);
        }
    }

    /**
     * Reads config.yml again and applies it.
     *
     * @return what the admin should know
     * @throws ConfigException if the file can't be used; the previous settings then stay in use
     */
    public List<String> reloadSettings() throws ConfigException {
        ConfigFile.Loaded<MetabolismSettings> loaded = loadSettings();
        MetabolismSettings fresh = loaded.settings();
        MetabolismSettings previous = tracker.settings();
        tracker.updateSettings(fresh);
        for (Player player : getServer().getOnlinePlayers()) {
            // The new settings may name other attributes. Reapplied at once, or a player's bonus health
            // would be lost in the gap.
            nutrientModifiers.clear(player, previous.deficiency());
            refreshModifiers(player);
        }
        if (!fresh.spoilage().equals(previous.spoilage())) {
            preservationRecipes.update(fresh.spoilage());
        }
        return loaded.warnings();
    }
}
