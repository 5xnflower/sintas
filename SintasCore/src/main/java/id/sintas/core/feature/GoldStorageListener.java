package id.sintas.core.feature;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import id.sintas.core.perk.ExtraEnderchestHolder;
import id.sintas.core.wallet.WalletHolder;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Allay;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fox;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * KONSEP 7: Gold Ingot fisik tidak boleh disimpan di chest, barrel, shulker box, enderchest,
 * hopper, dropper, dispenser, minecart chest, bundle, item frame, pot, shelf, maupun entitas
 * seperti allay/fox/copper golem. Hanya diizinkan di inventory pemain atau /wallet.
 */
public final class GoldStorageListener implements Listener {

    private static final long NOTIFY_COOLDOWN_MS = 1500L;

    private static final Set<InventoryType> BLOCKED_STORAGE_TYPES = EnumSet.of(
            InventoryType.CHEST,
            InventoryType.BARREL,
            InventoryType.SHULKER_BOX,
            InventoryType.ENDER_CHEST,
            InventoryType.HOPPER,
            InventoryType.DROPPER,
            InventoryType.DISPENSER,
            InventoryType.FURNACE,
            InventoryType.BLAST_FURNACE,
            InventoryType.SMOKER,
            InventoryType.BREWING,
            InventoryType.CRAFTER,
            InventoryType.DECORATED_POT,
            InventoryType.SHELF,
            InventoryType.CHISELED_BOOKSHELF
    );

    private final SintasCore plugin;
    private final Map<UUID, Long> lastNotify = new ConcurrentHashMap<>();

    public GoldStorageListener(SintasCore plugin) {
        this.plugin = plugin;
    }

    private static boolean isBundle(ItemStack item) {
        return item != null && !item.getType().isAir() && Tag.ITEMS_BUNDLES.isTagged(item.getType());
    }

    /** Cek rekursif apakah ItemStack adalah Gold Ingot atau berisi Gold Ingot (bundle/shulker/container). */
    public static boolean containsGoldIngot(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        if (item.getType() == Material.GOLD_INGOT) {
            return true;
        }
        if (!item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof BundleMeta bm && bm.hasItems()) {
            for (ItemStack inner : bm.getItems()) {
                if (containsGoldIngot(inner)) {
                    return true;
                }
            }
        }
        if (meta instanceof BlockStateMeta bsm && bsm.hasBlockState()
                && bsm.getBlockState() instanceof Container container) {
            for (ItemStack inner : container.getInventory().getContents()) {
                if (containsGoldIngot(inner)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isBlockedStorageInventory(Inventory inv) {
        if (inv == null || inv.getHolder() instanceof WalletHolder) {
            return false;
        }
        if (inv.getType() == InventoryType.ENDER_CHEST || inv.getHolder() instanceof ExtraEnderchestHolder) {
            return true;
        }
        // Abaikan GUI virtual milik plugin lain (mis. shop / auction house).
        if (inv.getLocation() == null) {
            return false;
        }
        return BLOCKED_STORAGE_TYPES.contains(inv.getType());
    }

    private void notifyBlocked(Player player) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long last = lastNotify.get(uuid);
        if (last != null && now - last < NOTIFY_COOLDOWN_MS) {
            return;
        }
        lastNotify.put(uuid, now);
        plugin.messages().actionBar(player, "gold-storage-blocked");
    }

    private static ItemStack getHandItem(Player player, EquipmentSlot hand) {
        if (hand == EquipmentSlot.OFF_HAND) {
            return player.getInventory().getItemInOffHand();
        }
        return player.getInventory().getItemInMainHand();
    }

    // ------------------------------------------------------------------ Container & Bundle

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        Settings s = plugin.settings();
        if (!s.goldStorageEnabled() || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        ItemStack cursor = event.getCursor();
        ItemStack current = event.getCurrentItem();

        // Blokir memasukkan Gold Ingot ke Bundle
        if (s.goldBlockBundles()) {
            if ((isBundle(cursor) && containsGoldIngot(current))
                    || (containsGoldIngot(cursor) && isBundle(current))) {
                event.setCancelled(true);
                notifyBlocked(player);
                return;
            }
        }

        if (!s.goldBlockContainers()) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (!isBlockedStorageInventory(top)) {
            return;
        }

        int rawSlot = event.getRawSlot();
        int topSize = top.getSize();

        if (rawSlot >= 0 && rawSlot < topSize) {
            boolean block = containsGoldIngot(cursor);
            if (!block && event.getClick() == ClickType.NUMBER_KEY) {
                int hotbar = event.getHotbarButton();
                if (hotbar >= 0 && hotbar < 9) {
                    block = containsGoldIngot(player.getInventory().getItem(hotbar));
                }
            }
            if (!block && event.getClick() == ClickType.SWAP_OFFHAND) {
                block = containsGoldIngot(player.getInventory().getItemInOffHand());
            }
            if (block) {
                event.setCancelled(true);
                notifyBlocked(player);
            }
        } else if (rawSlot >= topSize
                && event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY
                && containsGoldIngot(current)) {
            event.setCancelled(true);
            notifyBlocked(player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        Settings s = plugin.settings();
        if (!s.goldStorageEnabled() || !s.goldBlockContainers()) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (!isBlockedStorageInventory(top) || !containsGoldIngot(event.getOldCursor())) {
            return;
        }
        int topSize = top.getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                if (event.getWhoClicked() instanceof Player player) {
                    notifyBlocked(player);
                }
                return;
            }
        }
    }

    // Blokir hopper / dropper / minecart hopper memindahkan Gold Ingot antar container
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMoveItem(InventoryMoveItemEvent event) {
        Settings s = plugin.settings();
        if (s.goldStorageEnabled() && s.goldBlockContainers() && containsGoldIngot(event.getItem())) {
            event.setCancelled(true);
        }
    }

    // Blokir hopper / minecart hopper menyedot Gold Ingot dari tanah
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryPickup(InventoryPickupItemEvent event) {
        Settings s = plugin.settings();
        if (s.goldStorageEnabled() && s.goldBlockContainers()
                && containsGoldIngot(event.getItem().getItemStack())) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------ Decorated Pot & Wooden Shelf

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractBlock(PlayerInteractEvent event) {
        Settings s = plugin.settings();
        if (!s.goldStorageEnabled() || !s.goldBlockContainers()) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) {
            return;
        }
        if (event.useInteractedBlock() == Event.Result.DENY) {
            return;
        }

        Block block = event.getClickedBlock();
        Material type = block.getType();
        Player player = event.getPlayer();

        boolean isPot = type == Material.DECORATED_POT;
        boolean isShelf = Tag.WOODEN_SHELVES.isTagged(type);
        if (!isPot && !isShelf) {
            return;
        }

        if (containsGoldIngot(event.getItem())) {
            event.setUseInteractedBlock(Event.Result.DENY);
            event.setUseItemInHand(Event.Result.DENY);
            notifyBlocked(player);
            return;
        }

        // Wooden shelf saat sneak dapat menukar isi hotbar sekaligus.
        if (isShelf && player.isSneaking()) {
            for (int i = 0; i < 9; i++) {
                if (containsGoldIngot(player.getInventory().getItem(i))) {
                    event.setUseInteractedBlock(Event.Result.DENY);
                    notifyBlocked(player);
                    return;
                }
            }
        }
    }

    // ------------------------------------------------------------------ Entitas (Item Frame, Allay, Fox, Armor Stand, Copper Golem)

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Settings s = plugin.settings();
        if (!s.goldStorageEnabled() || !s.goldBlockEntities()) {
            return;
        }
        Entity entity = event.getRightClicked();
        if (!(entity instanceof ItemFrame)
                && !(entity instanceof Allay)
                && !(entity instanceof Fox)
                && entity.getType() != EntityType.COPPER_GOLEM) {
            return;
        }
        Player player = event.getPlayer();
        if (containsGoldIngot(getHandItem(player, event.getHand()))) {
            event.setCancelled(true);
            notifyBlocked(player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        Settings s = plugin.settings();
        if (!s.goldStorageEnabled() || !s.goldBlockEntities()) {
            return;
        }
        if (!(event.getRightClicked() instanceof ArmorStand)) {
            return;
        }
        Player player = event.getPlayer();
        if (containsGoldIngot(getHandItem(player, event.getHand()))) {
            event.setCancelled(true);
            notifyBlocked(player);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEntityPickup(EntityPickupItemEvent event) {
        Settings s = plugin.settings();
        if (!s.goldStorageEnabled() || !s.goldBlockEntities()) {
            return;
        }
        if (event.getEntity() instanceof Player) {
            return;
        }
        if (s.goldBlockedPickupEntities().contains(event.getEntityType())
                && containsGoldIngot(event.getItem().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastNotify.remove(event.getPlayer().getUniqueId());
    }
}
