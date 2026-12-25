package id.sintas.core.feature;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Event;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.EntitiesLoadEvent;

/**
 * KONSEP 5: Crystal PvP, bed bombing, respawn anchor, dan TNT minecart / cart traps dilarang.
 */
public final class ExplosivePvpListener implements Listener {

    private final SintasCore plugin;

    public ExplosivePvpListener(SintasCore plugin) {
        this.plugin = plugin;
    }

    // ------------------------------------------------------------------ End Crystal

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        Settings s = plugin.settings();
        Entity entity = event.getEntity();

        if (entity instanceof EnderCrystal && s.crystalBlockPlacement()
                && !s.crystalAllowedEnvironments().contains(entity.getWorld().getEnvironment())) {
            event.setCancelled(true);
            notify(event.getPlayer(), "crystal-blocked");
            return;
        }

        if (entity instanceof ExplosiveMinecart && s.tntMinecartBlockSpawn()) {
            event.setCancelled(true);
            notify(event.getPlayer(), "tnt-minecart-blocked");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) {
            return;
        }
        Settings s = plugin.settings();
        Entity damager = event.getDamager();
        if ((damager instanceof EnderCrystal && s.crystalCancelPlayerDamage())
                || (damager instanceof ExplosiveMinecart && s.tntMinecartCancelPlayerDamage())) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------ Bed & Respawn Anchor

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) {
            return;
        }
        if (event.useInteractedBlock() == Event.Result.DENY) {
            return;
        }
        Settings s = plugin.settings();
        Block block = event.getClickedBlock();
        World world = block.getWorld();

        // World#isBedWorks() obsolete sejak 1.21.11 (tanpa pengganti); bed vanilla meledak di luar Overworld.
        if (s.bedBlockExplosion() && Tag.BEDS.isTagged(block.getType())
                && world.getEnvironment() != World.Environment.NORMAL) {
            event.setUseInteractedBlock(Event.Result.DENY);
            notify(event.getPlayer(), "bed-blocked");
            return;
        }

        if (s.anchorBlockExplosion() && block.getType() == Material.RESPAWN_ANCHOR && !world.isRespawnAnchorWorks()) {
            event.setUseInteractedBlock(Event.Result.DENY);
            // Cegah juga glowstone "terpakai" mengisi anchor.
            event.setUseItemInHand(Event.Result.DENY);
            notify(event.getPlayer(), "anchor-blocked");
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (plugin.settings().anchorBlockPlacement() && event.getBlockPlaced().getType() == Material.RESPAWN_ANCHOR) {
            event.setCancelled(true);
            notify(event.getPlayer(), "anchor-place-blocked");
        }
    }

    // Cadangan: ledakan yang bersumber dari bed / anchor.
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (isBlockedExplosiveBlock(event.getExplodedBlockState())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEntityDamageByBlock(EntityDamageByBlockEvent event) {
        if (event.getEntity() instanceof Player && isBlockedExplosiveBlock(event.getDamagerBlockState())) {
            event.setCancelled(true);
        }
    }

    private boolean isBlockedExplosiveBlock(BlockState state) {
        if (state == null) {
            return false;
        }
        Settings s = plugin.settings();
        Material type = state.getType();
        return (s.bedBlockExplosion() && Tag.BEDS.isTagged(type))
                || (s.anchorBlockExplosion() && type == Material.RESPAWN_ANCHOR);
    }

    // ------------------------------------------------------------------ TNT Minecart

    // Mencakup semua sumber spawn (pemain, dispenser, perintah, plugin).
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEntitySpawn(EntitySpawnEvent event) {
        if (event.getEntity() instanceof ExplosiveMinecart && plugin.settings().tntMinecartBlockSpawn()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (event.getItem().getType() == Material.TNT_MINECART && plugin.settings().tntMinecartBlockSpawn()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onExplosionPrime(ExplosionPrimeEvent event) {
        if (event.getEntity() instanceof ExplosiveMinecart && plugin.settings().tntMinecartBlockSpawn()) {
            event.setCancelled(true);
            event.getEntity().remove();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        if (!plugin.settings().tntMinecartRemoveOnChunkLoad()) {
            return;
        }
        for (Entity entity : event.getEntities()) {
            if (entity instanceof ExplosiveMinecart) {
                entity.remove();
            }
        }
    }

    // ------------------------------------------------------------------ util

    private void notify(Player player, String key) {
        if (player != null) {
            plugin.messages().actionBar(player, key);
        }
    }
}
