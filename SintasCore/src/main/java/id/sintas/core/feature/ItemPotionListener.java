package id.sintas.core.feature;

import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import org.bukkit.Material;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.SpectralArrow;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.LingeringPotionSplashEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectTypeCategory;
import org.bukkit.potion.PotionType;
import org.bukkit.projectiles.BlockProjectileSource;
import org.bukkit.projectiles.ProjectileSource;

/**
 * KONSEP 5: Blokir Enchanted Golden Apple, semua Tipped Arrow, dan potion terlarang/debuff
 * (default whitelist: Speed I, Instant Health II, dan Turtle Master).
 */
public final class ItemPotionListener implements Listener {

    private final SintasCore plugin;

    public ItemPotionListener(SintasCore plugin) {
        this.plugin = plugin;
    }

    private boolean isBlockedPotion(ItemStack item) {
        Settings s = plugin.settings();
        if (!s.potionsEnabled() || item == null) {
            return false;
        }
        Material type = item.getType();
        if (type != Material.POTION && type != Material.SPLASH_POTION && type != Material.LINGERING_POTION) {
            return false;
        }
        if (!(item.getItemMeta() instanceof PotionMeta meta)) {
            return false;
        }

        if (meta.hasCustomEffects()) {
            if (s.potionMode() == Settings.PotionFilterMode.WHITELIST) {
                return true;
            }
            if (s.potionBlockCustomHarmful()) {
                for (PotionEffect effect : meta.getCustomEffects()) {
                    if (effect.getType().getCategory() == PotionEffectTypeCategory.HARMFUL) {
                        return true;
                    }
                }
            }
        }

        PotionType base = meta.getBasePotionType();
        if (base == null) {
            return false;
        }
        if (s.potionAlwaysAllowBase().contains(base)) {
            return false;
        }
        if (s.potionAllowedTypes().contains(base)) {
            return false;
        }
        if (s.potionMode() == Settings.PotionFilterMode.WHITELIST) {
            return true;
        }

        // Mode DEBUFF_ONLY
        if (s.potionBlockedTypes().contains(base)) {
            return true;
        }
        for (PotionEffect effect : base.getPotionEffects()) {
            if (effect.getType().getCategory() == PotionEffectTypeCategory.HARMFUL) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPlayerOrDispenserOrUnknown(ProjectileSource source) {
        return source == null || source instanceof Player || source instanceof BlockProjectileSource;
    }

    // ------------------------------------------------------------------ Interaksi & Konsumsi

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (event.useItemInHand() == Event.Result.DENY) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null || item.getType().isAir()) {
            return;
        }
        Settings s = plugin.settings();
        if (item.getType() == Material.ENCHANTED_GOLDEN_APPLE && s.blockEnchantedGapple()) {
            event.setUseItemInHand(Event.Result.DENY);
            plugin.messages().actionBar(event.getPlayer(), "egapple-blocked");
            return;
        }
        if (isBlockedPotion(item)) {
            event.setUseItemInHand(Event.Result.DENY);
            plugin.messages().actionBar(event.getPlayer(), "potion-blocked");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent event) {
        ItemStack item = event.getItem();
        if (item.getType() == Material.ENCHANTED_GOLDEN_APPLE && plugin.settings().blockEnchantedGapple()) {
            event.setCancelled(true);
            plugin.messages().actionBar(event.getPlayer(), "egapple-blocked");
            return;
        }
        if (isBlockedPotion(item)) {
            event.setCancelled(true);
            plugin.messages().actionBar(event.getPlayer(), "potion-blocked");
        }
    }

    // ------------------------------------------------------------------ Splash & Lingering Potion

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onLaunchProjectile(PlayerLaunchProjectileEvent event) {
        if (event.getProjectile() instanceof ThrownPotion && isBlockedPotion(event.getItemStack())) {
            event.setCancelled(true);
            plugin.messages().actionBar(event.getPlayer(), "potion-blocked");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPotionSplash(PotionSplashEvent event) {
        ThrownPotion potion = event.getPotion();
        if (isPlayerOrDispenserOrUnknown(potion.getShooter()) && isBlockedPotion(potion.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onLingeringSplash(LingeringPotionSplashEvent event) {
        ThrownPotion potion = event.getEntity();
        if (isPlayerOrDispenserOrUnknown(potion.getShooter()) && isBlockedPotion(potion.getItem())) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------ Tipped Arrow & Dispenser

    private static boolean isBlockedArrowMaterial(Material mat, Settings s) {
        return mat == Material.TIPPED_ARROW || (s.blockSpectralArrow() && mat == Material.SPECTRAL_ARROW);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onShootBow(EntityShootBowEvent event) {
        Settings s = plugin.settings();
        if (!(event.getEntity() instanceof Player player) || !s.blockTippedArrowUse()) {
            return;
        }
        ItemStack consumable = event.getConsumable();
        boolean isBlockedItem = consumable != null && isBlockedArrowMaterial(consumable.getType(), s);
        boolean isTippedProjectile = event.getProjectile() instanceof Arrow arrow
                && (arrow.getBasePotionType() != null || arrow.hasCustomEffects());
        boolean isSpectralProjectile = s.blockSpectralArrow() && event.getProjectile() instanceof SpectralArrow;
        if (isBlockedItem || isTippedProjectile || isSpectralProjectile) {
            event.setCancelled(true);
            plugin.messages().actionBar(player, "tipped-arrow-blocked");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        Settings s = plugin.settings();
        ItemStack item = event.getItem();
        if ((s.blockTippedArrowUse() && isBlockedArrowMaterial(item.getType(), s))
                || isBlockedPotion(item)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        Settings s = plugin.settings();
        if (!s.blockTippedArrowCraft()) {
            return;
        }
        ItemStack result = event.getInventory().getResult();
        if (result != null && isBlockedArrowMaterial(result.getType(), s)) {
            event.getInventory().setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafterCraft(CrafterCraftEvent event) {
        Settings s = plugin.settings();
        if (s.blockTippedArrowCraft() && isBlockedArrowMaterial(event.getResult().getType(), s)) {
            event.setCancelled(true);
        }
    }
}
