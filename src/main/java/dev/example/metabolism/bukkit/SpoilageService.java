package dev.example.metabolism.bukkit;

import dev.example.metabolism.domain.MaterialSpoilageSettings;
import dev.example.metabolism.domain.SpoilageCalculator;
import dev.example.metabolism.domain.SpoilageSettings;
import dev.example.metabolism.domain.StorageClock;
import io.papermc.paper.persistence.PersistentDataContainerView;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Tracks per-item freshness entirely through item persistent data, never by scanning
 * inventories. The only inventory-wide reads are the single, already-open inventory a
 * player interacts with (see {@link StorageListener}), and a player's own on join and quit.
 *
 * <p>All times are {@link #now()}: server running time, not the wall clock, so food does not rot
 * while the server is stopped or paused.
 */
public final class SpoilageService {

    /** Storage source of an item whose aging is fully paused, rather than tied to a chunk. */
    private static final String PAUSED = "paused";

    private final Plugin plugin;
    private final NamespacedKey storageSourceKey;
    private final NamespacedKey agedFromKey;
    private final NamespacedKey storageEnteredAtKey;
    private final NamespacedKey preservedKey;

    public SpoilageService(Plugin plugin) {
        this.plugin = plugin;
        this.storageSourceKey = new NamespacedKey(plugin, "storage_source");
        this.agedFromKey = new NamespacedKey(plugin, "aged_from_game_time");
        this.storageEnteredAtKey = new NamespacedKey(plugin, "storage_entered_game_time");
        this.preservedKey = new NamespacedKey(plugin, "preserved");
    }

    /** Milliseconds of game time the server has run, the clock all food ages by. */
    public long now() {
        return plugin.getServer().getWorlds().get(0).getGameTime() * 50L;
    }

    /** Stops carried food aging; pair with {@link #resumeCarried}. */
    public void pauseCarried(Player player) {
        forEachCarried(player, this::pause);
    }

    public void resumeCarried(Player player) {
        forEachCarried(player, this::markLeftStorage);
    }

    private static void forEachCarried(Player player, Consumer<ItemStack> action) {
        for (Inventory inventory : List.of(player.getInventory(), player.getEnderChest())) {
            for (ItemStack item : inventory.getContents()) {
                if (item != null) {
                    action.accept(item);
                }
            }
        }
    }

    /**
     * Call when a player gets hold of an item: starts its aging, or ends a storage stay it still carries
     * because a hopper moved it out of there.
     */
    public void onAcquired(ItemStack item, SpoilageSettings settings, long now) {
        if (trackedAs(item, settings) == null) {
            return;
        }
        PersistentDataContainerView pdc = item.getPersistentDataContainer();
        if (!pdc.has(agedFromKey, PersistentDataType.LONG)) {
            item.editMeta(meta -> meta.getPersistentDataContainer()
                    .set(agedFromKey, PersistentDataType.LONG, StorageClock.stamp(now)));
        } else if (pdc.has(storageEnteredAtKey, PersistentDataType.LONG)) {
            markLeftStorage(item);
        }
    }

    /** @return freshness in {@code [0, 1]}; {@code 1.0} if spoilage is disabled or the item is untracked */
    public double freshnessOf(ItemStack item, SpoilageSettings settings) {
        MaterialSpoilageSettings material = trackedAs(item, settings);
        if (material == null) {
            return 1.0;
        }
        // A view, without the copy getItemMeta makes: the display reads every player's hands this way.
        PersistentDataContainerView pdc = item.getPersistentDataContainer();
        if (!pdc.has(agedFromKey, PersistentDataType.LONG)) {
            return 1.0; // not stamped yet: it reached the player through a path we don't hook
        }
        // A hopper can take food out of storage without ending its stay, so count that stay too.
        StorageClock clock = ended(clockOf(pdc), pdc.get(storageSourceKey, PersistentDataType.STRING));
        return SpoilageCalculator.freshness(clock.agedFromMillis(), now(), halfLifeHours(item, material, settings));
    }

    private double halfLifeHours(ItemStack item, MaterialSpoilageSettings material, SpoilageSettings settings) {
        return material.halfLifeHours() * (isPreserved(item) ? settings.preservation().shelfLifeMultiplier() : 1.0);
    }

    /** @return whether this is a tracked food past its shelf life */
    public boolean isSpoiled(ItemStack item, SpoilageSettings settings) {
        MaterialSpoilageSettings material = trackedAs(item, settings);
        return material != null
                && SpoilageCalculator.isSpoiled(freshnessOf(item, settings), material.freshnessFloor());
    }

    /** @return share of the item's shelf life left, in {@code [0, 1]}; {@code 1.0} if it does not spoil */
    public double shelfLifeLeft(ItemStack item, SpoilageSettings settings) {
        MaterialSpoilageSettings material = trackedAs(item, settings);
        return material == null ? 1.0
                : SpoilageCalculator.shelfLifeLeft(freshnessOf(item, settings), material.freshnessFloor());
    }

    /** @return hours of aging until the item spoils; infinite if it never does */
    public double hoursLeft(ItemStack item, SpoilageSettings settings) {
        MaterialSpoilageSettings material = trackedAs(item, settings);
        return material == null ? Double.POSITIVE_INFINITY
                : SpoilageCalculator.hoursLeft(freshnessOf(item, settings), material.freshnessFloor(),
                        halfLifeHours(item, material, settings));
    }

    /** @return how this item spoils, or {@code null} if it does not */
    private static MaterialSpoilageSettings trackedAs(ItemStack item, SpoilageSettings settings) {
        return item == null || !settings.enabled() ? null : settings.of(item.getType().name());
    }

    public boolean isPreserved(ItemStack item) {
        return item != null && item.getPersistentDataContainer().has(preservedKey);
    }

    /** @return share of its nutrients and hunger this item still gives, given whether it has spoiled */
    public double spoiledMultiplier(ItemStack item, SpoilageSettings settings) {
        return isSpoiled(item, settings) ? trackedAs(item, settings).spoiledNutritionMultiplier() : 1.0;
    }

    /** @return share of its nutrients this item still gives, given whether it has spoiled or is preserved */
    public double nutritionMultiplier(ItemStack item, SpoilageSettings settings) {
        return spoiledMultiplier(item, settings)
                * (settings.enabled() && isPreserved(item) ? settings.preservation().nutritionMultiplier() : 1.0);
    }

    /** @return one of {@code food}, preserved and with the same share of its shelf life left */
    public ItemStack preserve(ItemStack food, SpoilageSettings settings) {
        ItemStack result = food.asOne();
        markLeftStorage(result);
        onAcquired(result, settings, now());
        result.editMeta(meta -> {
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            if (pdc.has(agedFromKey, PersistentDataType.LONG)) {
                pdc.set(agedFromKey, PersistentDataType.LONG, clockOf(pdc)
                        .stretched(now(), settings.preservation().shelfLifeMultiplier()).agedFromMillis());
            }
            markPreserved(meta);
        });
        return result;
    }

    /** What preserving this food makes, without an age; for the recipe book. */
    ItemStack preservedPreview(Material food) {
        ItemStack preview = new ItemStack(food);
        preview.editMeta(this::markPreserved);
        return preview;
    }

    private void markPreserved(ItemMeta meta) {
        meta.getPersistentDataContainer().set(preservedKey, PersistentDataType.BYTE, (byte) 1);
        List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.add(Component.text("Preserved", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
    }

    /** Stops an item aging until {@link #markLeftStorage}. */
    public void pause(ItemStack item) {
        enter(item, now(), PAUSED);
    }

    /**
     * Call when an ordinary container is closed with this item inside. Until it is opened again
     * the item ages only while players are near the container, so food does not rot in a base
     * whose owner is offline or far away.
     */
    public void markUnattended(ItemStack item, Chunk chunk) {
        enter(item, unattendedMillis(chunk),
                chunk.getWorld().getUID() + "," + chunk.getX() + "," + chunk.getZ());
    }

    /** Call when a player gains access to the item again. Safe on items that were never stored. */
    public void markLeftStorage(ItemStack item) {
        updateClock(item, this::ended, null);
    }

    /** The clock as it would be if a stay under way ended now; unchanged if there is none. */
    private StorageClock ended(StorageClock clock, String source) {
        if (clock.enteredAtMillis() == null) {
            return clock;
        }
        long now;
        if (source == null || source.equals(PAUSED)) {
            now = now();
        } else {
            Chunk chunk = loadedChunk(source);
            // Carried off by hoppers to somewhere far away: credit nothing rather than guess.
            now = chunk == null ? clock.enteredAtMillis() : unattendedMillis(chunk);
        }
        return clock.leave(StorageClock.stamp(now));
    }

    private void enter(ItemStack item, long clockMillis, String source) {
        updateClock(item, (clock, current) -> clock.enter(StorageClock.stamp(clockMillis)), source);
    }

    /** Total time this chunk has existed without a player near it; stands still while one is. */
    private long unattendedMillis(Chunk chunk) {
        return now() - chunk.getInhabitedTime() * 50L;
    }

    private Chunk loadedChunk(String source) {
        String[] parts = source.split(",");
        World world = plugin.getServer().getWorld(UUID.fromString(parts[0]));
        int x = Integer.parseInt(parts[1]);
        int z = Integer.parseInt(parts[2]);
        return world != null && world.isChunkLoaded(x, z) ? world.getChunkAt(x, z) : null;
    }

    /**
     * Passes a change on to food inside a shulker box or bundle item. Without this, food chilled
     * in a placed shulker box would stay paused while the box is carried around.
     *
     * @return whether {@code meta} is such a container and any food in it changed
     */
    private boolean updateContents(ItemMeta meta, BiFunction<StorageClock, String, StorageClock> change,
            String newSource) {
        if (meta instanceof BundleMeta bundle && bundle.hasItems()) {
            List<ItemStack> contents = new ArrayList<>(bundle.getItems());
            if (updateClocks(contents, change, newSource)) {
                bundle.setItems(contents);
                return true;
            }
        } else if (meta instanceof BlockStateMeta block && block.hasBlockState()
                && block.getBlockState() instanceof ShulkerBox box
                && updateClocks(Arrays.asList(box.getInventory().getContents()), change, newSource)) {
            block.setBlockState(box);
            return true;
        }
        return false;
    }

    private boolean updateClocks(List<ItemStack> items, BiFunction<StorageClock, String, StorageClock> change,
            String newSource) {
        boolean changed = false;
        for (ItemStack item : items) {
            changed |= item != null && updateClock(item, change, newSource);
        }
        return changed;
    }

    private StorageClock clockOf(PersistentDataContainerView pdc) {
        return new StorageClock(pdc.get(agedFromKey, PersistentDataType.LONG),
                pdc.get(storageEnteredAtKey, PersistentDataType.LONG));
    }

    /** @return whether the item changed; one that did not is never rewritten */
    private boolean updateClock(ItemStack item, BiFunction<StorageClock, String, StorageClock> change,
            String newSource) {
        if (!item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        boolean changed = updateContents(meta, change, newSource)
                || updateClock(meta.getPersistentDataContainer(), change, newSource);
        if (changed) {
            item.setItemMeta(meta);
        }
        return changed;
    }

    private boolean updateClock(PersistentDataContainer pdc, BiFunction<StorageClock, String, StorageClock> change,
            String newSource) {
        if (!pdc.has(agedFromKey, PersistentDataType.LONG)) {
            return false;
        }
        StorageClock before = clockOf(pdc);
        StorageClock after = change.apply(before, pdc.get(storageSourceKey, PersistentDataType.STRING));
        if (after.equals(before)) {
            return false;
        }
        pdc.set(agedFromKey, PersistentDataType.LONG, after.agedFromMillis());
        if (after.enteredAtMillis() == null) {
            pdc.remove(storageEnteredAtKey);
            pdc.remove(storageSourceKey);
        } else {
            pdc.set(storageEnteredAtKey, PersistentDataType.LONG, after.enteredAtMillis());
            pdc.set(storageSourceKey, PersistentDataType.STRING, newSource);
        }
        return true;
    }
}
