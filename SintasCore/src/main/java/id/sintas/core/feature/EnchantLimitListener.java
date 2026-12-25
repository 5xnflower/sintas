package id.sintas.core.feature;

import com.destroystokyo.paper.event.player.PlayerArmorChangeEvent;
import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.EnumSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * KONSEP 5: Batas enchant & larangan (Netherite armor max Prot III, Diamond armor max Prot IV,
 * Netherite sword & tools max Sharpness V, larang Knockback pada sword, larang semua enchant
 * pada Mace, serta cooldown Mace per pemain).
 */
public final class EnchantLimitListener implements Listener {

    private static final Set<Material> NETHERITE_ARMOR = EnumSet.of(
            Material.NETHERITE_HELMET,
            Material.NETHERITE_CHESTPLATE,
            Material.NETHERITE_LEGGINGS,
            Material.NETHERITE_BOOTS
    );

    private static final Set<Material> DIAMOND_ARMOR = EnumSet.of(
            Material.DIAMOND_HELMET,
            Material.DIAMOND_CHESTPLATE,
            Material.DIAMOND_LEGGINGS,
            Material.DIAMOND_BOOTS
    );

    private static final Set<Material> NETHERITE_TOOLS = EnumSet.of(
            Material.NETHERITE_SWORD,
            Material.NETHERITE_AXE,
            Material.NETHERITE_PICKAXE,
            Material.NETHERITE_SHOVEL,
            Material.NETHERITE_HOE,
            Material.NETHERITE_SPEAR
    );

    private final SintasCore plugin;
    private final Map<UUID, Long> maceCooldowns = new ConcurrentHashMap<>();

    public EnchantLimitListener(SintasCore plugin) {
        this.plugin = plugin;
    }

    /** Menyesuaikan enchant item yang ada di semua pemain online (dipanggil saat reload). */
    public void sanitizeAllOnline() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            sanitizeInventory(player);
        }
    }

    private void sanitizeInventory(Player player) {
        if (!plugin.settings().enchantLimitsEnabled()) {
            return;
        }
        ItemStack[] contents = player.getInventory().getContents();
        boolean changed = false;
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (sanitizeItem(item)) {
                contents[i] = item;
                changed = true;
            }
        }
        if (changed) {
            player.getInventory().setContents(contents);
        }
        ItemStack cursor = player.getItemOnCursor();
        if (sanitizeItem(cursor)) {
            player.setItemOnCursor(cursor);
        }
    }

    /**
     * Menyesuaikan enchant pada ItemStack sesuai aturan server.
     *
     * @return true jika item dimodifikasi.
     */
    public boolean sanitizeItem(ItemStack item) {
        Settings s = plugin.settings();
        if (!s.enchantLimitsEnabled() || item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (!meta.hasEnchants()) {
            return false;
        }

        Material type = item.getType();
        if (type == Material.MACE && s.maceBlockAllEnchants()) {
            meta.removeEnchantments();
            item.setItemMeta(meta);
            return true;
        }

        boolean modified = false;
        if (Tag.ITEMS_SWORDS.isTagged(type) && s.blockSwordKnockback() && meta.hasEnchant(Enchantment.KNOCKBACK)) {
            meta.removeEnchant(Enchantment.KNOCKBACK);
            modified = true;
        }
        if (NETHERITE_ARMOR.contains(type)) {
            modified |= clampEnchant(meta, Enchantment.PROTECTION, s.netheriteArmorMaxProtection());
        }
        if (DIAMOND_ARMOR.contains(type)) {
            modified |= clampEnchant(meta, Enchantment.PROTECTION, s.diamondArmorMaxProtection());
        }
        if (NETHERITE_TOOLS.contains(type)) {
            modified |= clampEnchant(meta, Enchantment.SHARPNESS, s.netheriteToolsMaxSharpness());
        }

        if (modified) {
            item.setItemMeta(meta);
        }
        return modified;
    }

    private static boolean clampEnchant(ItemMeta meta, Enchantment enchant, int max) {
        if (max < 0 || !meta.hasEnchant(enchant)) {
            return false;
        }
        int current = meta.getEnchantLevel(enchant);
        if (current <= max) {
            return false;
        }
        if (max == 0) {
            meta.removeEnchant(enchant);
        } else {
            meta.addEnchant(enchant, max, true);
        }
        return true;
    }

    private void notifySanitized(Player player, Material type) {
        if (type == Material.MACE) {
            plugin.messages().actionBar(player, "mace-enchant-blocked");
        } else {
            plugin.messages().actionBar(player, "enchant-capped");
        }
    }

    // ------------------------------------------------------------------ Enchanting Table

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEnchantItem(EnchantItemEvent event) {
        Settings s = plugin.settings();
        if (!s.enchantLimitsEnabled()) {
            return;
        }
        Material type = event.getItem().getType();
        if (type == Material.MACE && s.maceBlockAllEnchants()) {
            event.setCancelled(true);
            plugin.messages().actionBar(event.getEnchanter(), "mace-enchant-blocked");
            return;
        }

        Map<Enchantment, Integer> toAdd = event.getEnchantsToAdd();
        boolean modified = false;
        Iterator<Map.Entry<Enchantment, Integer>> it = toAdd.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Enchantment, Integer> entry = it.next();
            Enchantment ench = entry.getKey();
            int level = entry.getValue();

            if (Tag.ITEMS_SWORDS.isTagged(type) && s.blockSwordKnockback() && ench.equals(Enchantment.KNOCKBACK)) {
                it.remove();
                modified = true;
                continue;
            }
            int cap = -1;
            if (ench.equals(Enchantment.PROTECTION)) {
                if (NETHERITE_ARMOR.contains(type)) {
                    cap = s.netheriteArmorMaxProtection();
                } else if (DIAMOND_ARMOR.contains(type)) {
                    cap = s.diamondArmorMaxProtection();
                }
            } else if (ench.equals(Enchantment.SHARPNESS) && NETHERITE_TOOLS.contains(type)) {
                cap = s.netheriteToolsMaxSharpness();
            }

            if (cap >= 0 && level > cap) {
                if (cap == 0) {
                    it.remove();
                } else {
                    entry.setValue(cap);
                }
                modified = true;
            }
        }

        if (modified) {
            if (toAdd.isEmpty()) {
                event.setCancelled(true);
            }
            plugin.messages().actionBar(event.getEnchanter(), "enchant-capped");
        }
    }

    // ------------------------------------------------------------------ Anvil & Smithing

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        Settings s = plugin.settings();
        if (!s.enchantLimitsEnabled()) {
            return;
        }
        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }
        ItemStack first = event.getInventory().getItem(0);
        ItemStack second = event.getInventory().getItem(1);

        if (result.getType() == Material.MACE && s.maceBlockAllEnchants()
                && result.hasItemMeta() && result.getItemMeta().hasEnchants()) {
            if (second != null && second.getType() == Material.ENCHANTED_BOOK) {
                event.setResult(null);
                return;
            }
            ItemStack clone = result.clone();
            sanitizeItem(clone);
            event.setResult(clone);
            return;
        }

        ItemStack clone = result.clone();
        if (sanitizeItem(clone)) {
            if (first != null && second != null && second.getType() == Material.ENCHANTED_BOOK && clone.equals(first)) {
                event.setResult(null);
            } else {
                event.setResult(clone);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareSmithing(PrepareSmithingEvent event) {
        if (!plugin.settings().enchantLimitsEnabled()) {
            return;
        }
        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }
        ItemStack clone = result.clone();
        if (sanitizeItem(clone)) {
            event.setResult(clone);
        }
    }

    // ------------------------------------------------------------------ Pengaman Inventory

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        ItemStack stack = event.getItem().getItemStack();
        if (sanitizeItem(stack)) {
            event.getItem().setItemStack(stack);
            notifySanitized(player, stack.getType());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !plugin.settings().enchantLimitsEnabled()) {
            return;
        }
        if (event.getSlotType() != InventoryType.SlotType.RESULT) {
            ItemStack current = event.getCurrentItem();
            if (sanitizeItem(current)) {
                event.setCurrentItem(current);
                notifySanitized(player, current.getType());
            }
        }
        ItemStack cursor = event.getCursor();
        if (sanitizeItem(cursor)) {
            player.setItemOnCursor(cursor);
            notifySanitized(player, cursor.getType());
        }
    }

    @EventHandler
    public void onArmorChange(PlayerArmorChangeEvent event) {
        ItemStack newItem = event.getNewItem();
        if (newItem == null || newItem.getType().isAir()) {
            return;
        }
        ItemStack clone = newItem.clone();
        if (sanitizeItem(clone)) {
            event.getPlayer().getInventory().setItem(event.getSlot(), clone);
            notifySanitized(event.getPlayer(), clone.getType());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        sanitizeInventory(player);

        Long expiry = maceCooldowns.get(player.getUniqueId());
        if (expiry != null) {
            long remainingMs = expiry - System.currentTimeMillis();
            if (remainingMs > 0) {
                int ticks = Math.max(1, (int) Math.ceil(remainingMs / 50.0));
                player.setCooldown(Material.MACE, ticks);
            } else {
                maceCooldowns.remove(player.getUniqueId());
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        Long expiry = maceCooldowns.get(uuid);
        if (expiry != null && System.currentTimeMillis() >= expiry) {
            maceCooldowns.remove(uuid);
        }
    }

    // ------------------------------------------------------------------ Cooldown Mace

    private static boolean isMeleeCause(EntityDamageEvent.DamageCause cause) {
        return cause == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || cause == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamageLowest(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || !isMeleeCause(event.getCause())) {
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (sanitizeItem(hand)) {
            player.getInventory().setItemInMainHand(hand);
            notifySanitized(player, hand.getType());
        }

        Settings s = plugin.settings();
        if (hand.getType() != Material.MACE || s.maceCooldownSeconds() <= 0) {
            return;
        }
        if (s.maceCooldownOnlyOnPlayers() && !(event.getEntity() instanceof Player)) {
            return;
        }

        Long expiry = maceCooldowns.get(player.getUniqueId());
        if (expiry != null) {
            long remainingMs = expiry - System.currentTimeMillis();
            if (remainingMs > 0) {
                event.setCancelled(true);
                long remainingSeconds = (long) Math.ceil(remainingMs / 1000.0);
                plugin.messages().actionBar(player, "mace-cooldown",
                        Placeholder.unparsed("time", formatDuration(remainingSeconds)));
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamageMonitor(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || !isMeleeCause(event.getCause())) {
            return;
        }
        Settings s = plugin.settings();
        if (s.maceCooldownSeconds() <= 0) {
            return;
        }
        if (player.getInventory().getItemInMainHand().getType() != Material.MACE) {
            return;
        }
        if (s.maceCooldownOnlyOnPlayers() && !(event.getEntity() instanceof Player)) {
            return;
        }
        long cdSeconds = s.maceCooldownSeconds();
        maceCooldowns.put(player.getUniqueId(), System.currentTimeMillis() + cdSeconds * 1000L);
        player.setCooldown(Material.MACE, (int) Math.min(Integer.MAX_VALUE, cdSeconds * 20L));
    }

    static String formatDuration(long seconds) {
        if (seconds < 60) {
            return seconds + "s";
        }
        long minutes = seconds / 60;
        long rem = seconds % 60;
        return rem == 0 ? minutes + "m" : minutes + "m " + rem + "s";
    }
}
