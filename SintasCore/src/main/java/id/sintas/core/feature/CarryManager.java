package id.sintas.core.feature;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.util.RayTraceResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fitur /carry: gendong 1 pemain lain di depan dengan batas anti-stacking,
 * turun via Shift (sneak) atau /carry lagi, serta auto-uncarry saat logout/mati/
 * kendaraan lain/teleport jauh/Combat Tag.
 */
public final class CarryManager implements Listener {

    private final SintasCore plugin;
    private final CasualSkillListener casualSkillListener;

    private final Map<UUID, UUID> carrierToPassenger = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> passengerToCarrier = new ConcurrentHashMap<>();

    public CarryManager(SintasCore plugin, CasualSkillListener casualSkillListener) {
        this.plugin = plugin;
        this.casualSkillListener = casualSkillListener;
    }

    public void handleCarryCommand(Player player) {
        Settings s = plugin.settings();
        if (!s.carryEnabled()) {
            plugin.messages().send(player, "carry-disabled");
            return;
        }

        UUID uuid = player.getUniqueId();
        // Jika sedang menggendong, turunkan.
        if (carrierToPassenger.containsKey(uuid) || hasPlayerPassenger(player)) {
            uncarryCarrier(player, true);
            return;
        }

        // Anti-stacking: pemain yang sedang digendong/naik kendaraan tidak boleh menggendong.
        if (player.isInsideVehicle()) {
            plugin.messages().actionBar(player, "carry-cannot-stack");
            return;
        }

        if (s.carryUncarryOnCombatTag() && casualSkillListener.isInCombatTag(uuid)) {
            plugin.messages().actionBar(player, "carry-blocked-combat");
            return;
        }

        Location eye = player.getEyeLocation();
        RayTraceResult trace = player.getWorld().rayTraceEntities(
                eye,
                eye.getDirection(),
                s.carryMaxDistance(),
                0.4,
                entity -> entity instanceof Player target
                        && !target.equals(player)
                        && !target.hasMetadata("NPC")
                        && player.canSee(target)
        );
        if (trace == null || !(trace.getHitEntity() instanceof Player target)) {
            plugin.messages().actionBar(player, "carry-no-target");
            return;
        }

        if (!target.getPassengers().isEmpty()) {
            plugin.messages().actionBar(player, "carry-cannot-stack");
            return;
        }
        if (target.isInsideVehicle() || target.isDead() || target.isSleeping() || target.isGliding()) {
            plugin.messages().actionBar(player, "carry-target-busy");
            return;
        }
        if (s.carryUncarryOnCombatTag() && casualSkillListener.isInCombatTag(target.getUniqueId())) {
            plugin.messages().actionBar(player, "carry-blocked-combat");
            return;
        }

        if (player.addPassenger(target)) {
            carrierToPassenger.put(uuid, target.getUniqueId());
            passengerToCarrier.put(target.getUniqueId(), uuid);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.0f);
            target.playSound(target.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 1.0f);
            plugin.messages().actionBar(player, "carry-started",
                    Placeholder.unparsed("target", target.getName()));
            plugin.messages().actionBar(target, "carry-carried",
                    Placeholder.unparsed("carrier", player.getName()));
        }
    }

    public void uncarryIfCombatTagged(Player player) {
        if (!plugin.settings().carryUncarryOnCombatTag()) {
            return;
        }
        uncarryInvolved(player, true);
    }

    public void shutdown() {
        List<UUID> carriers = new ArrayList<>(carrierToPassenger.keySet());
        for (UUID carrierUuid : carriers) {
            Player carrier = Bukkit.getPlayer(carrierUuid);
            if (carrier != null) {
                uncarryCarrier(carrier, false);
            }
        }
        carrierToPassenger.clear();
        passengerToCarrier.clear();
    }

    private void uncarryInvolved(Player player, boolean notify) {
        UUID uuid = player.getUniqueId();
        if (carrierToPassenger.containsKey(uuid)) {
            uncarryCarrier(player, notify);
        }
        UUID carrierUuid = passengerToCarrier.remove(uuid);
        if (carrierUuid != null) {
            carrierToPassenger.remove(carrierUuid);
            Player carrier = Bukkit.getPlayer(carrierUuid);
            if (carrier != null) {
                carrier.removePassenger(player);
                if (notify && carrier.isOnline()) {
                    plugin.messages().actionBar(carrier, "carry-dropped",
                            Placeholder.unparsed("target", player.getName()));
                }
            }
            if (notify && player.isOnline()) {
                plugin.messages().actionBar(player, "carry-dismounted");
            }
        }
    }

    private void uncarryCarrier(Player carrier, boolean notify) {
        UUID carrierUuid = carrier.getUniqueId();
        UUID passengerUuid = carrierToPassenger.remove(carrierUuid);
        if (passengerUuid != null) {
            passengerToCarrier.remove(passengerUuid);
            Player passenger = Bukkit.getPlayer(passengerUuid);
            if (passenger != null) {
                carrier.removePassenger(passenger);
                if (notify && carrier.isOnline()) {
                    plugin.messages().actionBar(carrier, "carry-dropped",
                            Placeholder.unparsed("target", passenger.getName()));
                }
                if (notify && passenger.isOnline()) {
                    plugin.messages().actionBar(passenger, "carry-dismounted");
                }
                return;
            }
        }
        // Fallback jika ada passenger Player yang belum tercatat di map.
        for (Entity entity : new ArrayList<>(carrier.getPassengers())) {
            if (entity instanceof Player passenger) {
                carrier.removePassenger(passenger);
                passengerToCarrier.remove(passenger.getUniqueId());
                if (notify && carrier.isOnline()) {
                    plugin.messages().actionBar(carrier, "carry-dropped",
                            Placeholder.unparsed("target", passenger.getName()));
                }
                if (notify && passenger.isOnline()) {
                    plugin.messages().actionBar(passenger, "carry-dismounted");
                }
            }
        }
    }

    private static boolean hasPlayerPassenger(Player player) {
        for (Entity entity : player.getPassengers()) {
            if (entity instanceof Player) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ Events

    @EventHandler
    public void onSneak(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) {
            return;
        }
        Player player = event.getPlayer();
        if (passengerToCarrier.containsKey(player.getUniqueId())
                && player.getVehicle() instanceof Player carrier) {
            carrier.removePassenger(player);
            uncarryInvolved(player, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDismount(EntityDismountEvent event) {
        if (!(event.getEntity() instanceof Player passenger)
                || !(event.getDismounted() instanceof Player carrier)) {
            return;
        }
        UUID removed = passengerToCarrier.remove(passenger.getUniqueId());
        if (removed != null) {
            carrierToPassenger.remove(carrier.getUniqueId());
            if (carrier.isOnline()) {
                plugin.messages().actionBar(carrier, "carry-dropped",
                        Placeholder.unparsed("target", passenger.getName()));
            }
            if (passenger.isOnline()) {
                plugin.messages().actionBar(passenger, "carry-dismounted");
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMount(EntityMountEvent event) {
        Entity rider = event.getEntity();
        Entity mount = event.getMount();

        // Anti-stacking: jika target mount adalah Player yang sudah menggendong atau sedang naik.
        if (mount instanceof Player targetMount) {
            if (targetMount.isInsideVehicle() || carrierToPassenger.containsKey(targetMount.getUniqueId())) {
                event.setCancelled(true);
                return;
            }
        }

        // Jika carrier naik kendaraan lain, turunkan penumpang terlebih dahulu.
        if (rider instanceof Player player && carrierToPassenger.containsKey(player.getUniqueId())) {
            uncarryCarrier(player, true);
        }

        // Jika penumpang pindah ke kendaraan lain, lepaskan catatan carry lama.
        if (rider instanceof Player player && passengerToCarrier.containsKey(player.getUniqueId())
                && !(mount instanceof Player)) {
            uncarryInvolved(player, false);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        uncarryInvolved(event.getPlayer(), true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        uncarryInvolved(event.getEntity(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent event) {
        if (event.isGliding() && event.getEntity() instanceof Player player) {
            uncarryInvolved(player, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        if (!carrierToPassenger.containsKey(uuid) && !passengerToCarrier.containsKey(uuid)) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || from.getWorld() == null || !from.getWorld().equals(to.getWorld())) {
            uncarryInvolved(player, true);
            return;
        }
        double maxDist = plugin.settings().carryMaxTeleportDistance();
        if (from.distanceSquared(to) > maxDist * maxDist) {
            uncarryInvolved(player, true);
        }
    }
}
