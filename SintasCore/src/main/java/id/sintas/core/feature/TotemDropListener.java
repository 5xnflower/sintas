package id.sintas.core.feature;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;

/**
 * KONSEP 1: Totem of Undying tidak bisa di-farm (drop raid/evoker dihapus),
 * wajib dibeli dengan Gold Ingot di desa.
 */
public final class TotemDropListener implements Listener {

    private final SintasCore plugin;

    public TotemDropListener(SintasCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        Settings s = plugin.settings();
        if (!s.totemDropEnabled() || !s.totemDropEntities().contains(event.getEntityType())) {
            return;
        }
        event.getDrops().removeIf(item -> item.getType() == Material.TOTEM_OF_UNDYING);
    }
}
