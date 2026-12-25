package id.sintas.core.feature;

import id.sintas.core.SintasCore;
import id.sintas.core.bounty.BountyManager;
import id.sintas.core.config.Settings;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.AnimalTamer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * KONSEP 3: Skill pemain santai (0 Bounty, PvP OFF, tidak dalam Combat Tag):
 * - Pickaxe / Axe: klik kanan -> actionbar "You raised your pickaxe/axe", lalu saat menghancurkan
 *   blok berikutnya memberi Haste II (15 detik, cooldown 120 detik).
 * - Sword: klik kanan -> actionbar "You ready your sword" & langsung memberi Speed II (15 detik,
 *   cooldown 60 detik).
 */
public final class CasualSkillListener implements Listener {

    private static final long NOTIFY_COOLDOWN_MS = 1500L;

    private enum ToolKind {
        PICKAXE,
        AXE
    }

    private record ArmedSkill(ToolKind kind, long expiresAt) {
    }

    private final SintasCore plugin;
    private final BountyManager bountyManager;
    private final Map<?, ?> externalCombatMap;

    private final Map<UUID, ArmedSkill> armedSkills = new ConcurrentHashMap<>();
    private final Map<UUID, Long> hasteCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> speedCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeHasteUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Long> activeSpeedUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Long> internalCombatTags = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastNotify = new ConcurrentHashMap<>();

    private Consumer<Player> combatTagCallback;

    public CasualSkillListener(SintasCore plugin, BountyManager bountyManager) {
        this.plugin = plugin;
        this.bountyManager = bountyManager;
        this.externalCombatMap = resolveExternalCombatMap(plugin);
    }

    public void setCombatTagCallback(Consumer<Player> callback) {
        this.combatTagCallback = callback;
    }

    private static Map<?, ?> resolveExternalCombatMap(SintasCore plugin) {
        Plugin ct = Bukkit.getPluginManager().getPlugin("CombatTag");
        if (ct == null || !ct.isEnabled()) {
            return null;
        }
        try {
            Class<?> clazz = Class.forName("wtf.wooly.combattag.CombatTag");
            Field field = clazz.getField("playersInCombat");
            Object value = field.get(null);
            if (value instanceof Map<?, ?> map) {
                plugin.getLogger().info("Hook CombatTag aktif untuk validasi skill.");
                return map;
            }
        } catch (ReflectiveOperationException ex) {
            plugin.getLogger().warning("Gagal membaca status CombatTag eksternal, memakai fallback internal: " + ex.getMessage());
        }
        return null;
    }

    public boolean isInCombatTag(UUID uuid) {
        if (externalCombatMap != null && externalCombatMap.containsKey(uuid)) {
            return true;
        }
        Long expiry = internalCombatTags.get(uuid);
        if (expiry != null) {
            if (System.currentTimeMillis() < expiry) {
                return true;
            }
            internalCombatTags.remove(uuid);
        }
        return false;
    }

    /** Batalkan skill siap/aktif ketika pemain punya Bounty 1+, menyalakan PvP, atau terkena Combat Tag. */
    public void cancelSkills(Player player) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        boolean cancelled = armedSkills.remove(uuid) != null;

        Long hasteUntil = activeHasteUntil.remove(uuid);
        if (hasteUntil != null && now < hasteUntil && player.hasPotionEffect(PotionEffectType.HASTE)) {
            player.removePotionEffect(PotionEffectType.HASTE);
            cancelled = true;
        }

        Long speedUntil = activeSpeedUntil.remove(uuid);
        if (speedUntil != null && now < speedUntil && player.hasPotionEffect(PotionEffectType.SPEED)) {
            player.removePotionEffect(PotionEffectType.SPEED);
            cancelled = true;
        }

        if (cancelled) {
            plugin.messages().actionBar(player, "skill-cancelled");
        }
    }

    private boolean checkEligibility(Player player, boolean silent) {
        UUID uuid = player.getUniqueId();
        if (bountyManager.getBounty(uuid) > 0) {
            if (!silent) {
                notifyThrottled(player, "skill-blocked-bounty");
            }
            return false;
        }
        if (bountyManager.isPvpEnabled(uuid)) {
            if (!silent) {
                notifyThrottled(player, "skill-blocked-pvp");
            }
            return false;
        }
        if (isInCombatTag(uuid)) {
            if (!silent) {
                notifyThrottled(player, "skill-blocked-combat");
            }
            return false;
        }
        return true;
    }

    private void notifyThrottled(Player player, String key, net.kyori.adventure.text.minimessage.tag.resolver.TagResolver... resolvers) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long last = lastNotify.get(uuid);
        if (last != null && now - last < NOTIFY_COOLDOWN_MS) {
            return;
        }
        lastNotify.put(uuid, now);
        plugin.messages().actionBar(player, key, resolvers);
    }

    private static ToolKind detectHasteTool(Material mat) {
        if (Tag.ITEMS_PICKAXES.isTagged(mat)) {
            return ToolKind.PICKAXE;
        }
        if (Tag.ITEMS_AXES.isTagged(mat)) {
            return ToolKind.AXE;
        }
        return null;
    }

    private static Player resolvePlayerAttacker(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            return shooter;
        }
        if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player source) {
            return source;
        }
        if (damager instanceof Tameable tameable && tameable.isTamed()) {
            AnimalTamer owner = tameable.getOwner();
            if (owner instanceof Player player) {
                return player;
            }
        }
        return null;
    }

    private static boolean isInteractiveBlock(Block block) {
        if (block == null) {
            return false;
        }
        Material type = block.getType();
        if (block.getState(false) instanceof Container) {
            return true;
        }
        return Tag.DOORS.isTagged(type)
                || Tag.TRAPDOORS.isTagged(type)
                || Tag.FENCE_GATES.isTagged(type)
                || Tag.BUTTONS.isTagged(type)
                || Tag.BEDS.isTagged(type)
                || Tag.WOODEN_SHELVES.isTagged(type)
                || Tag.ANVIL.isTagged(type)
                || Tag.SHULKER_BOXES.isTagged(type)
                || type == Material.LEVER
                || type == Material.CRAFTING_TABLE
                || type == Material.ENCHANTING_TABLE
                || type == Material.ENDER_CHEST
                || type == Material.GRINDSTONE
                || type == Material.SMITHING_TABLE
                || type == Material.LOOM
                || type == Material.CARTOGRAPHY_TABLE
                || type == Material.STONECUTTER
                || type == Material.BEACON
                || type == Material.BREWING_STAND
                || type == Material.RESPAWN_ANCHOR
                || type == Material.LECTERN
                || type == Material.BELL
                || type == Material.DECORATED_POT
                || type == Material.CHISELED_BOOKSHELF
                || type == Material.CRAFTER
                || type == Material.NOTE_BLOCK
                || type == Material.JUKEBOX
                || type == Material.REPEATER
                || type == Material.COMPARATOR
                || type == Material.DAYLIGHT_DETECTOR;
    }

    // ------------------------------------------------------------------ Events

    @EventHandler(priority = EventPriority.NORMAL)
    public void onInteract(PlayerInteractEvent event) {
        // Legacy right-click skill activation moved to /skill (Shift + Left Click) in SkillManager.
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        // Legacy right-click haste activation moved to /skill in SkillManager.
    }

    @EventHandler
    public void onSlotChange(PlayerItemHeldEvent event) {
        armedSkills.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPvpHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Player attacker = resolvePlayerAttacker(event.getDamager());
        if (attacker == null || attacker.equals(victim)) {
            return;
        }
        int fallbackSec = plugin.settings().skillCombatTagFallbackSeconds();
        if (fallbackSec > 0) {
            long until = System.currentTimeMillis() + fallbackSec * 1000L;
            internalCombatTags.put(attacker.getUniqueId(), until);
            internalCombatTags.put(victim.getUniqueId(), until);
        }
        cancelSkills(attacker);
        cancelSkills(victim);
        if (combatTagCallback != null) {
            combatTagCallback.accept(attacker);
            combatTagCallback.accept(victim);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        UUID uuid = event.getEntity().getUniqueId();
        internalCombatTags.remove(uuid);
        armedSkills.remove(uuid);
        activeHasteUntil.remove(uuid);
        activeSpeedUntil.remove(uuid);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        long now = System.currentTimeMillis();
        armedSkills.remove(uuid);
        lastNotify.remove(uuid);
        Long hasteCd = hasteCooldowns.get(uuid);
        if (hasteCd != null && now >= hasteCd) {
            hasteCooldowns.remove(uuid);
        }
        Long speedCd = speedCooldowns.get(uuid);
        if (speedCd != null && now >= speedCd) {
            speedCooldowns.remove(uuid);
        }
        Long tag = internalCombatTags.get(uuid);
        if (tag != null && now >= tag) {
            internalCombatTags.remove(uuid);
        }
    }
}
