package dev.example.metabolism.listener;

import dev.example.metabolism.MetabolismPlugin;
import dev.example.metabolism.domain.SpoilageSettings;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.DoubleChest;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Set;

/**
 * Slows spoilage for tracked items in the configured storage containers, from the moment one is
 * closed until it is next opened: cold storage stops it, and any other such container lets it
 * run only while players are near. Only ever reads the single inventory the player just
 * interacted with, never a server-wide scan.
 */
public final class StorageListener implements Listener {

    /** Vanilla's limit: precipitation falls as snow below this block temperature. */
    private static final double SNOW_TEMPERATURE = 0.15;
    private static final Set<Material> ICE = Set.of(Material.ICE, Material.PACKED_ICE, Material.BLUE_ICE);
    private static final List<BlockFace> NEIGHBOURS = List.of(BlockFace.UP, BlockFace.DOWN,
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST);

    private final MetabolismPlugin plugin;

    public StorageListener(MetabolismPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Ends the stay of anything stored here. Checked for every container, because a hopper may
     * have moved a stored item elsewhere. Food no player has handled yet starts aging now.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        endStays(event.getInventory());
    }

    /** Also called on enable for a container left open across a server reload. */
    public void endStays(Inventory inventory) {
        SpoilageSettings settings = plugin.settings().spoilage();
        if (!settings.enabled()) {
            return;
        }
        boolean storage = isStorage(inventory, settings);
        for (ItemStack item : inventory.getContents()) {
            if (item != null) {
                plugin.spoilageService().markLeftStorage(item);
                if (storage) {
                    plugin.spoilageService().onAcquired(item, settings, plugin.spoilageService().now());
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getViewers().stream().anyMatch(v -> !v.equals(event.getPlayer()))) {
            return; // someone else can still take items out; wait for the last viewer
        }
        beginStays(event.getInventory());
    }

    /** Also called on disable: the server closes containers only after that, and sends no event then. */
    public void beginStays(Inventory inventory) {
        SpoilageSettings settings = plugin.settings().spoilage();
        if (!settings.enabled() || !isStorage(inventory, settings)) {
            return;
        }
        boolean cold = isCold(inventory, settings);
        Chunk chunk = inventory.getLocation().getChunk();
        for (ItemStack item : inventory.getContents()) {
            if (item == null) {
                continue;
            }
            if (cold) {
                plugin.spoilageService().pause(item);
            } else {
                plugin.spoilageService().markUnattended(item, chunk);
            }
        }
    }

    /** A configured container type that is a real block, not a plugin menu or a minecart. */
    private static boolean isStorage(Inventory inventory, SpoilageSettings settings) {
        return settings.storageInventoryTypes().contains(inventory.getType().name())
                && inventory.getLocation() != null
                && (inventory.getHolder(false) instanceof BlockInventoryHolder
                        || inventory.getHolder(false) instanceof DoubleChest);
    }

    private boolean isCold(Inventory inventory, SpoilageSettings settings) {
        if (!settings.coldStorageNeedsIce()) {
            return true;
        }
        if (inventory.getHolder(false) instanceof DoubleChest chest) {
            return isCold(chest.getLeftSide(false)) || isCold(chest.getRightSide(false));
        }
        return isCold(inventory.getLocation());
    }

    private boolean isCold(InventoryHolder chestHalf) {
        return chestHalf instanceof BlockInventoryHolder half && isCold(half.getBlock().getLocation());
    }

    /** Only reads the container's own block and its six neighbours. */
    private boolean isCold(Location location) {
        Block block = location.getBlock();
        if (plugin.worldLink().temperature(block) < SNOW_TEMPERATURE) {
            return true;
        }
        for (BlockFace face : NEIGHBOURS) {
            if (ICE.contains(block.getRelative(face).getType())) {
                return true;
            }
        }
        return false;
    }
}
