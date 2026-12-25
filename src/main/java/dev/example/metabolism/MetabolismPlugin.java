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
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.ConfigFile;
import dev.example.worldcore.api.StorageException;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

/** Not final only because MockBukkit subclasses it in tests. */
public class MetabolismPlugin extends JavaPlugin {

    /** How often per-player state is written to disk between startup and shutdown. */
    private static final long AUTOSAVE_INTERVAL_TICKS = 20L * 60 * 5;

    /** Held while writing, so a late autosave can never overwrite the final save. */
    private final Object saveLock = new Object();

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
    private CompletableFuture<Void> lastSave = CompletableFuture.completedFuture(null);

    @Override
    public void onEnable() {
        try {
            worldLink = WorldLink.connect(this);
        } catch (IllegalStateException e) {
            getLogger().severe(e.getMessage() + " Disabling " + getName() + ".");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        MetabolismSettings settings;
        try {
            ConfigFile.Loaded<MetabolismSettings> loaded = loadSettings();
            loaded.warnings().forEach(warning -> getLogger().warning("config.yml: " + warning));
            settings = loaded.settings();
        } catch (ConfigException e) {
            e.errors().forEach(error -> getLogger().severe("config.yml: " + error));
            getLogger().severe("Fix config.yml and restart. Metabolism is disabled.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        tracker = new MetabolismTracker(settings);
        spoilageService = new SpoilageService(this);
        preservationRecipes = new PreservationRecipes(this, spoilageService);
        nutrientModifiers = new NutrientModifiers(this);
        displayTask = new DisplayTask(this);
        storageListener = new StorageListener(this);

        try {
            Path folder = getDataFolder().toPath().resolve("data");
            Files.createDirectories(folder);
            repository = new H2MetabolismRepository(folder.resolve("metabolism"));
            // Blocking read is acceptable here: this runs once, before any listener
            // or command can touch the main thread.
            repository.loadAll().forEach(tracker::restore);
        } catch (StorageException | IOException e) {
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
        scheduleEvaluations(settings);
        scheduleAutosave();
        worldLink.includeInBackup(this, this::backUpTo);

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

    /** (Re)starts the periodic evaluations at their configured intervals. */
    private void scheduleEvaluations(MetabolismSettings settings) {
        evaluationTasks.forEach(BukkitTask::cancel);
        evaluationTasks.clear();
        evaluationTasks.add(getServer().getScheduler().runTaskTimer(this, new DeficiencyTask(this), 20L,
                ticksFor(settings.deficiency().evaluationIntervalSeconds())));
        evaluationTasks.add(getServer().getScheduler().runTaskTimer(this, new HydrationTask(this), 20L,
                ticksFor(settings.hydration().evaluationIntervalSeconds())));
        evaluationTasks.add(getServer().getScheduler().runTaskTimer(this, new EnergyTask(this), 20L,
                ticksFor(settings.energy().evaluationIntervalSeconds())));
        evaluationTasks.add(getServer().getScheduler().runTaskTimer(this, displayTask, 20L,
                ticksFor(settings.display().updateSeconds())));
    }

    private void scheduleAutosave() {
        autosaveTask = getServer().getScheduler().runTaskTimer(this, this::saveUnsaved,
                AUTOSAVE_INTERVAL_TICKS, AUTOSAVE_INTERVAL_TICKS);
    }

    /**
     * Saves every change made so far. Copying the changed states is cheap and happens on the main thread; the
     * write runs off it, consistent with section 2.4's rule that database I/O stays off the main thread.
     *
     * @return a future that fails if any of those changes could not be saved; they are tried again later
     */
    private CompletableFuture<Void> saveUnsaved() {
        MetabolismTracker source = tracker;
        // Still running, so a failure would not be part of the snapshot below.
        boolean earlierRuns = !lastSave.isDone();
        Map<UUID, PlayerState> snapshot = source.takeUnsaved();
        // Bound now, not when the write runs: a reload may replace both before it does.
        MetabolismRepository target = repository;
        // After the earlier save, whose older states must not overwrite these.
        lastSave = lastSave.handleAsync((ignored, earlierFailure) -> {
            save(source, target, snapshot);
            if (earlierRuns && earlierFailure != null) {
                throw new CompletionException(earlierFailure.getCause());
            }
            return null;
        }, this::runAsync);
        return lastSave;
    }

    private CompletableFuture<Void> backUpTo(Path file) {
        MetabolismRepository target = repository;
        return saveUnsaved().thenRunAsync(() -> {
            try {
                target.backUpTo(file);
            } catch (StorageException e) {
                throw new CompletionException(e);
            }
        }, this::runAsync);
    }

    private void runAsync(Runnable work) {
        getServer().getScheduler().runTaskAsynchronously(this, work);
    }

    private static List<Double> intervalsOf(MetabolismSettings settings) {
        return List.of(settings.deficiency().evaluationIntervalSeconds(),
                settings.hydration().evaluationIntervalSeconds(),
                settings.energy().evaluationIntervalSeconds(),
                settings.display().updateSeconds());
    }

    private static long ticksFor(double seconds) {
        return Math.max(1L, Math.round(seconds * 20));
    }

    private void save(MetabolismTracker source, MetabolismRepository target, Map<UUID, PlayerState> snapshot) {
        synchronized (saveLock) {
            // A snapshot from before a reload is older than the final save that reload made,
            // and must not overwrite it.
            if (snapshot.isEmpty() || target != repository) {
                return;
            }
            try {
                target.save(snapshot);
            } catch (StorageException e) {
                source.markUnsaved(snapshot.keySet());
                getLogger().severe("Saving failed; will retry: " + e.getMessage());
                throw new CompletionException(e);
            }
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
        synchronized (saveLock) {
            saveAndCloseStorage();
        }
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
        try {
            // Everyone, not only the unsaved: an autosave still waiting to run is dropped from here on.
            repository.save(tracker.all());
        } catch (StorageException e) {
            getLogger().severe("Final save failed; recent state changes were lost: "
                    + e.getMessage());
        }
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
        if (!intervalsOf(fresh).equals(intervalsOf(previous))) {
            scheduleEvaluations(fresh);
        }
        return loaded.warnings();
    }
}
