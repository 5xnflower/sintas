package id.sintas.core.wallet;

import id.sintas.core.SintasCore;
import id.sintas.core.config.GuiConfig;
import id.sintas.core.config.Settings;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * KONSEP 7 &amp; 8: GUI /wallet berbasis SQLite dengan kapasitas per rank LuckPerms,
 * mode read-only untuk slot overflow saat rank turun, serta cooldown setelah ditutup.
 */
public final class WalletManager implements Listener {

    private static final long NOTIFY_COOLDOWN_MS = 1000L;

    private final SintasCore plugin;
    private final WalletStorage storage;
    private final NamespacedKey lockedKey;

    private final Map<UUID, Integer> balanceCache = new ConcurrentHashMap<>();
    private final Map<UUID, WalletHolder> openWallets = new ConcurrentHashMap<>();
    private final Map<UUID, Long> closeCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastNotify = new ConcurrentHashMap<>();

    private Consumer<Player> displayRefreshCallback;

    public WalletManager(SintasCore plugin, WalletStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
        this.lockedKey = new NamespacedKey(plugin, "wallet_locked");
    }

    public void setDisplayRefreshCallback(Consumer<Player> callback) {
        this.displayRefreshCallback = callback;
    }

    public record TransactionResult(boolean success, int appliedAmount, int newBalance, String errorMessage) {
    }

    public int getAllowedSlots(Player player) {
        if (plugin.perkResolver() != null) {
            return plugin.perkResolver().getWalletSlots(player);
        }
        Settings s = plugin.settings();
        if (s.walletPremiumPermission() != null && !s.walletPremiumPermission().isBlank()
                && player.hasPermission(s.walletPremiumPermission())) {
            return s.walletPremiumSlots();
        }
        if (s.walletRegularPermission() != null && !s.walletRegularPermission().isBlank()
                && player.hasPermission(s.walletRegularPermission())) {
            return s.walletRegularSlots();
        }
        return s.walletFreeSlots();
    }

    public int getAllowedSlots(OfflinePlayer offlinePlayer) {
        if (plugin.perkResolver() != null) {
            return plugin.perkResolver().getWalletSlots(offlinePlayer);
        }
        if (offlinePlayer instanceof Player player) {
            return getAllowedSlots(player);
        }
        if (offlinePlayer != null && offlinePlayer.isOnline()) {
            Player online = offlinePlayer.getPlayer();
            if (online != null) {
                return getAllowedSlots(online);
            }
        }
        return plugin.settings().walletFreeSlots();
    }

    public int getBalance(UUID uuid) {
        return balanceCache.computeIfAbsent(uuid, storage::loadBalance);
    }

    /**
     * Tarik saldo Gold Ingot dari /wallet melalui Vault Economy secara sinkron &amp; anti-dupe.
     */
    public synchronized TransactionResult vaultWithdraw(OfflinePlayer target, int amount) {
        Settings s = plugin.settings();
        if (!s.walletEnabled() || !s.walletVaultEconomyEnabled()) {
            return new TransactionResult(false, 0, 0, "Wallet economy is disabled.");
        }
        if (target == null || target.getUniqueId() == null) {
            return new TransactionResult(false, 0, 0, "Invalid player.");
        }
        if (amount < 0) {
            return new TransactionResult(false, 0, getBalance(target.getUniqueId()), "Cannot withdraw negative amount.");
        }
        UUID uuid = target.getUniqueId();
        if (amount == 0) {
            return new TransactionResult(true, 0, getBalance(uuid), null);
        }
        if (!flushAndCloseOpenWallet(uuid)) {
            return new TransactionResult(false, 0, getBalance(uuid), "Wallet is currently open.");
        }

        int current = getBalance(uuid);
        if (current < amount) {
            return new TransactionResult(false, 0, current, "Insufficient Gold Ingots in /wallet.");
        }
        int updated = current - amount;
        balanceCache.put(uuid, updated);
        storage.saveBalance(uuid, updated);
        notifyDisplayRefresh(uuid);
        return new TransactionResult(true, amount, updated, null);
    }

    /**
     * Setor saldo Gold Ingot ke /wallet melalui Vault Economy secara sinkron &amp; anti-dupe.
     * Menangani kapasitas /wallet penuh sesuai {@code wallet.vault-economy.overflow-mode}
     * ({@code INVENTORY} atau {@code CANCEL}).
     */
    public synchronized TransactionResult vaultDeposit(OfflinePlayer target, int amount) {
        Settings s = plugin.settings();
        if (!s.walletEnabled() || !s.walletVaultEconomyEnabled()) {
            return new TransactionResult(false, 0, 0, "Wallet economy is disabled.");
        }
        if (target == null || target.getUniqueId() == null) {
            return new TransactionResult(false, 0, 0, "Invalid player.");
        }
        UUID uuid = target.getUniqueId();
        if (amount < 0) {
            return new TransactionResult(false, 0, getBalance(uuid), "Cannot deposit negative amount.");
        }
        if (amount == 0) {
            return new TransactionResult(true, 0, getBalance(uuid), null);
        }
        if (!flushAndCloseOpenWallet(uuid)) {
            return new TransactionResult(false, 0, getBalance(uuid), "Wallet is currently open.");
        }

        int current = getBalance(uuid);
        int maxGold = getAllowedSlots(target) * 64;
        int room = Math.max(0, maxGold - current);

        if (amount <= room) {
            int updated = current + amount;
            balanceCache.put(uuid, updated);
            storage.saveBalance(uuid, updated);
            notifyDisplayRefresh(uuid);
            return new TransactionResult(true, amount, updated, null);
        }

        // Melebihi kapasitas /wallet
        if (s.walletVaultOverflowMode() == Settings.WalletOverflowMode.CANCEL) {
            return new TransactionResult(false, 0, current,
                    "Wallet is full (" + maxGold + " Gold Ingots).");
        }

        Player online = target instanceof Player p ? p : Bukkit.getPlayer(uuid);
        if (online == null || !online.isOnline() || !Bukkit.isPrimaryThread()) {
            return new TransactionResult(false, 0, current,
                    "Wallet is full (" + maxGold + " Gold Ingots).");
        }

        int overflow = amount - room;
        if (countFreeGoldSpace(online) < overflow) {
            return new TransactionResult(false, 0, current,
                    "Wallet and inventory are full.");
        }

        int updated = current + room;
        if (room > 0) {
            balanceCache.put(uuid, updated);
            storage.saveBalance(uuid, updated);
            notifyDisplayRefresh(uuid);
        }

        int remaining = overflow;
        while (remaining > 0) {
            int stackAmt = Math.min(64, remaining);
            Map<Integer, ItemStack> leftover = online.getInventory().addItem(new ItemStack(Material.GOLD_INGOT, stackAmt));
            for (ItemStack rem : leftover.values()) {
                online.getWorld().dropItemNaturally(online.getLocation(), rem);
            }
            remaining -= stackAmt;
        }
        plugin.messages().send(online, "wallet-vault-overflow-inventory",
                Placeholder.unparsed("amount", String.valueOf(overflow)));
        return new TransactionResult(true, amount, updated, null);
    }

    private boolean flushAndCloseOpenWallet(UUID uuid) {
        WalletHolder holder = openWallets.get(uuid);
        if (holder == null) {
            return true;
        }
        if (!Bukkit.isPrimaryThread()) {
            return false;
        }
        if (openWallets.remove(uuid, holder)) {
            saveAndSync(holder);
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.isOnline()) {
                online.closeInventory();
            }
        }
        return true;
    }

    private void notifyDisplayRefresh(UUID uuid) {
        if (displayRefreshCallback == null) {
            return;
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online == null || !online.isOnline()) {
            return;
        }
        if (Bukkit.isPrimaryThread()) {
            displayRefreshCallback.accept(online);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (online.isOnline()) {
                    displayRefreshCallback.accept(online);
                }
            });
        }
    }

    private static int countFreeGoldSpace(Player player) {
        int space = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || item.getType().isAir()) {
                space += 64;
            } else if (item.getType() == Material.GOLD_INGOT && item.getAmount() < 64) {
                space += (64 - item.getAmount());
            }
        }
        return space;
    }

    public void openWallet(Player player) {
        Settings s = plugin.settings();
        if (!s.walletEnabled()) {
            plugin.messages().send(player, "wallet-disabled");
            return;
        }
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long expiry = closeCooldowns.get(uuid);
        if (expiry != null) {
            long remMs = expiry - now;
            if (remMs > 0) {
                long remSec = (long) Math.ceil(remMs / 1000.0);
                plugin.messages().send(player, "wallet-cooldown",
                        Placeholder.unparsed("time", formatDuration(remSec)));
                return;
            }
            closeCooldowns.remove(uuid);
        }
        if (openWallets.containsKey(uuid)) {
            return;
        }

        int allowedSlots = getAllowedSlots(player);
        int allowedMax = allowedSlots * 64;
        int balance = getBalance(uuid);

        int neededSlots = (balance + 63) / 64;
        int rawSlots = Math.max(allowedSlots, neededSlots);
        int displaySlots = Math.min(54, Math.max(9, ((rawSlots + 8) / 9) * 9));

        Component title = plugin.guiConfig().title(
                s.walletTitle(),
                Placeholder.unparsed("balance", String.valueOf(balance)),
                Placeholder.unparsed("max", String.valueOf(allowedMax))
        );

        WalletHolder holder = new WalletHolder(uuid, allowedSlots);
        Inventory inv = Bukkit.createInventory(holder, displaySlots, title);
        holder.setInventory(inv);

        int remaining = balance;
        ItemStack lockedPane = null;
        for (int slot = 0; slot < displaySlots; slot++) {
            if (remaining > 0) {
                int amt = Math.min(64, remaining);
                inv.setItem(slot, new ItemStack(Material.GOLD_INGOT, amt));
                remaining -= amt;
            } else if (slot >= allowedSlots) {
                if (lockedPane == null) {
                    lockedPane = createLockedPane(s, allowedMax, balance, allowedSlots);
                }
                inv.setItem(slot, lockedPane.clone());
            }
        }

        openWallets.put(uuid, holder);
        s.walletOpenSound().play(player);
        player.openInventory(inv);
    }

    /** Simpan & tutup semua wallet yang masih terbuka, lalu tutup SQLite. */
    public void shutdown() {
        List<WalletHolder> snapshot = new ArrayList<>(openWallets.values());
        for (WalletHolder holder : snapshot) {
            if (openWallets.remove(holder.owner(), holder)) {
                saveAndSync(holder);
            }
            Player player = Bukkit.getPlayer(holder.owner());
            if (player != null && player.isOnline()) {
                player.closeInventory();
            }
        }
        openWallets.clear();
        storage.close();
    }

    // ------------------------------------------------------------------ Helpers

    private ItemStack createLockedPane(Settings s, int allowedMax, int balance, int allowedSlots) {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            GuiConfig gui = plugin.guiConfig();
            TagResolver resolvers = TagResolver.resolver(
                    Placeholder.unparsed("max", String.valueOf(allowedMax)),
                    Placeholder.unparsed("balance", String.valueOf(balance)),
                    Placeholder.unparsed("slots", String.valueOf(allowedSlots))
            );
            String namePath = gui.has("gui-items.wallet.locked-slot.name")
                    ? "gui-items.wallet.locked-slot.name"
                    : "wallet.locked-slot-name";
            String lorePath = gui.has("gui-items.wallet.locked-slot.lore")
                    ? "gui-items.wallet.locked-slot.lore"
                    : "wallet.locked-slot-lore";
            meta.displayName(gui.nameAt(namePath, s.walletLockedSlotName(), resolvers));
            meta.lore(gui.loreAt(lorePath, s.walletLockedSlotLore(), resolvers));
            meta.getPersistentDataContainer().set(lockedKey, PersistentDataType.BYTE, (byte) 1);
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private boolean isLockedPane(ItemStack item) {
        if (item == null || item.getType() != Material.GRAY_STAINED_GLASS_PANE || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(lockedKey, PersistentDataType.BYTE);
    }

    private static boolean isGoldIngot(ItemStack item) {
        return item != null && item.getType() == Material.GOLD_INGOT;
    }

    private int countWalletGold(Inventory inv) {
        int total = 0;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && item.getType() == Material.GOLD_INGOT) {
                total += item.getAmount();
            }
        }
        return total;
    }

    private void saveAndSync(WalletHolder holder) {
        int total = countWalletGold(holder.getInventory());
        UUID uuid = holder.owner();
        Integer prev = balanceCache.put(uuid, total);
        if (prev == null || prev != total) {
            storage.saveBalance(uuid, total);
            if (displayRefreshCallback != null) {
                Player online = Bukkit.getPlayer(uuid);
                if (online != null && online.isOnline()) {
                    displayRefreshCallback.accept(online);
                }
            }
        }
    }

    private void notifyThrottled(Player player, String key, int max) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long last = lastNotify.get(uuid);
        if (last != null && now - last < NOTIFY_COOLDOWN_MS) {
            return;
        }
        lastNotify.put(uuid, now);
        plugin.settings().walletErrorSound().play(player);
        plugin.messages().actionBar(player, key,
                Placeholder.unparsed("max", String.valueOf(max)));
    }

    private static String formatDuration(long seconds) {
        if (seconds < 60) {
            return seconds + "s";
        }
        long minutes = seconds / 60;
        long rem = seconds % 60;
        return rem == 0 ? minutes + "m" : minutes + "m " + rem + "s";
    }

    private int depositIntoActiveSlots(Inventory topInv, int allowedSlots, int amount) {
        int remaining = amount;
        // 1. Isi stack Gold Ingot yang belum penuh
        for (int i = 0; i < allowedSlots && remaining > 0; i++) {
            ItemStack existing = topInv.getItem(i);
            if (existing != null && existing.getType() == Material.GOLD_INGOT && existing.getAmount() < 64) {
                int add = Math.min(remaining, 64 - existing.getAmount());
                existing.setAmount(existing.getAmount() + add);
                remaining -= add;
            }
        }
        // 2. Isi slot kosong aktif
        for (int i = 0; i < allowedSlots && remaining > 0; i++) {
            ItemStack existing = topInv.getItem(i);
            if (existing == null || existing.getType().isAir()) {
                int add = Math.min(remaining, 64);
                topInv.setItem(i, new ItemStack(Material.GOLD_INGOT, add));
                remaining -= add;
            }
        }
        return amount - remaining;
    }

    private void maybeLockEmptyOverflow(Inventory topInv, int slot, int allowedSlots, int allowedMax) {
        if (slot < allowedSlots) {
            return;
        }
        ItemStack current = topInv.getItem(slot);
        if (current == null || current.getType().isAir()) {
            topInv.setItem(slot, createLockedPane(plugin.settings(), allowedMax, countWalletGold(topInv), allowedSlots));
        }
    }

    // ------------------------------------------------------------------ Events

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof WalletHolder holder)) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)
                || !player.isOnline() || player.isDead()
                || !holder.owner().equals(player.getUniqueId())
                || openWallets.get(player.getUniqueId()) != holder) {
            event.setCancelled(true);
            return;
        }
        int topSize = top.getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof WalletHolder holder)) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            event.setCancelled(true);
            return;
        }
        if (!player.isOnline() || player.isDead()
                || !holder.owner().equals(player.getUniqueId())
                || openWallets.get(player.getUniqueId()) != holder) {
            event.setCancelled(true);
            player.closeInventory();
            return;
        }
        int rawSlot = event.getRawSlot();
        if (rawSlot < 0) {
            return;
        }

        int topSize = top.getSize();
        int allowedSlots = holder.allowedSlots();
        int allowedMax = holder.allowedMaxGold();

        // Klik di inventory bawah pemain
        if (rawSlot >= topSize) {
            InventoryAction action = event.getAction();
            if (action == InventoryAction.COLLECT_TO_CURSOR) {
                event.setCancelled(true);
                return;
            }
            if (action == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
                event.setCancelled(true);
                ItemStack current = event.getCurrentItem();
                if (current == null || current.getType().isAir()) {
                    return;
                }
                if (!isGoldIngot(current)) {
                    notifyThrottled(player, "wallet-gold-only", allowedMax);
                    return;
                }
                int total = countWalletGold(top);
                int room = allowedMax - total;
                if (room <= 0) {
                    notifyThrottled(player, total > allowedMax ? "wallet-readonly" : "wallet-full", allowedMax);
                    return;
                }
                int deposited = depositIntoActiveSlots(top, allowedSlots, Math.min(current.getAmount(), room));
                if (deposited > 0) {
                    int left = current.getAmount() - deposited;
                    event.setCurrentItem(left <= 0 ? null : new ItemStack(Material.GOLD_INGOT, left));
                    plugin.settings().walletTransferSound().play(player);
                    saveAndSync(holder);
                }
            }
            return;
        }

        // Klik di GUI /wallet (bagian atas) -> selalu cancel lalu proses manual agar anti-dupe
        event.setCancelled(true);
        ItemStack slotItem = top.getItem(rawSlot);
        if (isLockedPane(slotItem)) {
            return;
        }

        boolean isOverflow = rawSlot >= allowedSlots;
        ClickType click = event.getClick();
        ItemStack cursor = event.getCursor();

        if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
            if (!isGoldIngot(slotItem)) {
                return;
            }
            Map<Integer, ItemStack> left = player.getInventory().addItem(slotItem.clone());
            int notAdded = 0;
            for (ItemStack rem : left.values()) {
                notAdded += rem.getAmount();
            }
            if (notAdded <= 0) {
                top.setItem(rawSlot, null);
                maybeLockEmptyOverflow(top, rawSlot, allowedSlots, allowedMax);
            } else {
                top.setItem(rawSlot, new ItemStack(Material.GOLD_INGOT, notAdded));
            }
            plugin.settings().walletTransferSound().play(player);
            saveAndSync(holder);
            return;
        }

        if (click == ClickType.NUMBER_KEY || click == ClickType.SWAP_OFFHAND) {
            handleHotbarSwap(event, player, holder, top, rawSlot, slotItem, isOverflow, allowedSlots, allowedMax);
            return;
        }

        if (click == ClickType.LEFT) {
            if (cursor == null || cursor.getType().isAir()) {
                // Tarik semua dari slot ke cursor
                if (!isGoldIngot(slotItem)) {
                    return;
                }
                player.setItemOnCursor(slotItem.clone());
                top.setItem(rawSlot, null);
                maybeLockEmptyOverflow(top, rawSlot, allowedSlots, allowedMax);
                plugin.settings().walletTransferSound().play(player);
                saveAndSync(holder);
            } else {
                // Setor dari cursor ke slot
                if (isOverflow) {
                    notifyThrottled(player, "wallet-readonly", allowedMax);
                    return;
                }
                if (!isGoldIngot(cursor)) {
                    notifyThrottled(player, "wallet-gold-only", allowedMax);
                    return;
                }
                int total = countWalletGold(top);
                int room = allowedMax - total;
                if (room <= 0) {
                    notifyThrottled(player, total > allowedMax ? "wallet-readonly" : "wallet-full", allowedMax);
                    return;
                }
                int currentAmt = isGoldIngot(slotItem) ? slotItem.getAmount() : 0;
                int slotRoom = 64 - currentAmt;
                if (slotRoom <= 0) {
                    return;
                }
                int deposit = Math.min(cursor.getAmount(), Math.min(room, slotRoom));
                top.setItem(rawSlot, new ItemStack(Material.GOLD_INGOT, currentAmt + deposit));
                int cursorLeft = cursor.getAmount() - deposit;
                player.setItemOnCursor(cursorLeft <= 0 ? null : new ItemStack(Material.GOLD_INGOT, cursorLeft));
                plugin.settings().walletTransferSound().play(player);
                saveAndSync(holder);
            }
            return;
        }

        if (click == ClickType.RIGHT) {
            if (cursor == null || cursor.getType().isAir()) {
                // Tarik setengah (dibulatkan ke atas) dari slot ke cursor
                if (!isGoldIngot(slotItem)) {
                    return;
                }
                int take = (int) Math.ceil(slotItem.getAmount() / 2.0);
                int left = slotItem.getAmount() - take;
                player.setItemOnCursor(new ItemStack(Material.GOLD_INGOT, take));
                top.setItem(rawSlot, left <= 0 ? null : new ItemStack(Material.GOLD_INGOT, left));
                maybeLockEmptyOverflow(top, rawSlot, allowedSlots, allowedMax);
                plugin.settings().walletTransferSound().play(player);
                saveAndSync(holder);
            } else {
                // Setor 1 Gold Ingot dari cursor ke slot
                if (isOverflow) {
                    notifyThrottled(player, "wallet-readonly", allowedMax);
                    return;
                }
                if (!isGoldIngot(cursor)) {
                    notifyThrottled(player, "wallet-gold-only", allowedMax);
                    return;
                }
                int total = countWalletGold(top);
                int room = allowedMax - total;
                if (room <= 0) {
                    notifyThrottled(player, total > allowedMax ? "wallet-readonly" : "wallet-full", allowedMax);
                    return;
                }
                int currentAmt = isGoldIngot(slotItem) ? slotItem.getAmount() : 0;
                if (currentAmt >= 64) {
                    return;
                }
                top.setItem(rawSlot, new ItemStack(Material.GOLD_INGOT, currentAmt + 1));
                int cursorLeft = cursor.getAmount() - 1;
                player.setItemOnCursor(cursorLeft <= 0 ? null : new ItemStack(Material.GOLD_INGOT, cursorLeft));
                plugin.settings().walletTransferSound().play(player);
                saveAndSync(holder);
            }
        }
    }

    private void handleHotbarSwap(InventoryClickEvent event, Player player, WalletHolder holder,
                                  Inventory top, int rawSlot, ItemStack slotItem,
                                  boolean isOverflow, int allowedSlots, int allowedMax) {
        ItemStack playerItem;
        int hotbar = event.getHotbarButton();
        boolean isOffhand = event.getClick() == ClickType.SWAP_OFFHAND;
        if (isOffhand) {
            playerItem = player.getInventory().getItemInOffHand();
        } else if (hotbar >= 0 && hotbar < 9) {
            playerItem = player.getInventory().getItem(hotbar);
        } else {
            return;
        }

        boolean playerSlotEmpty = playerItem == null || playerItem.getType().isAir();
        if (playerSlotEmpty) {
            // Tarik dari wallet ke hotbar/offhand kosong
            if (!isGoldIngot(slotItem)) {
                return;
            }
            if (isOffhand) {
                player.getInventory().setItemInOffHand(slotItem.clone());
            } else {
                player.getInventory().setItem(hotbar, slotItem.clone());
            }
            top.setItem(rawSlot, null);
            maybeLockEmptyOverflow(top, rawSlot, allowedSlots, allowedMax);
            plugin.settings().walletTransferSound().play(player);
            saveAndSync(holder);
            return;
        }

        // Jika slot pemain terisi, setor ke wallet jika bukan overflow
        if (isOverflow) {
            notifyThrottled(player, "wallet-readonly", allowedMax);
            return;
        }
        if (!isGoldIngot(playerItem)) {
            notifyThrottled(player, "wallet-gold-only", allowedMax);
            return;
        }
        int total = countWalletGold(top);
        int room = allowedMax - total;
        if (room <= 0) {
            notifyThrottled(player, total > allowedMax ? "wallet-readonly" : "wallet-full", allowedMax);
            return;
        }
        int currentAmt = isGoldIngot(slotItem) ? slotItem.getAmount() : 0;
        int slotRoom = 64 - currentAmt;
        if (slotRoom <= 0) {
            return;
        }
        int deposit = Math.min(playerItem.getAmount(), Math.min(room, slotRoom));
        top.setItem(rawSlot, new ItemStack(Material.GOLD_INGOT, currentAmt + deposit));
        int left = playerItem.getAmount() - deposit;
        ItemStack updatedPlayer = left <= 0 ? null : new ItemStack(Material.GOLD_INGOT, left);
        if (isOffhand) {
            player.getInventory().setItemInOffHand(updatedPlayer);
        } else {
            player.getInventory().setItem(hotbar, updatedPlayer);
        }
        plugin.settings().walletTransferSound().play(player);
        saveAndSync(holder);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof WalletHolder holder)) {
            return;
        }
        UUID uuid = holder.owner();
        if (!openWallets.remove(uuid, holder)) {
            return;
        }
        saveAndSync(holder);
        if (event.getPlayer() instanceof Player player && player.isOnline()) {
            plugin.settings().walletCloseSound().play(player);
        }
        int cdSeconds = plugin.settings().walletCloseCooldownSeconds();
        if (cdSeconds > 0) {
            closeCooldowns.put(uuid, System.currentTimeMillis() + cdSeconds * 1000L);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        WalletHolder holder = openWallets.remove(player.getUniqueId());
        if (holder != null) {
            saveAndSync(holder);
            player.closeInventory();
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        WalletHolder holder = openWallets.remove(uuid);
        if (holder != null) {
            saveAndSync(holder);
            int cdSeconds = plugin.settings().walletCloseCooldownSeconds();
            if (cdSeconds > 0) {
                closeCooldowns.put(uuid, System.currentTimeMillis() + cdSeconds * 1000L);
            }
        }
        lastNotify.remove(uuid);
        Long expiry = closeCooldowns.get(uuid);
        if (expiry != null && System.currentTimeMillis() >= expiry) {
            closeCooldowns.remove(uuid);
        }
    }
}
