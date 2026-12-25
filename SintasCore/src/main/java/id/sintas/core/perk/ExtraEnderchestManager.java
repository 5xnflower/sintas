package id.sintas.core.perk;

import id.sintas.core.SintasCore;
import id.sintas.core.feature.CasualSkillListener;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages SQLite-backed extra Enderchest slots (+9 Regular/Media, +18 Premium).
 * - Right-clicking an Ender Chest block opens a unified 36/45-slot GUI when extra slots or leftover items exist.
 * - /extraec opens the extra slots directly.
 * - Overflow slots after a rank downgrade are read-only (withdraw only, no re-insertion).
 */
public final class ExtraEnderchestManager implements Listener {

    private static final int VANILLA_SLOTS = 27;
    private static final int MAX_EXTRA_SLOTS = 27;

    private final SintasCore plugin;
    private final ExtraEnderchestStorage storage;
    private final PerkResolver perkResolver;
    private final CasualSkillListener casualSkillListener;
    private final NamespacedKey lockedKey;

    private final Map<UUID, ExtraEnderchestHolder> openSessions = new ConcurrentHashMap<>();

    public ExtraEnderchestManager(SintasCore plugin,
                                  ExtraEnderchestStorage storage,
                                  PerkResolver perkResolver,
                                  CasualSkillListener casualSkillListener) {
        this.plugin = plugin;
        this.storage = storage;
        this.perkResolver = perkResolver;
        this.casualSkillListener = casualSkillListener;
        this.lockedKey = new NamespacedKey(plugin, "extraec_locked");
    }

    public void init() {
        storage.init();
    }

    public void shutdown() {
        for (UUID uuid : new ArrayList<>(openSessions.keySet())) {
            ExtraEnderchestHolder holder = openSessions.get(uuid);
            if (holder == null) {
                continue;
            }
            Player player = Bukkit.getPlayer(uuid);
            flushSession(player, holder, false);
            if (player != null && player.getOpenInventory().getTopInventory().getHolder() == holder) {
                player.closeInventory();
            }
        }
        openSessions.clear();
        storage.close();
    }

    // ------------------------------------------------------------------ Open Triggers

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.ENDER_CHEST) {
            return;
        }
        PerkConfig cfg = plugin.perkConfig();
        if (cfg == null || !cfg.enabled() || !cfg.extraEcEnabled() || !cfg.extraEcInterceptBlock()) {
            return;
        }
        Player player = event.getPlayer();
        int allowedExtra = perkResolver.getExtraEnderchestSlots(player);
        boolean hasLeftover = storage.hasStoredItems(player.getUniqueId());
        if (allowedExtra <= 0 && !hasLeftover) {
            // Default / Booster with no leftover items uses vanilla 27-slot Ender Chest.
            return;
        }
        event.setCancelled(true);
        if (cfg.extraEcBlockInCombat() && casualSkillListener.isInCombatTag(player.getUniqueId())) {
            plugin.messages().send(player, "extraec-combat-blocked");
            cfg.extraEcErrorSound().play(player);
            return;
        }
        if (plugin.skillManager() != null && plugin.skillManager().isExtraEcBlocked(player.getUniqueId())) {
            plugin.messages().send(player, "bounty-lock-blocked",
                    Placeholder.unparsed("threshold", String.valueOf(plugin.skillConfig().bountyLockThreshold())));
            cfg.extraEcErrorSound().play(player);
            return;
        }
        openGui(player, true, allowedExtra);
    }

    public void openExtraCommand(Player player) {
        PerkConfig cfg = plugin.perkConfig();
        if (cfg == null || !cfg.enabled() || !cfg.extraEcEnabled()) {
            plugin.messages().send(player, "extraec-disabled");
            return;
        }
        if (!cfg.extraEcAllowCommandOpen()) {
            plugin.messages().send(player, "extraec-command-disabled");
            return;
        }
        if (cfg.extraEcBlockInCombat() && casualSkillListener.isInCombatTag(player.getUniqueId())) {
            plugin.messages().send(player, "extraec-combat-blocked");
            cfg.extraEcErrorSound().play(player);
            return;
        }
        if (plugin.skillManager() != null && plugin.skillManager().isExtraEcBlocked(player.getUniqueId())) {
            plugin.messages().send(player, "bounty-lock-blocked",
                    Placeholder.unparsed("threshold", String.valueOf(plugin.skillConfig().bountyLockThreshold())));
            cfg.extraEcErrorSound().play(player);
            return;
        }
        int allowedExtra = perkResolver.getExtraEnderchestSlots(player);
        boolean hasLeftover = storage.hasStoredItems(player.getUniqueId());
        if (allowedExtra <= 0 && !hasLeftover) {
            plugin.messages().send(player, "extraec-no-slots");
            cfg.extraEcErrorSound().play(player);
            return;
        }
        openGui(player, false, allowedExtra);
    }

    private void openGui(Player player, boolean includesVanilla, int allowedExtra) {
        UUID uuid = player.getUniqueId();
        PerkConfig cfg = plugin.perkConfig();
        if (openSessions.containsKey(uuid)) {
            plugin.messages().send(player, "extraec-already-open");
            cfg.extraEcErrorSound().play(player);
            return;
        }

        ItemStack[] stored = storage.loadExtraItems(uuid, MAX_EXTRA_SLOTS);
        int highestUsed = 0;
        for (int i = 0; i < stored.length; i++) {
            if (stored[i] != null && !stored[i].getType().isAir()) {
                highestUsed = i + 1;
            }
        }
        int maxAllowed = includesVanilla ? (54 - VANILLA_SLOTS) : MAX_EXTRA_SLOTS;
        int visibleExtra = Math.min(maxAllowed, roundUpToRow(Math.max(allowedExtra, highestUsed)));
        int extraOffset = includesVanilla ? VANILLA_SLOTS : 0;
        int totalSize = extraOffset + visibleExtra;

        String rawTitle = includesVanilla ? cfg.extraEcUnifiedTitle() : cfg.extraEcExtraTitle();
        Component title = cfg.parseTitle(rawTitle,
                Placeholder.unparsed("slots", String.valueOf(includesVanilla ? (VANILLA_SLOTS + allowedExtra) : allowedExtra)));

        ExtraEnderchestHolder holder = new ExtraEnderchestHolder(uuid, includesVanilla, extraOffset, allowedExtra);
        Inventory inv = Bukkit.createInventory(holder, totalSize, title);
        holder.setInventory(inv);

        if (includesVanilla) {
            ItemStack[] vanilla = player.getEnderChest().getContents();
            for (int i = 0; i < VANILLA_SLOTS && i < vanilla.length; i++) {
                if (vanilla[i] != null && !vanilla[i].getType().isAir()) {
                    inv.setItem(i, vanilla[i].clone());
                }
            }
        }

        for (int idx = 0; idx < visibleExtra; idx++) {
            int slot = extraOffset + idx;
            ItemStack item = (idx < stored.length) ? stored[idx] : null;
            if (item != null && !item.getType().isAir()) {
                inv.setItem(slot, item);
            } else if (idx >= allowedExtra) {
                inv.setItem(slot, buildLockedPane(cfg));
            }
        }

        openSessions.put(uuid, holder);
        player.openInventory(inv);
        cfg.extraEcOpenSound().play(player);
    }

    // ------------------------------------------------------------------ Anti-Dupe & Read-Only Guards

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof ExtraEnderchestHolder holder)) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            event.setCancelled(true);
            return;
        }
        if (!player.isOnline() || player.isDead() || !holder.owner().equals(player.getUniqueId())) {
            event.setCancelled(true);
            player.closeInventory();
            return;
        }

        Inventory top = event.getView().getTopInventory();
        int topSize = top.getSize();
        int unlockedEnd = holder.extraOffset() + holder.allowedExtraSlots();
        int rawSlot = event.getRawSlot();
        PerkConfig cfg = plugin.perkConfig();

        // Block any direct click inside locked/read-only pane slots or placing into read-only slots.
        if (rawSlot >= 0 && rawSlot < topSize) {
            if (isLockedPane(event.getCurrentItem())) {
                event.setCancelled(true);
                notifyReadOnly(player, cfg);
                return;
            }
            if (rawSlot >= unlockedEnd) {
                // Overflow slot: allow taking out only, never inserting or swapping in.
                InventoryAction action = event.getAction();
                ClickType click = event.getClick();
                boolean isTakeOnly = (action == InventoryAction.PICKUP_ALL
                        || action == InventoryAction.PICKUP_HALF
                        || action == InventoryAction.PICKUP_ONE
                        || action == InventoryAction.PICKUP_SOME
                        || action == InventoryAction.MOVE_TO_OTHER_INVENTORY
                        || action == InventoryAction.DROP_ONE_SLOT
                        || action == InventoryAction.DROP_ALL_SLOT)
                        && (event.getCursor() == null || event.getCursor().getType().isAir())
                        && click != ClickType.NUMBER_KEY
                        && click != ClickType.SWAP_OFFHAND;
                if (!isTakeOnly) {
                    event.setCancelled(true);
                    notifyReadOnly(player, cfg);
                }
            }
            return;
        }

        // Shift-click from player inventory: only allow into unlocked slots [0, unlockedEnd).
        if (event.isShiftClick() && rawSlot >= topSize && unlockedEnd < topSize) {
            ItemStack moving = event.getCurrentItem();
            if (moving == null || moving.getType().isAir()) {
                return;
            }
            event.setCancelled(true);
            ItemStack remainder = insertIntoRange(top, moving.clone(), 0, unlockedEnd);
            event.setCurrentItem(remainder.getType().isAir() ? null : remainder);
            if (!remainder.getType().isAir()) {
                notifyReadOnly(player, cfg);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof ExtraEnderchestHolder holder)) {
            return;
        }
        int unlockedEnd = holder.extraOffset() + holder.allowedExtraSlots();
        int topSize = event.getView().getTopInventory().getSize();
        for (int slot : event.getRawSlots()) {
            if (slot >= unlockedEnd && slot < topSize) {
                event.setCancelled(true);
                if (event.getWhoClicked() instanceof Player player) {
                    notifyReadOnly(player, plugin.perkConfig());
                }
                return;
            }
        }
    }

    // ------------------------------------------------------------------ Save / Lifecycle Events

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof ExtraEnderchestHolder holder)) {
            return;
        }
        Player player = event.getPlayer() instanceof Player p ? p : null;
        flushSession(player, holder, true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        ExtraEnderchestHolder holder = openSessions.get(event.getPlayer().getUniqueId());
        if (holder != null) {
            flushSession(event.getPlayer(), holder, false);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        ExtraEnderchestHolder holder = openSessions.get(event.getPlayer().getUniqueId());
        if (holder != null) {
            flushSession(event.getPlayer(), holder, false);
        }
    }

    private void flushSession(Player player, ExtraEnderchestHolder holder, boolean playCloseSound) {
        if (!openSessions.remove(holder.owner(), holder)) {
            return;
        }
        Inventory inv = holder.getInventory();
        if (inv != null) {
            if (holder.includesVanilla() && player != null) {
                ItemStack[] vanilla = new ItemStack[VANILLA_SLOTS];
                for (int i = 0; i < VANILLA_SLOTS; i++) {
                    ItemStack item = inv.getItem(i);
                    vanilla[i] = (item != null && !item.getType().isAir()) ? item.clone() : null;
                }
                player.getEnderChest().setContents(vanilla);
            }

            int extraLen = inv.getSize() - holder.extraOffset();
            ItemStack[] extra = new ItemStack[Math.max(0, extraLen)];
            for (int i = 0; i < extra.length; i++) {
                ItemStack item = inv.getItem(holder.extraOffset() + i);
                if (item != null && !item.getType().isAir() && !isLockedPane(item)) {
                    extra[i] = item.clone();
                } else {
                    extra[i] = null;
                }
            }
            storage.saveExtraItems(holder.owner(), extra);
        }
        if (playCloseSound && player != null && player.isOnline()) {
            plugin.perkConfig().extraEcCloseSound().play(player);
        }
    }

    // ------------------------------------------------------------------ Helpers

    private ItemStack insertIntoRange(Inventory inv, ItemStack stack, int startInclusive, int endExclusive) {
        int remaining = stack.getAmount();
        int maxStack = stack.getMaxStackSize();

        // Pass 1: top up matching stacks.
        for (int s = startInclusive; s < endExclusive && remaining > 0; s++) {
            ItemStack existing = inv.getItem(s);
            if (existing != null && existing.isSimilar(stack) && existing.getAmount() < maxStack) {
                int add = Math.min(remaining, maxStack - existing.getAmount());
                existing.setAmount(existing.getAmount() + add);
                remaining -= add;
            }
        }
        // Pass 2: fill empty slots.
        for (int s = startInclusive; s < endExclusive && remaining > 0; s++) {
            ItemStack existing = inv.getItem(s);
            if (existing == null || existing.getType().isAir()) {
                int add = Math.min(remaining, maxStack);
                ItemStack placed = stack.clone();
                placed.setAmount(add);
                inv.setItem(s, placed);
                remaining -= add;
            }
        }
        if (remaining <= 0) {
            return ItemStack.empty();
        }
        ItemStack out = stack.clone();
        out.setAmount(remaining);
        return out;
    }

    private ItemStack buildLockedPane(PerkConfig cfg) {
        ItemStack pane = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(cfg.lockedSlotNameComponent());
            meta.lore(cfg.lockedSlotLoreComponents());
            meta.getPersistentDataContainer().set(lockedKey, PersistentDataType.BYTE, (byte) 1);
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private boolean isLockedPane(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(lockedKey, PersistentDataType.BYTE);
    }

    private void notifyReadOnly(Player player, PerkConfig cfg) {
        plugin.messages().actionBar(player, "extraec-readonly");
        if (cfg != null) {
            cfg.extraEcErrorSound().play(player);
        }
    }

    private static int roundUpToRow(int slots) {
        if (slots <= 0) {
            return 0;
        }
        return ((slots + 8) / 9) * 9;
    }
}
