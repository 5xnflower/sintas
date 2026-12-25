package id.sintas.core.feature;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import io.papermc.paper.event.player.PlayerItemCooldownEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * KONSEP 5: Batas penyimpanan inventory (Totem max 1, Cobweb/Golden Apple/XP Bottle max 128)
 * serta Ender Pearl max 8 per stack dengan cooldown 15 detik.
 */
public final class InventoryLimitListener implements Listener {

    private static final long NOTIFY_COOLDOWN_MS = 1500L;

    private final SintasCore plugin;
    private final Map<UUID, Long> pearlCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastLimitNotify = new ConcurrentHashMap<>();
    private final Set<UUID> scheduledAudits = ConcurrentHashMap.newKeySet();

    public InventoryLimitListener(SintasCore plugin) {
        this.plugin = plugin;
    }

    /** Menjalankan pemeriksaan batas inventory & stack pearl untuk semua pemain online. */
    public void enforceAllOnline() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            enforcePlayer(player);
        }
    }

    private void scheduleAudit(Player player) {
        UUID uuid = player.getUniqueId();
        if (!scheduledAudits.add(uuid)) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            scheduledAudits.remove(uuid);
            if (player.isOnline()) {
                enforcePlayer(player);
            }
        });
    }

    public void enforcePlayer(Player player) {
        if (!player.isOnline()) {
            return;
        }
        Settings s = plugin.settings();

        if (s.enderPearlEnabled()) {
            enforceEnderPearlStacks(player, s);
        }

        if (s.inventoryLimitsEnabled() && !s.inventoryMaxItems().isEmpty()) {
            for (Map.Entry<Material, Integer> entry : s.inventoryMaxItems().entrySet()) {
                enforceMaterialLimit(player, entry.getKey(), entry.getValue());
            }
        }
    }

    // ------------------------------------------------------------------ Ender Pearl Stack

    private static boolean normalizeEnderPearl(ItemStack item, Settings s) {
        if (!s.enderPearlEnabled() || item == null || item.getType() != Material.ENDER_PEARL) {
            return false;
        }
        int targetMax = Math.max(1, Math.min(99, s.enderPearlMaxStackSize()));
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        if (targetMax == Material.ENDER_PEARL.getMaxStackSize()) {
            if (!meta.hasMaxStackSize()) {
                return false;
            }
            meta.setMaxStackSize(null);
            item.setItemMeta(meta);
            return true;
        }
        if (meta.hasMaxStackSize() && meta.getMaxStackSize() == targetMax) {
            return false;
        }
        meta.setMaxStackSize(targetMax);
        item.setItemMeta(meta);
        return true;
    }

    private void enforceEnderPearlStacks(Player player, Settings s) {
        int targetMax = Math.max(1, Math.min(99, s.enderPearlMaxStackSize()));
        PlayerInventory inv = player.getInventory();
        ItemStack[] contents = inv.getContents();
        boolean changed = false;
        List<ItemStack> overflow = new ArrayList<>();

        for (int i = 0; i < contents.length; i++) {
            ItemStack stack = contents[i];
            if (stack == null || stack.getType() != Material.ENDER_PEARL) {
                continue;
            }
            if (normalizeEnderPearl(stack, s)) {
                changed = true;
            }
            if (stack.getAmount() > targetMax) {
                int excess = stack.getAmount() - targetMax;
                stack.setAmount(targetMax);
                changed = true;
                splitIntoOverflow(stack, excess, targetMax, overflow, s);
            }
        }

        if (changed) {
            inv.setContents(contents);
        }

        ItemStack cursor = player.getItemOnCursor();
        if (cursor != null && cursor.getType() == Material.ENDER_PEARL) {
            boolean cursorChanged = normalizeEnderPearl(cursor, s);
            if (cursor.getAmount() > targetMax) {
                int excess = cursor.getAmount() - targetMax;
                cursor.setAmount(targetMax);
                cursorChanged = true;
                splitIntoOverflow(cursor, excess, targetMax, overflow, s);
            }
            if (cursorChanged) {
                player.setItemOnCursor(cursor);
            }
        }

        if (!overflow.isEmpty()) {
            Location dropLoc = player.getLocation();
            for (ItemStack extra : overflow) {
                Map<Integer, ItemStack> left = inv.addItem(extra);
                for (ItemStack unplaced : left.values()) {
                    dropItem(dropLoc, unplaced);
                }
            }
        }
    }

    private static void splitIntoOverflow(ItemStack template, int excess, int maxPerStack,
                                          List<ItemStack> overflow, Settings s) {
        int remaining = excess;
        while (remaining > 0) {
            int amount = Math.min(remaining, maxPerStack);
            ItemStack clone = template.clone();
            clone.setAmount(amount);
            normalizeEnderPearl(clone, s);
            overflow.add(clone);
            remaining -= amount;
        }
    }

    // ------------------------------------------------------------------ Batas Jumlah Material

    private int countMaterial(Player player, Material mat) {
        int total = 0;
        for (ItemStack stack : player.getInventory().getContents()) {
            if (stack != null && stack.getType() == mat) {
                total += stack.getAmount();
            }
        }
        ItemStack cursor = player.getItemOnCursor();
        if (cursor != null && cursor.getType() == mat) {
            total += cursor.getAmount();
        }
        return total;
    }

    private void enforceMaterialLimit(Player player, Material mat, int max) {
        int total = countMaterial(player, mat);
        if (total <= max) {
            return;
        }

        int toRemove = total - max;
        List<ItemStack> drops = new ArrayList<>();

        // 1. Cursor terlebih dahulu
        ItemStack cursor = player.getItemOnCursor();
        if (toRemove > 0 && cursor != null && cursor.getType() == mat) {
            int take = Math.min(toRemove, cursor.getAmount());
            ItemStack dropped = cursor.clone();
            dropped.setAmount(take);
            drops.add(dropped);
            int remain = cursor.getAmount() - take;
            if (remain <= 0) {
                player.setItemOnCursor(null);
            } else {
                cursor.setAmount(remain);
                player.setItemOnCursor(cursor);
            }
            toRemove -= take;
        }

        PlayerInventory inv = player.getInventory();
        ItemStack[] contents = inv.getContents();
        boolean changed = false;

        // 2. Storage (35..9), 3. Hotbar (8..0), 4. Armor/Offhand (contents.length-1..36)
        // Dengan urutan ini, totem di offhand dan item hotbar dipertahankan paling akhir.
        toRemove = stripRange(contents, mat, toRemove, 35, 9, drops);
        if (toRemove > 0) {
            toRemove = stripRange(contents, mat, toRemove, 8, 0, drops);
        }
        if (toRemove > 0 && contents.length > 36) {
            stripRange(contents, mat, toRemove, contents.length - 1, 36, drops);
        }

        if (!drops.isEmpty()) {
            // Update inventory jika ada slot yang berubah
            changed = true;
            inv.setContents(contents);
            Location loc = player.getLocation();
            for (ItemStack drop : drops) {
                dropItem(loc, drop);
            }
            notifyLimit(player, mat, max);
        }
        if (changed) {
            player.updateInventory();
        }
    }

    private static int stripRange(ItemStack[] contents, Material mat, int toRemove,
                                  int startInclusive, int endInclusive, List<ItemStack> drops) {
        int remaining = toRemove;
        for (int i = startInclusive; i >= endInclusive && remaining > 0; i--) {
            if (i < 0 || i >= contents.length) {
                continue;
            }
            ItemStack stack = contents[i];
            if (stack == null || stack.getType() != mat) {
                continue;
            }
            int take = Math.min(remaining, stack.getAmount());
            ItemStack dropped = stack.clone();
            dropped.setAmount(take);
            drops.add(dropped);
            int left = stack.getAmount() - take;
            if (left <= 0) {
                contents[i] = null;
            } else {
                stack.setAmount(left);
            }
            remaining -= take;
        }
        return remaining;
    }

    private static void dropItem(Location loc, ItemStack stack) {
        Item dropped = loc.getWorld().dropItemNaturally(loc, stack);
        dropped.setPickupDelay(20);
    }

    private boolean isTracked(ItemStack item, Settings s) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        Material type = item.getType();
        return (s.enderPearlEnabled() && type == Material.ENDER_PEARL)
                || (s.inventoryLimitsEnabled() && s.inventoryMaxItems().containsKey(type));
    }

    private void notifyLimit(Player player, Material mat, int max) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long last = lastLimitNotify.get(uuid);
        if (last != null && now - last < NOTIFY_COOLDOWN_MS) {
            return;
        }
        lastLimitNotify.put(uuid, now);
        plugin.messages().actionBar(player, "inventory-limit",
                Placeholder.unparsed("max", String.valueOf(max)),
                Placeholder.unparsed("item", formatMaterialName(mat)));
    }

    private static String formatMaterialName(Material mat) {
        String[] parts = mat.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) {
                continue;
            }
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(parts[i].charAt(0))).append(parts[i].substring(1));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ Item Events

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        Settings s = plugin.settings();
        if (!s.enderPearlEnabled()) {
            return;
        }
        ItemStack stack = event.getEntity().getItemStack();
        if (normalizeEnderPearl(stack, s)) {
            event.getEntity().setItemStack(stack);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Settings s = plugin.settings();
        Item itemEntity = event.getItem();
        ItemStack stack = itemEntity.getItemStack();
        Material type = stack.getType();

        if (s.enderPearlEnabled() && type == Material.ENDER_PEARL) {
            if (normalizeEnderPearl(stack, s)) {
                itemEntity.setItemStack(stack);
            }
            scheduleAudit(player);
        }

        if (!s.inventoryLimitsEnabled()) {
            return;
        }
        Integer limit = s.inventoryMaxItems().get(type);
        if (limit == null) {
            return;
        }

        int current = countMaterial(player, type);
        int canTake = limit - current;
        if (canTake <= 0) {
            event.setCancelled(true);
            notifyLimit(player, type, limit);
            return;
        }

        if (stack.getAmount() > canTake) {
            event.setCancelled(true);
            ItemStack toAdd = stack.clone();
            toAdd.setAmount(canTake);
            Map<Integer, ItemStack> left = player.getInventory().addItem(toAdd);
            int notAdded = 0;
            for (ItemStack rem : left.values()) {
                notAdded += rem.getAmount();
            }
            int actuallyAdded = canTake - notAdded;
            int remainingOnGround = stack.getAmount() - actuallyAdded;
            if (remainingOnGround <= 0) {
                itemEntity.remove();
            } else {
                ItemStack groundCopy = stack.clone();
                groundCopy.setAmount(remainingOnGround);
                itemEntity.setItemStack(groundCopy);
            }
            if (actuallyAdded > 0) {
                notifyLimit(player, type, limit);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Settings s = plugin.settings();
        ItemStack current = event.getCurrentItem();
        if (s.enderPearlEnabled() && current != null && current.getType() == Material.ENDER_PEARL) {
            if (normalizeEnderPearl(current, s)) {
                event.setCurrentItem(current);
            }
        }

        // Proaktif: cegah shift-click dari container luar jika batas inventory sudah penuh.
        Inventory clicked = event.getClickedInventory();
        if (s.inventoryLimitsEnabled()
                && clicked != null
                && !clicked.equals(player.getInventory())
                && event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY
                && current != null) {
            Integer limit = s.inventoryMaxItems().get(current.getType());
            if (limit != null && countMaterial(player, current.getType()) >= limit) {
                event.setCancelled(true);
                notifyLimit(player, current.getType(), limit);
                return;
            }
        }

        boolean needsAudit = isTracked(current, s) || isTracked(event.getCursor(), s);
        if (!needsAudit) {
            int hotbar = event.getHotbarButton();
            if (hotbar >= 0 && hotbar < 9) {
                needsAudit = isTracked(player.getInventory().getItem(hotbar), s);
            } else if (event.getClick().name().equals("SWAP_OFFHAND")) {
                needsAudit = isTracked(player.getInventory().getItemInOffHand(), s);
            }
        }
        if (needsAudit) {
            scheduleAudit(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && isTracked(event.getOldCursor(), plugin.settings())) {
            scheduleAudit(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (event.getWhoClicked() instanceof Player player
                && isTracked(event.getRecipe().getResult(), plugin.settings())) {
            scheduleAudit(player);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            scheduleAudit(player);
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        scheduleAudit(event.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        scheduleAudit(player);

        Long expiry = pearlCooldowns.get(player.getUniqueId());
        if (expiry != null) {
            long remainingMs = expiry - System.currentTimeMillis();
            if (remainingMs > 0) {
                int ticks = Math.max(1, (int) Math.ceil(remainingMs / 50.0));
                player.setCooldown(Material.ENDER_PEARL, ticks);
            } else {
                pearlCooldowns.remove(player.getUniqueId());
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        lastLimitNotify.remove(uuid);
        Long expiry = pearlCooldowns.get(uuid);
        if (expiry != null && System.currentTimeMillis() >= expiry) {
            pearlCooldowns.remove(uuid);
        }
    }

    // ------------------------------------------------------------------ Cooldown Ender Pearl

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemCooldown(PlayerItemCooldownEvent event) {
        Settings s = plugin.settings();
        if (!s.enderPearlEnabled() || s.enderPearlCooldownSeconds() <= 0
                || event.getType() != Material.ENDER_PEARL) {
            return;
        }
        UUID uuid = event.getPlayer().getUniqueId();
        long now = System.currentTimeMillis();
        Long expiry = pearlCooldowns.get(uuid);
        if (expiry != null && now < expiry) {
            int remTicks = Math.max(1, (int) Math.ceil((expiry - now) / 50.0));
            if (event.getCooldown() < remTicks) {
                event.setCooldown(remTicks);
            }
        } else if (event.getCooldown() > 0) {
            event.setCooldown(s.enderPearlCooldownSeconds() * 20);
            pearlCooldowns.put(uuid, now + s.enderPearlCooldownSeconds() * 1000L);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPearlLaunch(PlayerLaunchProjectileEvent event) {
        Settings s = plugin.settings();
        if (!s.enderPearlEnabled() || s.enderPearlCooldownSeconds() <= 0
                || !(event.getProjectile() instanceof EnderPearl)) {
            return;
        }
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long expiry = pearlCooldowns.get(uuid);
        if (expiry != null && now < expiry) {
            event.setCancelled(true);
            notifyPearlCooldown(player, expiry - now);
            return;
        }
        pearlCooldowns.put(uuid, now + s.enderPearlCooldownSeconds() * 1000L);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPearlInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.ENDER_PEARL) {
            return;
        }
        Settings s = plugin.settings();
        if (!s.enderPearlEnabled() || s.enderPearlCooldownSeconds() <= 0) {
            return;
        }
        Player player = event.getPlayer();
        Long expiry = pearlCooldowns.get(player.getUniqueId());
        if (expiry != null) {
            long remainingMs = expiry - System.currentTimeMillis();
            if (remainingMs > 0) {
                event.setUseItemInHand(Event.Result.DENY);
                notifyPearlCooldown(player, remainingMs);
            }
        }
    }

    private void notifyPearlCooldown(Player player, long remainingMs) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long last = lastLimitNotify.get(uuid);
        if (last != null && now - last < NOTIFY_COOLDOWN_MS) {
            return;
        }
        lastLimitNotify.put(uuid, now);
        long remainingSeconds = (long) Math.ceil(remainingMs / 1000.0);
        plugin.messages().actionBar(player, "pearl-cooldown",
                Placeholder.unparsed("time", EnchantLimitListener.formatDuration(remainingSeconds)));
    }
}
