package id.sintas.core.skill;

import id.sintas.core.SintasCore;
import id.sintas.core.bounty.BountyManager;
import id.sintas.core.display.TextFormatter;
import id.sintas.core.feature.CasualSkillListener;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages /skill automatically based on the player's Bounty:
 * - Bounty == 0: playtime weapon skills GUI (Shift + Left Click, 2h-12h unlocks, dual SFX).
 * - Bounty > 0: 54-slot zig-zag snake stained glass progress GUI (50 to 750 Bounty)
 *   with conditional combat/survival passives and Resistance II at the final milestone (750).
 * Also plays lightweight cutscenes on first bounty (0 -> 1+) and crossing the Bounty Lock threshold (250).
 */
public final class SkillManager implements Listener {

    private static final long NOTIFY_COOLDOWN_MS = 1500L;
    private static final DecimalFormat DEC_FMT = new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(Locale.ROOT));

    private final SintasCore plugin;
    private final BountyManager bountyManager;
    private final CasualSkillListener casualSkillListener;

    private final Map<UUID, Map<CasualWeapon, Long>> cooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Map<PotionEffectType, Long>> activeEffects = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Long>> passiveCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> venomHits = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastNotify = new ConcurrentHashMap<>();

    public SkillManager(SintasCore plugin, BountyManager bountyManager, CasualSkillListener casualSkillListener) {
        this.plugin = plugin;
        this.bountyManager = bountyManager;
        this.casualSkillListener = casualSkillListener;
    }

    public void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof SkillGuiHolder) {
                player.closeInventory();
            }
        }
        cooldowns.clear();
        activeEffects.clear();
        passiveCooldowns.clear();
        venomHits.clear();
        lastNotify.clear();
    }

    // ------------------------------------------------------------------ Bounty Lock Queries

    public boolean isBountyLocked(UUID uuid) {
        SkillConfig cfg = plugin.skillConfig();
        return cfg != null && bountyManager.getBounty(uuid) > cfg.bountyLockThreshold();
    }

    public boolean isWaystoneBlocked(UUID uuid) {
        SkillConfig cfg = plugin.skillConfig();
        return cfg != null && cfg.bountyLockBlockWaystones() && isBountyLocked(uuid);
    }

    public boolean isKitBlocked(UUID uuid) {
        SkillConfig cfg = plugin.skillConfig();
        return cfg != null && cfg.bountyLockBlockKits() && isBountyLocked(uuid);
    }

    public boolean isExtraEcBlocked(UUID uuid) {
        SkillConfig cfg = plugin.skillConfig();
        return cfg != null && cfg.bountyLockBlockExtraEc() && isBountyLocked(uuid);
    }

    // ------------------------------------------------------------------ Transitions & Cutscenes

    public void onBountyChanged(Player player, int oldBounty, int newBounty) {
        if (player == null || !player.isOnline()) {
            return;
        }
        SkillConfig cfg = plugin.skillConfig();
        if (cfg == null) {
            return;
        }
        if (oldBounty == 0 && newBounty > 0) {
            cancelCasualSkills(player);
            playCutscene(player, cfg.firstBountyCutscene(), 0, false);
        }
        int threshold = cfg.bountyLockThreshold();
        if (oldBounty <= threshold && newBounty > threshold) {
            playCutscene(player, cfg.bountyLockCutscene(), threshold, true);
        }
    }

    private void playCutscene(Player player, SkillConfig.CutsceneSpec spec, int threshold, boolean sendLockChat) {
        if (spec == null || !spec.enabled()) {
            return;
        }
        TagResolver res = Placeholder.unparsed("threshold", String.valueOf(threshold));

        Component title = TextFormatter.parse(spec.title(), res);
        Component subtitle = TextFormatter.parse(spec.subtitle(), res);
        Title.Times times = Title.Times.times(
                Duration.ofMillis(spec.fadeInTicks() * 50L),
                Duration.ofMillis(spec.stayTicks() * 50L),
                Duration.ofMillis(spec.fadeOutTicks() * 50L)
        );
        player.showTitle(Title.title(title, subtitle, times));

        if (spec.actionbar() != null && !spec.actionbar().isBlank()) {
            player.sendActionBar(TextFormatter.parse(spec.actionbar(), res));
        }
        if (sendLockChat) {
            plugin.messages().send(player, "skill-bounty-lock-chat", res);
        }
        if (spec.primarySound() != null && spec.primarySound().volume() > 0.0f) {
            spec.primarySound().play(player);
        }
        if (spec.secondarySound() != null && spec.secondarySound().volume() > 0.0f) {
            spec.secondarySound().play(player);
        }

        if (spec.particleCount() > 0 && spec.particle() != null) {
            int pulses = Math.max(1, spec.particlePulses());
            for (int i = 0; i < pulses; i++) {
                long delay = i * 10L;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!player.isOnline() || player.isDead()) {
                        return;
                    }
                    Location loc = player.getLocation().add(0.0, 1.0, 0.0);
                    player.getWorld().spawnParticle(
                            spec.particle(),
                            loc.getX(), loc.getY(), loc.getZ(),
                            spec.particleCount(),
                            0.7, 0.8, 0.7, 0.04
                    );
                }, delay);
            }
        }
    }

    // ------------------------------------------------------------------ Bounty Conditional Passives

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBountyMeleeHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker) || !(event.getEntity() instanceof Player victim)) {
            return;
        }
        if (attacker.equals(victim)) {
            return;
        }
        SkillConfig cfg = plugin.skillConfig();
        if (cfg == null || !cfg.enabled() || !cfg.bountyPathEnabled()) {
            return;
        }
        UUID attackerId = attacker.getUniqueId();
        int bounty = bountyManager.getBounty(attackerId);
        if (bounty <= 0) {
            return;
        }
        SkillConfig.PassiveSettings ps = cfg.passives();
        long now = System.currentTimeMillis();

        // Marked (100+): Glowing 3s on hit
        if (bounty >= ps.markedBounty() && tryUsePassiveCooldown(attackerId, "marked", bounty, ps, ps.markedCooldownSec(), now)) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ps.markedDurationSec() * 20, 0, false, true, true));
        }

        // Venom Edge (300+): Poison I 3s every 5th hit
        if (bounty >= ps.venomBounty()) {
            int hits = venomHits.getOrDefault(attackerId, 0) + 1;
            if (hits >= ps.venomHitsRequired()) {
                if (tryUsePassiveCooldown(attackerId, "venom_edge", bounty, ps, ps.venomCooldownSec(), now)) {
                    venomHits.put(attackerId, 0);
                    victim.addPotionEffect(new PotionEffect(
                            PotionEffectType.POISON, ps.venomDurationSec() * 20, ps.venomAmplifier(), false, true, true));
                } else {
                    venomHits.put(attackerId, hits);
                }
            } else {
                venomHits.put(attackerId, hits);
            }
        }

        // Web Trap (500+): Weaving 4s when target falls below 25% HP
        if (bounty >= ps.webTrapBounty()) {
            double maxHp = maxHealth(victim);
            double afterHp = victim.getHealth() - event.getFinalDamage();
            if (afterHp > 0.0 && (afterHp / maxHp) * 100.0 <= ps.webTrapTargetHpPct()) {
                if (tryUsePassiveCooldown(attackerId, "web_trap", bounty, ps, ps.webTrapCooldownSec(), now)) {
                    victim.addPotionEffect(new PotionEffect(PotionEffectType.WEAVING, ps.webTrapDurationSec() * 20, 0, false, true, true));
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBountyDamaged(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        SkillConfig cfg = plugin.skillConfig();
        if (cfg == null || !cfg.enabled() || !cfg.bountyPathEnabled()) {
            return;
        }
        UUID uuid = victim.getUniqueId();
        int bounty = bountyManager.getBounty(uuid);
        if (bounty <= 0) {
            return;
        }
        SkillConfig.PassiveSettings ps = cfg.passives();
        long now = System.currentTimeMillis();
        EntityDamageEvent.DamageCause cause = event.getCause();

        boolean isFireOrLava = cause == EntityDamageEvent.DamageCause.FIRE
                || cause == EntityDamageEvent.DamageCause.FIRE_TICK
                || cause == EntityDamageEvent.DamageCause.LAVA
                || cause == EntityDamageEvent.DamageCause.HOT_FLOOR;
        boolean isPoison = cause == EntityDamageEvent.DamageCause.POISON;

        // Cleanse (600+): clear Poison + Fire Res 6s
        if (bounty >= ps.cleanseBounty() && (isPoison || (isFireOrLava && victim.hasPotionEffect(PotionEffectType.POISON)))) {
            if (tryUsePassiveCooldown(uuid, "cleanse", bounty, ps, ps.cleanseCooldownSec(), now)) {
                victim.removePotionEffect(PotionEffectType.POISON);
                victim.addPotionEffect(new PotionEffect(
                        PotionEffectType.FIRE_RESISTANCE, ps.cleanseFireResDurationSec() * 20, 0, false, true, true));
            }
        } else if (isFireOrLava && bounty >= ps.heatShieldBounty()) {
            // Heat Shield (200+): Fire Res 5s on fire/lava
            if (tryUsePassiveCooldown(uuid, "heat_shield", bounty, ps, ps.heatShieldCooldownSec(), now)) {
                victim.addPotionEffect(new PotionEffect(
                        PotionEffectType.FIRE_RESISTANCE, ps.heatShieldDurationSec() * 20, 0, false, true, true));
            }
        }

        // Last Stand (400+): Absorption I 4s below 30% HP
        if (bounty >= ps.lastStandBounty()) {
            double maxHp = maxHealth(victim);
            double afterHp = victim.getHealth() - event.getFinalDamage();
            if (afterHp > 0.0 && (afterHp / maxHp) * 100.0 <= ps.lastStandHpPct()) {
                if (tryUsePassiveCooldown(uuid, "last_stand", bounty, ps, ps.lastStandCooldownSec(), now)) {
                    victim.addPotionEffect(new PotionEffect(
                            PotionEffectType.ABSORPTION, ps.lastStandDurationSec() * 20, ps.lastStandAmplifier(), false, true, true));
                }
            }
        }
    }

    private boolean tryUsePassiveCooldown(UUID uuid, String key, int bounty,
                                          SkillConfig.PassiveSettings ps, int baseSeconds, long now) {
        Map<String, Long> map = passiveCooldowns.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>());
        long until = map.getOrDefault(key, 0L);
        if (until > now) {
            return false;
        }
        double mult = bounty >= ps.apexBounty() ? (1.0 - (ps.apexCooldownReductionPct() / 100.0)) : 1.0;
        long cdMs = Math.max(0L, Math.round(baseSeconds * 1000.0 * mult));
        if (cdMs > 0L) {
            map.put(key, now + cdMs);
        }
        return true;
    }

    private static double maxHealth(Player player) {
        AttributeInstance inst = player.getAttribute(Attribute.MAX_HEALTH);
        return inst != null ? inst.getValue() : 20.0;
    }

    // ------------------------------------------------------------------ Weapon Skill Activation

    @EventHandler(priority = EventPriority.NORMAL)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_AIR && action != Action.LEFT_CLICK_BLOCK) {
            return;
        }
        SkillConfig cfg = plugin.skillConfig();
        if (cfg == null || !cfg.enabled() || !cfg.casualPathEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (cfg.requireShiftLeftClick() && !player.isSneaking()) {
            return;
        }

        CasualWeapon weapon = CasualWeapon.detect(
                player.getInventory().getItemInMainHand(),
                player.getInventory().getItemInOffHand()
        );
        if (weapon == null) {
            return;
        }
        SkillConfig.WeaponSkillSpec spec = cfg.weapon(weapon);
        if (spec == null || !spec.enabled()) {
            return;
        }

        UUID uuid = player.getUniqueId();
        if (bountyManager.getBounty(uuid) > 0) {
            notifyThrottled(player, "skill-blocked-bounty");
            return;
        }
        if (bountyManager.isPvpEnabled(uuid)) {
            notifyThrottled(player, "skill-blocked-pvp");
            return;
        }
        if (casualSkillListener.isInCombatTag(uuid)) {
            notifyThrottled(player, "skill-blocked-combat");
            return;
        }

        long playedSeconds = getPlaytimeSeconds(player);
        long requiredSeconds = spec.unlockHours() * 3600L;
        if (playedSeconds < requiredSeconds) {
            notifyThrottled(player, "skill-locked-playtime",
                    Placeholder.unparsed("skill", weaponNamePlain(weapon)),
                    Placeholder.unparsed("required", spec.unlockHours() + "h"),
                    Placeholder.unparsed("current", formatHours(playedSeconds)));
            cfg.guiErrorSound().play(player);
            return;
        }

        long now = System.currentTimeMillis();
        Map<CasualWeapon, Long> playerCds = cooldowns.computeIfAbsent(uuid, k -> new EnumMap<>(CasualWeapon.class));
        long cdUntil = playerCds.getOrDefault(weapon, 0L);
        if (cdUntil > now) {
            long remSec = (long) Math.ceil((cdUntil - now) / 1000.0);
            notifyThrottled(player, "skill-cooldown",
                    Placeholder.unparsed("skill", weaponNamePlain(weapon)),
                    Placeholder.unparsed("time", BountyManager.formatDuration(remSec)));
            cfg.guiErrorSound().play(player);
            return;
        }

        activateWeaponSkill(player, spec, now);
        if (spec.cooldownSeconds() > 0) {
            playerCds.put(weapon, now + spec.cooldownSeconds() * 1000L);
        }
    }

    private void activateWeaponSkill(Player player, SkillConfig.WeaponSkillSpec spec, long now) {
        int ticks = spec.durationSeconds() * 20;
        long until = now + (spec.durationSeconds() * 1000L);
        UUID uuid = player.getUniqueId();
        Map<PotionEffectType, Long> tracked = activeEffects.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>());

        applyEffect(player, tracked, PotionEffectType.HASTE, ticks, spec.hasteLevel(), until);
        applyEffect(player, tracked, PotionEffectType.SPEED, ticks, spec.speedLevel(), until);
        applyEffect(player, tracked, PotionEffectType.JUMP_BOOST, ticks, spec.jumpLevel(), until);
        applyEffect(player, tracked, PotionEffectType.REGENERATION, ticks, spec.regenLevel(), until);
        applyEffect(player, tracked, PotionEffectType.ABSORPTION, ticks, spec.absorptionLevel(), until);
        applyEffect(player, tracked, PotionEffectType.RESISTANCE, ticks, spec.resistanceLevel(), until);
        applyEffect(player, tracked, PotionEffectType.SLOWNESS, ticks, spec.slownessLevel(), until);
        applyEffect(player, tracked, PotionEffectType.STRENGTH, ticks, spec.strengthLevel(), until);

        if (spec.weapon() == CasualWeapon.SWORD && spec.dashStrength() > 0.0) {
            Vector dir = player.getLocation().getDirection().setY(0.0);
            if (dir.lengthSquared() > 1.0e-4) {
                dir.normalize().multiply(spec.dashStrength()).setY(spec.dashYBoost());
                player.setVelocity(dir);
            }
        }

        if (spec.primarySound() != null && spec.primarySound().volume() > 0.0f) {
            spec.primarySound().play(player);
        }
        if (spec.secondarySound() != null && spec.secondarySound().volume() > 0.0f) {
            spec.secondarySound().play(player);
        }
        plugin.messages().actionBar(player, "skill-activated",
                Placeholder.unparsed("skill", weaponNamePlain(spec.weapon())),
                Placeholder.unparsed("effects", spec.effectsSummary()));
    }

    private void applyEffect(Player player, Map<PotionEffectType, Long> tracked,
                             PotionEffectType type, int ticks, int level, long until) {
        if (level <= 0) {
            return;
        }
        player.addPotionEffect(new PotionEffect(type, ticks, level - 1, false, true, true));
        tracked.put(type, until);
    }

    public void cancelCasualSkills(Player player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        Map<PotionEffectType, Long> tracked = activeEffects.remove(uuid);
        if (tracked == null || tracked.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean cancelled = false;
        for (Map.Entry<PotionEffectType, Long> entry : tracked.entrySet()) {
            if (now < entry.getValue() && player.hasPotionEffect(entry.getKey())) {
                player.removePotionEffect(entry.getKey());
                cancelled = true;
            }
        }
        if (cancelled && player.isOnline()) {
            plugin.messages().actionBar(player, "skill-cancelled");
        }
    }

    // ------------------------------------------------------------------ Automatic /skill GUI

    public void openSkillGui(Player player, boolean playOpenSound) {
        SkillConfig cfg = plugin.skillConfig();
        if (cfg == null || !cfg.enabled()) {
            plugin.messages().send(player, "skill-disabled");
            return;
        }
        if (bountyManager.getBounty(player.getUniqueId()) > 0) {
            openBountyGui(player, playOpenSound);
        } else {
            openPlaytimeGui(player, playOpenSound);
        }
    }

    private void openPlaytimeGui(Player player, boolean playOpenSound) {
        SkillConfig cfg = plugin.skillConfig();
        UUID uuid = player.getUniqueId();
        long playedSec = getPlaytimeSeconds(player);
        long now = System.currentTimeMillis();
        Map<CasualWeapon, Long> playerCds = cooldowns.getOrDefault(uuid, Map.of());
        boolean pvpOn = bountyManager.isPvpEnabled(uuid);

        int size = cfg.playtimeGuiSize();
        SkillGuiHolder holder = new SkillGuiHolder(uuid, SkillGuiHolder.Screen.PLAYTIME);
        Inventory inv = Bukkit.createInventory(holder, size, TextFormatter.parse(cfg.playtimeGuiTitle()));
        holder.setInventory(inv);
        fillBackground(inv, size);

        int unlockedCount = 0;
        int totalEnabled = 0;
        for (SkillConfig.WeaponSkillSpec spec : cfg.weapons().values()) {
            if (!spec.enabled()) {
                continue;
            }
            totalEnabled++;
            boolean unlocked = playedSec >= (spec.unlockHours() * 3600L);
            if (unlocked) {
                unlockedCount++;
            }
            long cdUntil = playerCds.getOrDefault(spec.weapon(), 0L);
            long remSec = cdUntil > now ? (long) Math.ceil((cdUntil - now) / 1000.0) : 0L;

            String statusRaw;
            if (!unlocked) {
                statusRaw = cfg.labelWeaponLockedPlaytime();
            } else if (remSec > 0L) {
                statusRaw = cfg.labelWeaponCooldown();
            } else if (pvpOn) {
                statusRaw = cfg.labelWeaponRequiresPvpOff();
            } else {
                statusRaw = cfg.labelWeaponReady();
            }

            TagResolver statusRes = TagResolver.resolver(
                    Placeholder.unparsed("required", spec.unlockHours() + "h"),
                    Placeholder.unparsed("playtime", formatHours(playedSec)),
                    Placeholder.unparsed("remaining", BountyManager.formatDuration(remSec))
            );
            Component statusComp = SkillConfig.cleanParse(statusRaw, statusRes);

            TagResolver lineRes = TagResolver.resolver(
                    Placeholder.unparsed("description", spec.description()),
                    Placeholder.unparsed("effects", spec.effectsSummary()),
                    Placeholder.unparsed("duration", String.valueOf(spec.durationSeconds())),
                    Placeholder.unparsed("cooldown", BountyManager.formatDuration(spec.cooldownSeconds())),
                    Placeholder.component("status", statusComp)
            );

            inv.setItem(spec.slot(), makeItem(spec.icon(), spec.name(), cfg.weaponLoreTemplate(), lineRes, false));
        }

        SkillConfig.InfoItemSpec info = cfg.playtimeInfoItem();
        if (info.enabled()) {
            Component pvpStatus = pvpOn
                    ? SkillConfig.cleanParse("<red><bold>ON</bold></red>", TagResolver.empty())
                    : SkillConfig.cleanParse("<green><bold>OFF</bold></green>", TagResolver.empty());
            TagResolver infoRes = TagResolver.resolver(
                    Placeholder.unparsed("playtime", formatHours(playedSec)),
                    Placeholder.unparsed("unlocked", String.valueOf(unlockedCount)),
                    Placeholder.unparsed("total", String.valueOf(totalEnabled)),
                    Placeholder.component("pvp_status", pvpStatus)
            );
            inv.setItem(info.slot(), makeItem(info.material(), info.name(), info.lore(), infoRes, false));
        }

        player.openInventory(inv);
        if (playOpenSound) {
            cfg.guiOpenSound().play(player);
        }
    }

    private void openBountyGui(Player player, boolean playOpenSound) {
        SkillConfig cfg = plugin.skillConfig();
        UUID uuid = player.getUniqueId();
        int bounty = bountyManager.getBounty(uuid);
        boolean lockedHigh = isBountyLocked(uuid);
        SkillConfig.BountyBuff buff = cfg.resolveBountyBuff(bounty);

        int size = cfg.bountyGuiSize();
        SkillGuiHolder holder = new SkillGuiHolder(uuid, SkillGuiHolder.Screen.BOUNTY);
        Inventory inv = Bukkit.createInventory(holder, size, TextFormatter.parse(cfg.bountyGuiTitle()));
        holder.setInventory(inv);

        Material bg = cfg.bountyBackgroundMaterial();
        if (bg != null && !bg.isAir()) {
            ItemStack bgPane = glassPane(bg);
            for (int slot = 0; slot < size; slot++) {
                inv.setItem(slot, bgPane.clone());
            }
        }

        SkillConfig.InfoItemSpec info = cfg.bountyInfoItem();
        if (info.enabled()) {
            Component lockComp = SkillConfig.cleanParse(
                    lockedHigh ? cfg.labelLockActive() : cfg.labelLockInactive(),
                    TagResolver.empty()
            );
            TagResolver infoRes = TagResolver.resolver(
                    Placeholder.unparsed("bounty", String.valueOf(bounty)),
                    Placeholder.unparsed("tier", buff.label()),
                    Placeholder.unparsed("strength_pct", DEC_FMT.format(buff.strengthPercent())),
                    Placeholder.unparsed("resistance_pct", DEC_FMT.format(buff.resistancePercent())),
                    Placeholder.unparsed("atk", DEC_FMT.format(buff.meleeDamage())),
                    Placeholder.unparsed("def", DEC_FMT.format(buff.defensePercent())),
                    Placeholder.unparsed("threshold", String.valueOf(cfg.bountyLockThreshold())),
                    Placeholder.component("lock_status", lockComp)
            );
            inv.setItem(info.slot(), makeItem(info.material(), info.name(), info.lore(), infoRes, false));
        }

        SkillConfig.MilestoneItemSpec mSpec = cfg.milestoneItem();
        List<SkillConfig.BountyMilestone> milestones = cfg.milestones();
        List<Integer> slots = cfg.milestoneSlots();

        int highestUnlockedIdx = -1;
        for (int i = 0; i < milestones.size() && i < slots.size(); i++) {
            if (bounty >= milestones.get(i).bounty()) {
                highestUnlockedIdx = i;
            }
        }

        for (int i = 0; i < milestones.size() && i < slots.size(); i++) {
            SkillConfig.BountyMilestone m = milestones.get(i);
            boolean reached = bounty >= m.bounty();
            boolean isActiveHead = reached && mSpec.glintActive() && i == highestUnlockedIdx;
            Material mat = reached ? mSpec.unlockedMaterial() : mSpec.lockedMaterial();
            String nameRaw = reached ? mSpec.unlockedName() : mSpec.lockedName();

            Component statusComp = SkillConfig.cleanParse(
                    reached ? cfg.labelMilestoneUnlocked() : cfg.labelMilestoneLocked(),
                    TagResolver.empty()
            );
            TagResolver nameRes = Placeholder.unparsed("bounty", String.valueOf(m.bounty()));

            List<Component> loreOut = new ArrayList<>();
            for (String template : mSpec.lore()) {
                if (template == null) {
                    continue;
                }
                if (template.contains("<stat_line>")) {
                    if (!m.statText().isBlank()) {
                        loreOut.add(SkillConfig.cleanParse(cfg.labelStatLineFormat(),
                                Placeholder.unparsed("stat", m.statText())));
                    }
                    continue;
                }
                if (template.contains("<passive_line>")) {
                    if (!m.passiveText().isBlank()) {
                        loreOut.add(SkillConfig.cleanParse(cfg.labelPassiveLineFormat(),
                                Placeholder.unparsed("passive", m.passiveText())));
                    }
                    continue;
                }
                if (template.contains("<note_line>")) {
                    if (!m.noteText().isBlank()) {
                        loreOut.add(SkillConfig.cleanParse(cfg.labelNoteLineFormat(),
                                Placeholder.unparsed("note", m.noteText())));
                    }
                    continue;
                }
                if (template.isEmpty()) {
                    loreOut.add(Component.empty());
                } else {
                    loreOut.add(SkillConfig.cleanParse(template, TagResolver.resolver(
                            Placeholder.unparsed("bounty", String.valueOf(m.bounty())),
                            Placeholder.component("status", statusComp)
                    )));
                }
            }

            ItemStack pane = new ItemStack(mat);
            ItemMeta meta = pane.getItemMeta();
            if (meta != null) {
                meta.displayName(SkillConfig.cleanParse(nameRaw, nameRes));
                meta.lore(loreOut);
                if (isActiveHead) {
                    meta.setEnchantmentGlintOverride(true);
                }
                pane.setItemMeta(meta);
            }
            inv.setItem(slots.get(i), pane);
        }

        player.openInventory(inv);
        if (playOpenSound) {
            cfg.guiOpenSound().play(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof SkillGuiHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof SkillGuiHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        activeEffects.remove(uuid);
        passiveCooldowns.remove(uuid);
        venomHits.remove(uuid);
        lastNotify.remove(uuid);
    }

    // ------------------------------------------------------------------ Helpers

    private void notifyThrottled(Player player, String key, TagResolver... resolvers) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long last = lastNotify.get(uuid);
        if (last != null && now - last < NOTIFY_COOLDOWN_MS) {
            return;
        }
        lastNotify.put(uuid, now);
        plugin.messages().actionBar(player, key, resolvers);
    }

    private static long getPlaytimeSeconds(Player player) {
        try {
            return player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20L;
        } catch (RuntimeException ex) {
            return 0L;
        }
    }

    private static String formatHours(long seconds) {
        long hours = seconds / 3600L;
        long mins = (seconds % 3600L) / 60L;
        return hours + "h " + mins + "m";
    }

    private static String weaponNamePlain(CasualWeapon weapon) {
        String s = weapon.configKey();
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static void fillBackground(Inventory inv, int size) {
        int rows = size / 9;
        ItemStack black = glassPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack gray = glassPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int slot = 0; slot < size; slot++) {
            int row = slot / 9;
            boolean border = (row == 0 || row == rows - 1);
            inv.setItem(slot, border ? black.clone() : gray.clone());
        }
    }

    private static ItemStack glassPane(Material mat) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private static ItemStack makeItem(Material mat, String name, List<String> lore, TagResolver resolver, boolean glint) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(SkillConfig.cleanParse(name, resolver));
            List<Component> loreOut = new ArrayList<>(lore.size());
            for (String line : lore) {
                loreOut.add(line == null || line.isEmpty()
                        ? Component.empty()
                        : SkillConfig.cleanParse(line, resolver));
            }
            meta.lore(loreOut);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
