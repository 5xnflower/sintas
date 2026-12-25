package id.sintas.core.bounty;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import id.sintas.core.fraksi.FraksiManager;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.entity.AnimalTamer;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectTypeCategory;
import org.bukkit.potion.PotionType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * KONSEP 2: Penegakan status PvP ON/OFF, buff pasif Attack/Defense bounty,
 * dan pemicu perhitungan kill bounty.
 */
public final class BountyCombatListener implements Listener {

    private static final long NOTIFY_COOLDOWN_MS = 1500L;

    private final SintasCore plugin;
    private final BountyManager bountyManager;
    private final FraksiManager fraksiManager;
    private final Map<UUID, Long> lastNotify = new ConcurrentHashMap<>();

    public BountyCombatListener(SintasCore plugin, BountyManager bountyManager, FraksiManager fraksiManager) {
        this.plugin = plugin;
        this.bountyManager = bountyManager;
        this.fraksiManager = fraksiManager;
    }

    private static Player resolveAttacker(Entity damager) {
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

    private static boolean hasHarmfulEffect(ThrownPotion potion) {
        for (PotionEffect effect : potion.getEffects()) {
            if (effect.getType().getCategory() == PotionEffectTypeCategory.HARMFUL) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasHarmfulEffect(AreaEffectCloud cloud) {
        PotionType base = cloud.getBasePotionType();
        if (base != null) {
            for (PotionEffect effect : base.getPotionEffects()) {
                if (effect.getType().getCategory() == PotionEffectTypeCategory.HARMFUL) {
                    return true;
                }
            }
        }
        for (PotionEffect effect : cloud.getCustomEffects()) {
            if (effect.getType().getCategory() == PotionEffectTypeCategory.HARMFUL) {
                return true;
            }
        }
        return false;
    }

    private void notifySelfOff(Player attacker) {
        if (canNotify(attacker.getUniqueId())) {
            plugin.messages().actionBar(attacker, "pvp-blocked-self");
        }
    }

    private void notifyTargetOff(Player attacker, Player victim) {
        if (canNotify(attacker.getUniqueId())) {
            plugin.messages().actionBar(attacker, "pvp-blocked-target",
                    Placeholder.unparsed("target", victim.getName()));
        }
    }

    private boolean canNotify(UUID uuid) {
        long now = System.currentTimeMillis();
        Long last = lastNotify.get(uuid);
        if (last != null && now - last < NOTIFY_COOLDOWN_MS) {
            return false;
        }
        lastNotify.put(uuid, now);
        return true;
    }

    // ------------------------------------------------------------------ PvP Toggle Protection

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPvpCheck(EntityDamageByEntityEvent event) {
        if (!plugin.settings().bountyEnabled()) {
            return;
        }
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null || attacker.equals(victim)) {
            return;
        }

        if (fraksiManager != null && fraksiManager.isFriendly(attacker.getUniqueId(), victim.getUniqueId())) {
            event.setCancelled(true);
            if (canNotify(attacker.getUniqueId())) {
                plugin.messages().actionBar(attacker, "fraksi-friendly-fire-blocked");
            }
            return;
        }

        long attackerProt = bountyManager.getRespawnProtectionRemainingSeconds(attacker.getUniqueId());
        if (attackerProt > 0) {
            event.setCancelled(true);
            if (canNotify(attacker.getUniqueId())) {
                plugin.messages().actionBar(attacker, "respawn-protection-blocked-self",
                        Placeholder.unparsed("time", BountyManager.formatDuration(attackerProt)));
            }
            return;
        }
        long victimProt = bountyManager.getRespawnProtectionRemainingSeconds(victim.getUniqueId());
        if (victimProt > 0) {
            event.setCancelled(true);
            if (canNotify(attacker.getUniqueId())) {
                plugin.messages().actionBar(attacker, "respawn-protection-blocked-target",
                        Placeholder.unparsed("target", victim.getName()),
                        Placeholder.unparsed("time", BountyManager.formatDuration(victimProt)));
            }
            return;
        }

        if (!bountyManager.isPvpEnabled(attacker.getUniqueId())) {
            event.setCancelled(true);
            notifySelfOff(attacker);
        } else if (!bountyManager.isPvpEnabled(victim.getUniqueId())) {
            event.setCancelled(true);
            notifyTargetOff(attacker, victim);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHarmfulSplash(PotionSplashEvent event) {
        if (!plugin.settings().bountyEnabled()) {
            return;
        }
        ThrownPotion potion = event.getPotion();
        if (!(potion.getShooter() instanceof Player attacker) || !hasHarmfulEffect(potion)) {
            return;
        }
        boolean attackerPvp = bountyManager.isPvpEnabled(attacker.getUniqueId());
        boolean attackerProt = bountyManager.hasRespawnProtection(attacker.getUniqueId());
        for (LivingEntity affected : event.getAffectedEntities()) {
            if (affected instanceof Player victim && !victim.equals(attacker)) {
                if ((fraksiManager != null && fraksiManager.isFriendly(attacker.getUniqueId(), victim.getUniqueId()))
                        || attackerProt || bountyManager.hasRespawnProtection(victim.getUniqueId())
                        || !attackerPvp || !bountyManager.isPvpEnabled(victim.getUniqueId())) {
                    event.setIntensity(victim, 0.0);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHarmfulCloud(AreaEffectCloudApplyEvent event) {
        if (!plugin.settings().bountyEnabled()) {
            return;
        }
        AreaEffectCloud cloud = event.getEntity();
        if (!(cloud.getSource() instanceof Player attacker) || !hasHarmfulEffect(cloud)) {
            return;
        }
        boolean attackerPvp = bountyManager.isPvpEnabled(attacker.getUniqueId());
        boolean attackerProt = bountyManager.hasRespawnProtection(attacker.getUniqueId());
        event.getAffectedEntities().removeIf(entity -> {
            if (entity instanceof Player victim && !victim.equals(attacker)) {
                return (fraksiManager != null && fraksiManager.isFriendly(attacker.getUniqueId(), victim.getUniqueId()))
                        || attackerProt || bountyManager.hasRespawnProtection(victim.getUniqueId())
                        || !attackerPvp || !bountyManager.isPvpEnabled(victim.getUniqueId());
            }
            return false;
        });
    }

    // ------------------------------------------------------------------ Passive Bounty Buffs

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onApplyBuffs(EntityDamageByEntityEvent event) {
        Settings s = plugin.settings();
        if (!s.bountyEnabled()) {
            return;
        }
        double damage = event.getDamage();
        Player attacker = resolveAttacker(event.getDamager());
        boolean changed = false;

        // Melee attack bonus (flat, maks setara Strength II = +6.0 damage)
        EntityDamageEvent.DamageCause cause = event.getCause();
        boolean isDirectMelee = event.getDamager() instanceof Player
                && (cause == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || cause == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK);
        if (isDirectMelee && attacker != null && !attacker.equals(event.getEntity())) {
            double meleeBonus = bountyManager.getMeleeDamageBonus(attacker.getUniqueId());
            if (meleeBonus > 0.0) {
                damage += meleeBonus;
                changed = true;
            }
        }

        // Defense reduction (persen, maks setara Resistance II = 40% reduction)
        if (event.getEntity() instanceof Player victim && (attacker == null || !attacker.equals(victim))) {
            double defPct = Math.min(95.0, bountyManager.getDefenseBuffPercent(victim.getUniqueId()));
            if (defPct > 0.0) {
                damage *= 1.0 - (defPct / 100.0);
                changed = true;
            }
        }

        if (changed) {
            event.setDamage(damage);
        }
    }

    // ------------------------------------------------------------------ Kill & Session Events

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer != null) {
            bountyManager.handlePlayerKill(killer, victim);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        bountyManager.handlePlayerRespawn(event.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        bountyManager.syncPlayerName(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        lastNotify.remove(uuid);
        bountyManager.cleanupPlayerTransient(uuid);
    }
}
