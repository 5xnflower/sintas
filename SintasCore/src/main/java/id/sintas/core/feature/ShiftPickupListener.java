package id.sintas.core.feature;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fitur Shift Pickup: pemain hanya dapat mengambil item dari tanah saat menahan Shift (sneak).
 */
public final class ShiftPickupListener implements Listener {

    private static final long HINT_COOLDOWN_MS = 3000L;

    private final SintasCore plugin;
    private final Map<UUID, Long> lastHint = new ConcurrentHashMap<>();

    public ShiftPickupListener(SintasCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        Settings s = plugin.settings();
        if (!s.shiftPickupEnabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        if (player.isSneaking()) {
            return;
        }
        event.setCancelled(true);
        if (s.shiftPickupShowHint()) {
            long now = System.currentTimeMillis();
            UUID uuid = player.getUniqueId();
            Long last = lastHint.get(uuid);
            if (last == null || now - last >= HINT_COOLDOWN_MS) {
                lastHint.put(uuid, now);
                plugin.messages().actionBar(player, "shift-pickup-hint");
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastHint.remove(event.getPlayer().getUniqueId());
    }
}
