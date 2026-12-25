package id.sintas.core.feature;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.PiglinAbstract;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.world.EntitiesLoadEvent;

import java.util.Set;

/**
 * KONSEP 1: Villager (semua varian) dinonaktifkan total untuk mencegah lag & trading.
 * Zombified Piglin tetap spawn & berperilaku normal, tetapi seluruh drop emas diblokir.
 */
public final class DisabledMobListener implements Listener {

    private final SintasCore plugin;

    public DisabledMobListener(SintasCore plugin) {
        this.plugin = plugin;
    }

    private boolean isDisabled(Entity entity) {
        Settings s = plugin.settings();
        return s.disabledMobsEnabled()
                && s.disabledMobTypes().contains(entity.getType())
                && !isExternalNpc(entity);
    }

    /** NPC dari plugin lain (mis. Citizens) memakai metadata "NPC" – jangan disentuh. */
    private static boolean isExternalNpc(Entity entity) {
        return entity.hasMetadata("NPC");
    }

    // Spawn natural, spawner, breeding, portal Nether, spawn egg, dll.
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        Settings s = plugin.settings();
        if (!s.disabledMobsEnabled() || !s.disabledMobTypes().contains(event.getEntityType())) {
            return;
        }
        if (s.allowedSpawnReasons().contains(event.getSpawnReason())) {
            return;
        }
        event.setCancelled(true);
    }

    // Piglin -> Zombified Piglin (Overworld), Babi kena petir, Zombie Villager disembuhkan, dll.
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onTransform(EntityTransformEvent event) {
        Settings s = plugin.settings();
        if (!s.disabledMobsEnabled()) {
            return;
        }
        boolean producesDisabled = event.getTransformedEntities().stream()
                .anyMatch(e -> s.disabledMobTypes().contains(e.getType()));
        if (!producesDisabled) {
            return;
        }
        event.setCancelled(true);

        // Piglin di Overworld akan terus mencoba berubah setiap tick jika hanya dibatalkan,
        // jadi hapus sumbernya agar tidak menjadi beban server.
        if (event.getEntity() instanceof PiglinAbstract) {
            event.getEntity().remove();
        }
    }

    // Villager bawaan worldgen (desa) atau sisa dari sebelum plugin dipasang.
    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        if (!plugin.settings().removeDisabledMobsOnChunkLoad()) {
            return;
        }
        for (Entity entity : event.getEntities()) {
            if (isDisabled(entity)) {
                entity.remove();
            }
        }
    }

    // Pengaman: blokir drop emas dari mob terlarang maupun Zombified Piglin (meski spawn tetap normal).
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        Settings s = plugin.settings();
        if (s.zombifiedPiglinBlockGoldDrops() && event.getEntityType() == EntityType.ZOMBIFIED_PIGLIN) {
            Set<Material> blocked = s.zombifiedPiglinBlockedDrops();
            event.getDrops().removeIf(item -> item != null && blocked.contains(item.getType()));
            return;
        }
        if (s.stripGoldDrops() && isDisabled(event.getEntity())) {
            event.getDrops().removeIf(item -> item != null
                    && (item.getType() == Material.GOLD_INGOT || item.getType() == Material.GOLD_NUGGET));
        }
    }
}
