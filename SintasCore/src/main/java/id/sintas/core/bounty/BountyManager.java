package id.sintas.core.bounty;

import id.sintas.core.SintasCore;
import id.sintas.core.config.GuiConfig;
import id.sintas.core.config.Settings;
import id.sintas.core.display.TextFormatter;
import id.sintas.core.perk.PerkResolver;
import id.sintas.core.skill.SkillConfig;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.Statistic;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * KONSEP 2: Logika inti sistem Bounty, Kunci PvP, Buff Pasif, Syarat Kill (cooldown 2 jam,
 * cek IP, playtime), Transfer Bounty, GUI Klaim Reward (berhalaman), dan GUI Penebusan Bounty.
 */
public final class BountyManager implements Listener {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.systemDefault());

    private static final int MAIN_STAT_SLOT = 20;
    private static final int MAIN_PVP_SLOT = 22;
    private static final int MAIN_MOST_WANTED_SLOT = 24;
    private static final int MAIN_CLOSE_SLOT = 31;

    private static final int[] WANTED_HEAD_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };
    private static final int WANTED_BACK_SLOT = 36;
    private static final int WANTED_PREV_SLOT = 38;
    private static final int WANTED_PAGE_SLOT = 40;
    private static final int WANTED_NEXT_SLOT = 42;
    private static final int WANTED_CLOSE_SLOT = 44;

    private static final int[] CLAIM_HEAD_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };
    private static final int CLAIM_PREV_SLOT = 38;
    private static final int CLAIM_PAGE_SLOT = 40;
    private static final int CLAIM_NEXT_SLOT = 42;
    private static final int CLAIM_CLOSE_SLOT = 44;

    private static final int REDEEM_PARTIAL_SLOT = 12;
    private static final int REDEEM_SINGLE_SLOT = 13;
    private static final int REDEEM_ALL_SLOT = 14;

    private static final long TOP_CACHE_TTL_MS = 30_000L;

    private static final class PlayerState {
        String name;
        int bounty;
        boolean pvpEnabled;

        PlayerState(String name, int bounty, boolean pvpEnabled) {
            this.name = name;
            this.bounty = Math.max(0, bounty);
            this.pvpEnabled = pvpEnabled || this.bounty > 0;
        }
    }

    private final SintasCore plugin;
    private final BountyStorage storage;

    private final Map<UUID, PlayerState> cache = new ConcurrentHashMap<>();
    private final Map<UUID, Long> pvpToggleCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> respawnProtectionExpiry = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> respawnProtectionTasks = new ConcurrentHashMap<>();

    private Consumer<Player> skillInvalidationCallback;
    private Consumer<Player> displayRefreshCallback;
    private BiConsumer<Player, int[]> bountyTransitionCallback;

    private volatile List<BountyTopEntry> cachedTop = List.of();
    private volatile long cachedTopAt = 0L;

    public BountyManager(SintasCore plugin, BountyStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
    }

    public void setSkillInvalidationCallback(Consumer<Player> callback) {
        this.skillInvalidationCallback = callback;
    }

    public void setDisplayRefreshCallback(Consumer<Player> callback) {
        this.displayRefreshCallback = callback;
    }

    public void setBountyTransitionCallback(BiConsumer<Player, int[]> callback) {
        this.bountyTransitionCallback = callback;
    }

    private void notifyDisplayRefresh(UUID uuid) {
        if (displayRefreshCallback == null) {
            return;
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            displayRefreshCallback.accept(online);
        }
    }

    private void notifySkillInvalidation(UUID uuid) {
        if (skillInvalidationCallback == null) {
            return;
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            skillInvalidationCallback.accept(online);
        }
    }

    // ------------------------------------------------------------------ State & Cache

    private PlayerState state(UUID uuid) {
        return cache.computeIfAbsent(uuid, id -> {
            BountyStorage.PlayerBountyData data = storage.loadPlayer(id);
            return new PlayerState(data.name(), data.bounty(), data.pvpEnabled());
        });
    }

    public void syncPlayerName(Player player) {
        PlayerState st = state(player.getUniqueId());
        if (!player.getName().equals(st.name)) {
            st.name = player.getName();
            storage.savePlayer(player.getUniqueId(), st.name, st.bounty, st.pvpEnabled);
        }
    }

    public int getBounty(UUID uuid) {
        return state(uuid).bounty;
    }

    public boolean isPvpEnabled(UUID uuid) {
        PlayerState st = state(uuid);
        return st.bounty > 0 || st.pvpEnabled;
    }

    public boolean isPvpLocked(UUID uuid) {
        return state(uuid).bounty > 0;
    }

    public void setBounty(UUID uuid, String name, int newBounty) {
        PlayerState st = state(uuid);
        int oldBounty = st.bounty;
        if (name != null && !name.isBlank()) {
            st.name = name;
        }
        st.bounty = Math.max(0, newBounty);
        if (st.bounty > 0) {
            st.pvpEnabled = true;
        }
        storage.savePlayer(uuid, st.name, st.bounty, st.pvpEnabled);
        invalidateTopCache();
        if (st.bounty > 0) {
            notifySkillInvalidation(uuid);
        }
        if (oldBounty != st.bounty && bountyTransitionCallback != null) {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.isOnline()) {
                bountyTransitionCallback.accept(online, new int[]{oldBounty, st.bounty});
            }
        }
        notifyDisplayRefresh(uuid);
    }

    public boolean togglePvp(Player player, Boolean explicitState) {
        UUID uuid = player.getUniqueId();
        PlayerState st = state(uuid);
        boolean current = st.bounty > 0 || st.pvpEnabled;
        boolean target = explicitState != null ? explicitState : !current;

        if (st.bounty > 0) {
            if (!target) {
                plugin.messages().send(player, "pvp-locked",
                        Placeholder.unparsed("bounty", String.valueOf(st.bounty)));
                return false;
            }
            plugin.messages().send(player, "pvp-locked",
                    Placeholder.unparsed("bounty", String.valueOf(st.bounty)));
            return false;
        }

        if (target == current) {
            plugin.messages().send(player, current ? "pvp-enabled" : "pvp-disabled");
            return true;
        }

        int cdSec = plugin.settings().pvpToggleCooldownSeconds();
        if (cdSec > 0) {
            long now = System.currentTimeMillis();
            Long expiry = pvpToggleCooldowns.get(uuid);
            if (expiry != null && now < expiry) {
                long remSec = (long) Math.ceil((expiry - now) / 1000.0);
                plugin.messages().send(player, "pvp-cooldown",
                        Placeholder.unparsed("time", formatDuration(remSec)));
                return false;
            }
            pvpToggleCooldowns.put(uuid, now + cdSec * 1000L);
        }

        st.name = player.getName();
        st.pvpEnabled = target;
        storage.savePlayer(uuid, st.name, st.bounty, st.pvpEnabled);
        plugin.messages().send(player, target ? "pvp-enabled" : "pvp-disabled");
        if (target) {
            notifySkillInvalidation(uuid);
        }
        notifyDisplayRefresh(uuid);
        return true;
    }

    public double getMeleeDamageBonus(UUID uuid) {
        Settings s = plugin.settings();
        if (!s.bountyEnabled()) {
            return 0.0;
        }
        SkillConfig sc = plugin.skillConfig();
        if (sc != null && sc.bountyPathEnabled()) {
            return sc.resolveBountyBuff(getBounty(uuid)).meleeDamage();
        }
        int effective = Math.min(getBounty(uuid), s.bountyMaxBuffBounty());
        int steps = effective / s.bountyBuffStep();
        return Math.min(s.bountyMaxMeleeDamage(), steps * s.bountyMeleeDamagePerStep());
    }

    public double getDefenseBuffPercent(UUID uuid) {
        Settings s = plugin.settings();
        if (!s.bountyEnabled()) {
            return 0.0;
        }
        SkillConfig sc = plugin.skillConfig();
        if (sc != null && sc.bountyPathEnabled()) {
            return sc.resolveBountyBuff(getBounty(uuid)).defensePercent();
        }
        int effective = Math.min(getBounty(uuid), s.bountyMaxBuffBounty());
        int steps = effective / s.bountyBuffStep();
        return Math.min(s.bountyMaxDefensePercent(), steps * s.bountyDefensePercentPerStep());
    }

    public List<BountyTopEntry> getTopBounties(int limit) {
        long now = System.currentTimeMillis();
        int fetchLimit = Math.max(63, limit);
        if (now - cachedTopAt > TOP_CACHE_TTL_MS) {
            cachedTop = storage.loadTopBounties(fetchLimit);
            cachedTopAt = now;
        }
        if (cachedTop.size() <= limit) {
            return cachedTop;
        }
        return cachedTop.subList(0, limit);
    }

    public void invalidateTopCache() {
        cachedTopAt = 0L;
    }

    public int getPendingRewardCount(UUID uuid) {
        return storage.countRewards(uuid);
    }

    public int getPendingRewardGold(UUID uuid) {
        return storage.sumRewardGold(uuid);
    }

    public void cleanupPlayerTransient(UUID uuid) {
        Long expiry = pvpToggleCooldowns.get(uuid);
        if (expiry != null && System.currentTimeMillis() >= expiry) {
            pvpToggleCooldowns.remove(uuid);
        }
        Long protExpiry = respawnProtectionExpiry.get(uuid);
        if (protExpiry != null && System.currentTimeMillis() >= protExpiry) {
            respawnProtectionExpiry.remove(uuid);
            BukkitTask task = respawnProtectionTasks.remove(uuid);
            if (task != null) {
                task.cancel();
            }
        }
    }

    // ------------------------------------------------------------------ Respawn Protection & Auto PvP OFF

    public void handlePlayerRespawn(Player player) {
        Settings s = plugin.settings();
        if (!s.bountyEnabled()) {
            return;
        }
        UUID uuid = player.getUniqueId();
        PlayerState st = state(uuid);

        // Auto PvP OFF untuk pemain dengan 0 Bounty saat respawn.
        if (s.bountyAutoPvpOffOnZeroBounty() && st.bounty == 0 && st.pvpEnabled) {
            st.name = player.getName();
            st.pvpEnabled = false;
            storage.savePlayer(uuid, st.name, st.bounty, false);
            notifyDisplayRefresh(uuid);
        }

        // Aktifkan Respawn Protection untuk semua pemain (berapa pun Bounty-nya).
        int protSeconds = s.bountyRespawnProtectionSeconds();
        if (protSeconds <= 0) {
            return;
        }
        BukkitTask prevTask = respawnProtectionTasks.remove(uuid);
        if (prevTask != null) {
            prevTask.cancel();
        }
        long expiry = System.currentTimeMillis() + protSeconds * 1000L;
        respawnProtectionExpiry.put(uuid, expiry);
        plugin.messages().send(player, "respawn-protection-started",
                Placeholder.unparsed("time", formatDuration(protSeconds)));

        BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (respawnProtectionExpiry.remove(uuid, expiry)) {
                respawnProtectionTasks.remove(uuid);
                Player online = Bukkit.getPlayer(uuid);
                if (online != null && online.isOnline()) {
                    plugin.messages().send(online, "respawn-protection-ended");
                }
            }
        }, protSeconds * 20L);
        respawnProtectionTasks.put(uuid, task);
    }

    public boolean hasRespawnProtection(UUID uuid) {
        return getRespawnProtectionRemainingSeconds(uuid) > 0;
    }

    public long getRespawnProtectionRemainingSeconds(UUID uuid) {
        Long expiry = respawnProtectionExpiry.get(uuid);
        if (expiry == null) {
            return 0L;
        }
        long remMs = expiry - System.currentTimeMillis();
        if (remMs <= 0L) {
            respawnProtectionExpiry.remove(uuid, expiry);
            return 0L;
        }
        return (long) Math.ceil(remMs / 1000.0);
    }

    // ------------------------------------------------------------------ Kill Processing

    public void handlePlayerKill(Player killer, Player victim) {
        Settings s = plugin.settings();
        if (!s.bountyEnabled() || killer.equals(victim)) {
            return;
        }
        UUID killerUuid = killer.getUniqueId();
        UUID victimUuid = victim.getUniqueId();

        // Hanya kill pemain yang PvP ON (atau punya bounty 1+) yang dihitung.
        if (!isPvpEnabled(victimUuid)) {
            return;
        }

        // Cek minimal playtime korban.
        int minMinutes = s.bountyMinVictimPlaytimeMinutes();
        if (minMinutes > 0) {
            int victimMinutes = victim.getStatistic(Statistic.PLAY_ONE_MINUTE) / 1200;
            if (victimMinutes < minMinutes) {
                plugin.messages().send(killer, "bounty-kill-low-playtime",
                        Placeholder.unparsed("victim", victim.getName()),
                        Placeholder.unparsed("minutes", String.valueOf(minMinutes)));
                return;
            }
        }

        // Cek IP sama (anti-alt).
        if (s.bountyCheckSameIp()) {
            String killerIp = getIp(killer);
            String victimIp = getIp(victim);
            if (killerIp != null && killerIp.equals(victimIp)) {
                plugin.messages().send(killer, "bounty-kill-same-ip",
                        Placeholder.unparsed("victim", victim.getName()));
                return;
            }
        }

        // Cek cooldown 2 jam per target yang sama.
        long now = System.currentTimeMillis();
        long cdExpiry = storage.getKillCooldownExpiry(killerUuid, victimUuid);
        if (now < cdExpiry) {
            long remSec = (long) Math.ceil((cdExpiry - now) / 1000.0);
            plugin.messages().send(killer, "bounty-kill-cooldown",
                    Placeholder.unparsed("victim", victim.getName()),
                    Placeholder.unparsed("time", formatDuration(remSec)));
            return;
        }

        if (s.bountyTargetCooldownSeconds() > 0) {
            storage.setKillCooldown(killerUuid, victimUuid, now + s.bountyTargetCooldownSeconds() * 1000L);
        }

        int killerBounty = getBounty(killerUuid);
        int victimBounty = getBounty(victimUuid);
        int gain;
        int loss;
        int goldReward;

        if (victimBounty == 0) {
            gain = s.bountyZeroKillGain();
            loss = 0;
            goldReward = s.bountyZeroKillGold();
        } else {
            int pctGain = (int) Math.floor(victimBounty * (s.bountyPositiveGainPercent() / 100.0));
            gain = Math.max(s.bountyPositiveMinGain(), pctGain);
            if (s.bountyPositiveLossPercent() <= 0.0) {
                loss = 0;
            } else {
                loss = Math.min(victimBounty,
                        Math.max(1, (int) Math.round(victimBounty * (s.bountyPositiveLossPercent() / 100.0))));
            }
            int bonusSteps = victimBounty / s.bountyPositiveBountyStep();
            int rawGold = s.bountyPositiveBaseGold() + bonusSteps * s.bountyPositiveBonusPerStep();
            goldReward = s.bountyPositiveMaxGold() > 0
                    ? Math.min(s.bountyPositiveMaxGold(), rawGold)
                    : rawGold;
        }

        int newKillerBounty = killerBounty + gain;
        int newVictimBounty = Math.max(0, victimBounty - loss);
        setBounty(killerUuid, killer.getName(), newKillerBounty);
        if (loss > 0) {
            setBounty(victimUuid, victim.getName(), newVictimBounty);
            plugin.messages().send(victim, "bounty-death-loss",
                    Placeholder.unparsed("killer", killer.getName()),
                    Placeholder.unparsed("loss", String.valueOf(loss)),
                    Placeholder.unparsed("bounty", String.valueOf(newVictimBounty)));
        }

        playKillEffects(killer, victim, gain, newKillerBounty, goldReward);

        int maxQueue = s.bountyMaxRewardQueue();
        int currentQueue = storage.countRewards(killerUuid);
        if (maxQueue > 0 && currentQueue >= maxQueue) {
            plugin.messages().send(killer, "bounty-queue-full",
                    Placeholder.unparsed("max", String.valueOf(maxQueue)));
            return;
        }

        storage.addReward(killerUuid, victimUuid, victim.getName(), victimBounty, goldReward, now);
        plugin.messages().send(killer, "bounty-kill-reward",
                Placeholder.unparsed("victim", victim.getName()),
                Placeholder.unparsed("gain", String.valueOf(gain)),
                Placeholder.unparsed("bounty", String.valueOf(newKillerBounty)),
                Placeholder.unparsed("gold_amount", String.valueOf(goldReward)));
    }

    private void playKillEffects(Player killer, Player victim, int gain, int newBounty, int goldReward) {
        Settings s = plugin.settings();
        if (!s.bountyKillEffectsEnabled()) {
            return;
        }
        Location victimLoc = victim.getLocation();
        World world = victimLoc.getWorld();

        if (s.bountyKillLightning() && world != null) {
            world.strikeLightningEffect(victimLoc);
        }

        Settings.SoundSetting sound = s.bountyKillSound();
        if (sound != null && sound.volume() > 0.0f) {
            sound.play(killer);
            double radius = s.bountyKillSoundRadius();
            if (world != null && radius > 0.0) {
                double radiusSq = radius * radius;
                for (Player nearby : world.getPlayers()) {
                    if (nearby.equals(killer)) {
                        continue;
                    }
                    if (nearby.getLocation().distanceSquared(victimLoc) <= radiusSq) {
                        sound.play(nearby);
                    }
                }
            }
        }

        TagResolver killRes = TagResolver.resolver(
                Placeholder.unparsed("victim", victim.getName()),
                Placeholder.unparsed("gain", String.valueOf(gain)),
                Placeholder.unparsed("bounty", String.valueOf(newBounty)),
                Placeholder.unparsed("gold_amount", String.valueOf(goldReward))
        );
        Component title = TextFormatter.parse(s.bountyKillTitle(), killRes);
        Component subtitle = TextFormatter.parse(s.bountyKillSubtitle(), killRes);
        Title.Times times = Title.Times.times(
                Duration.ofMillis(s.bountyKillTitleFadeInTicks() * 50L),
                Duration.ofMillis(s.bountyKillTitleStayTicks() * 50L),
                Duration.ofMillis(s.bountyKillTitleFadeOutTicks() * 50L)
        );
        killer.showTitle(Title.title(title, subtitle, times));
    }

    private static String getIp(Player player) {
        InetSocketAddress addr = player.getAddress();
        if (addr == null || addr.getAddress() == null) {
            return null;
        }
        return addr.getAddress().getHostAddress();
    }

    // ------------------------------------------------------------------ GUI Utama /bounty

    public void openMainGui(Player player) {
        openMainGui(player, false);
    }

    public void openMainGui(Player player, boolean playOpenSound) {
        Settings s = plugin.settings();
        if (!s.bountyEnabled()) {
            plugin.messages().send(player, "bounty-disabled");
            return;
        }
        if (playOpenSound) {
            s.bountyOpenSound().play(player);
        }

        UUID uuid = player.getUniqueId();
        int bounty = getBounty(uuid);
        double meleeBonus = getMeleeDamageBonus(uuid);
        double defPct = getDefenseBuffPercent(uuid);
        int pendingCount = getPendingRewardCount(uuid);
        int pendingGold = getPendingRewardGold(uuid);

        boolean pvpLocked = isPvpLocked(uuid);
        boolean pvpOn = isPvpEnabled(uuid);
        String pvpStatus = pvpLocked ? "LOCKED" : (pvpOn ? "ON" : "OFF");
        Material pvpIcon = pvpLocked ? Material.IRON_BARS : (pvpOn ? Material.LIME_DYE : Material.GRAY_DYE);
        String pvpPath = pvpLocked ? "bounty.pvp-locked" : (pvpOn ? "bounty.pvp-on" : "bounty.pvp-off");
        List<String> pvpDefaultLore = pvpLocked
                ? List.of(
                        "<gray>Status: <red><bold>LOCKED</bold></red></gray>",
                        "<gray>Locked ON while you have a Bounty.</gray>"
                )
                : (pvpOn
                ? List.of(
                        "<gray>Status: <green><bold>ON</bold></green></gray>",
                        "<green>Click to toggle ON/OFF.</green>"
                )
                : List.of(
                        "<gray>Status: <gray><bold>OFF</bold></gray></gray>",
                        "<green>Click to toggle ON/OFF.</green>"
                ));

        SkillConfig sc = plugin.skillConfig();
        double maxAtk = (sc != null && sc.bountyPathEnabled()) ? sc.maxMeleeDamage() : s.bountyMaxMeleeDamage();
        double maxDef = (sc != null && sc.bountyPathEnabled()) ? sc.maxDefensePercent() : s.bountyMaxDefensePercent();
        int maxBountyCap = (sc != null && sc.bountyPathEnabled()) ? sc.maxMilestoneBounty() : s.bountyMaxBuffBounty();

        double atkProgressPct = maxAtk > 0.0 ? (meleeBonus / maxAtk) * 100.0 : 0.0;
        double defProgressPct = maxDef > 0.0 ? (defPct / maxDef) * 100.0 : 0.0;

        GuiConfig gui = plugin.guiConfig();
        Component title = gui.title(s.bountyGuiTitle(), Placeholder.unparsed("player", player.getName()));
        BountyGuiHolder holder = new BountyGuiHolder(uuid);
        Inventory inv = Bukkit.createInventory(holder, 36, title);
        holder.setInventory(inv);

        ItemStack blackGlass = glassPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack grayGlass = glassPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int slot = 0; slot < 36; slot++) {
            int row = slot / 9;
            inv.setItem(slot, (row == 0 || row == 3) ? blackGlass.clone() : grayGlass.clone());
        }

        // Baris atas (tengah): 1 Player Head Bounty milik sendiri (slot 13)
        inv.setItem(13, gui.head(
                uuid,
                "bounty.self-head",
                "<gold><bold>Bounty</bold></gold>",
                List.of(
                        "<gray>Bounty: <gold><bounty></gold></gray>",
                        "<gray>Pending Rewards: <yellow><pending_count></yellow> <dark_gray>(<gold><pending_gold> Gold</gold>)</dark_gray></gray>",
                        "<gray>Claim and Redeem at the NPC only.</gray>"
                ),
                Placeholder.unparsed("player", player.getName()),
                Placeholder.unparsed("bounty", String.valueOf(bounty)),
                Placeholder.unparsed("pending_count", String.valueOf(pendingCount)),
                Placeholder.unparsed("pending_gold", String.valueOf(pendingGold))
        ));

        // Baris bawah (3 menu): Stat Perks (20), PvP Status (22), Most Wanted (24)
        ItemStack statItem = gui.item(
                Material.DIAMOND_SWORD,
                "bounty.stat-perks",
                "<aqua><bold>Stat Perks</bold></aqua>",
                List.of(
                        "<gray>Attack Damage: <green>+<atk> DMG</green> <dark_gray>(<atk_pct>%)</dark_gray></gray>",
                        "<gray>Defense: <aqua>-<def>% DMG</aqua> <dark_gray>(<def_pct>%)</dark_gray></gray>",
                        "<gray>Scales every <yellow>+<step></yellow> Bounty up to <yellow><max_bounty></yellow>.</gray>",
                        "<gray>Max: <green>+<max_atk> DMG</green> and <aqua>-<max_def>%</aqua>.</gray>"
                ),
                Placeholder.unparsed("bounty", String.valueOf(bounty)),
                Placeholder.unparsed("atk", formatDecimal(meleeBonus)),
                Placeholder.unparsed("atk_pct", formatDecimal(atkProgressPct)),
                Placeholder.unparsed("max_atk", formatDecimal(maxAtk)),
                Placeholder.unparsed("def", formatDecimal(defPct)),
                Placeholder.unparsed("def_pct", formatDecimal(defProgressPct)),
                Placeholder.unparsed("max_def", formatDecimal(maxDef)),
                Placeholder.unparsed("step", String.valueOf(s.bountyBuffStep())),
                Placeholder.unparsed("max_bounty", String.valueOf(maxBountyCap))
        );
        statItem.setData(DataComponentTypes.TOOLTIP_DISPLAY,
                TooltipDisplay.tooltipDisplay()
                        .addHiddenComponents(DataComponentTypes.ATTRIBUTE_MODIFIERS)
                        .build());
        inv.setItem(MAIN_STAT_SLOT, statItem);

        inv.setItem(MAIN_PVP_SLOT, gui.item(
                pvpIcon,
                pvpPath,
                "<yellow><bold>PvP Status</bold></yellow>",
                pvpDefaultLore,
                Placeholder.unparsed("bounty", String.valueOf(bounty)),
                Placeholder.unparsed("pvp_status", pvpStatus)
        ));

        inv.setItem(MAIN_MOST_WANTED_SLOT, gui.item(
                Material.NETHER_STAR,
                "bounty.most-wanted",
                "<gold><bold>Most Wanted</bold></gold>",
                List.of(
                        "<gray>View highest Bounty players.</gray>",
                        "<yellow>Click to open.</yellow>"
                ),
                Placeholder.unparsed("bounty", String.valueOf(bounty))
        ));

        // Close button (slot 31)
        inv.setItem(MAIN_CLOSE_SLOT, gui.item(
                Material.BARRIER,
                "bounty.close",
                "<red><bold>Close</bold></red>",
                List.of("<gray>Close this menu.</gray>")
        ));

        player.openInventory(inv);
    }

    // ------------------------------------------------------------------ GUI Most Wanted Leaderboard

    public void openMostWantedGui(Player player, int requestedPage) {
        Settings s = plugin.settings();
        if (!s.bountyEnabled()) {
            plugin.messages().send(player, "bounty-disabled");
            return;
        }

        List<BountyTopEntry> all = getTopBounties(63);
        int perPage = WANTED_HEAD_SLOTS.length;
        int totalPages = Math.max(1, (all.size() + perPage - 1) / perPage);
        int page = Math.max(0, Math.min(requestedPage, totalPages - 1));

        GuiConfig gui = plugin.guiConfig();
        Component title = gui.title(
                s.bountyMostWantedGuiTitle(),
                Placeholder.unparsed("page", String.valueOf(page + 1)),
                Placeholder.unparsed("total_pages", String.valueOf(totalPages))
        );

        MostWantedGuiHolder holder = new MostWantedGuiHolder(player.getUniqueId(), page, totalPages);
        Inventory inv = Bukkit.createInventory(holder, 45, title);
        holder.setInventory(inv);

        ItemStack blackGlass = glassPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack grayGlass = glassPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int slot = 0; slot < 45; slot++) {
            int row = slot / 9;
            int col = slot % 9;
            if (row == 0 || row == 4 || col == 0 || col == 8) {
                inv.setItem(slot, (row == 0 || row == 4) ? blackGlass.clone() : grayGlass.clone());
            }
        }

        inv.setItem(4, gui.item(
                Material.NETHER_STAR,
                "most-wanted.header",
                "<gold><bold>Most Wanted</bold></gold>",
                List.of(
                        "<gray>Total Wanted: <yellow><total></yellow></gray>",
                        "<gray>Ranked by highest Bounty.</gray>"
                ),
                Placeholder.unparsed("total", String.valueOf(all.size()))
        ));

        if (all.isEmpty()) {
            inv.setItem(22, gui.item(
                    Material.PAPER,
                    "most-wanted.empty",
                    "<yellow><bold>No Wanted Players</bold></yellow>",
                    List.of("<gray>No players have an active Bounty.</gray>")
            ));
        } else {
            int start = page * perPage;
            int end = Math.min(all.size(), start + perPage);
            for (int i = start; i < end; i++) {
                BountyTopEntry entry = all.get(i);
                int rank = i + 1;
                double entryAtk = getMeleeDamageBonus(entry.uuid());
                double entryDef = getDefenseBuffPercent(entry.uuid());

                inv.setItem(WANTED_HEAD_SLOTS[i - start], gui.head(
                        entry.uuid(),
                        "most-wanted.entry-head",
                        "<yellow>#<rank></yellow> <gold><bold><player></bold></gold>",
                        List.of(
                                "<gray>Bounty: <gold><bounty></gold></gray>",
                                "<gray>Perks: <green>+<atk> DMG</green> | <aqua>-<def>%</aqua></gray>"
                        ),
                        Placeholder.unparsed("rank", String.valueOf(rank)),
                        Placeholder.unparsed("player", GuiConfig.safe(entry.name(), "Unknown")),
                        Placeholder.unparsed("bounty", String.valueOf(entry.bounty())),
                        Placeholder.unparsed("atk", formatDecimal(entryAtk)),
                        Placeholder.unparsed("def", formatDecimal(entryDef))
                ));
            }
        }

        inv.setItem(WANTED_BACK_SLOT, gui.item(
                Material.DARK_OAK_DOOR,
                "most-wanted.back",
                "<yellow><bold>Back</bold></yellow>",
                List.of("<gray>Return to Bounty menu.</gray>")
        ));
        if (page > 0) {
            inv.setItem(WANTED_PREV_SLOT, gui.item(
                    Material.ARROW,
                    "most-wanted.prev-page",
                    "<yellow><bold>Previous Page</bold></yellow>",
                    List.of("<gray>Go to page <white><page></white>.</gray>"),
                    Placeholder.unparsed("page", String.valueOf(page))
            ));
        }
        inv.setItem(WANTED_PAGE_SLOT, gui.item(
                Material.BOOK,
                "most-wanted.page-info",
                "<gold><bold>Page <page> / <total_pages></bold></gold>",
                List.of("<gray>Total wanted: <yellow><total></yellow></gray>"),
                Placeholder.unparsed("page", String.valueOf(page + 1)),
                Placeholder.unparsed("total_pages", String.valueOf(totalPages)),
                Placeholder.unparsed("total", String.valueOf(all.size()))
        ));
        if (page + 1 < totalPages) {
            inv.setItem(WANTED_NEXT_SLOT, gui.item(
                    Material.ARROW,
                    "most-wanted.next-page",
                    "<yellow><bold>Next Page</bold></yellow>",
                    List.of("<gray>Go to page <white><page></white>.</gray>"),
                    Placeholder.unparsed("page", String.valueOf(page + 2))
            ));
        }
        inv.setItem(WANTED_CLOSE_SLOT, gui.item(
                Material.BARRIER,
                "most-wanted.close",
                "<red><bold>Close</bold></red>",
                List.of("<gray>Close this menu.</gray>")
        ));

        player.openInventory(inv);
    }

    // ------------------------------------------------------------------ GUI Claim Reward

    public void openClaimGui(Player player, int requestedPage) {
        openClaimGui(player, requestedPage, false);
    }

    public void openClaimGui(Player player, int requestedPage, boolean playOpenSound) {
        Settings s = plugin.settings();
        if (!s.bountyEnabled()) {
            plugin.messages().send(player, "bounty-disabled");
            return;
        }
        if (playOpenSound) {
            player.playSound(player.getLocation(), s.bountyClaimOpenSound(),
                    SoundCategory.MASTER, s.bountyClaimOpenVolume(), s.bountyClaimOpenPitch());
        }

        UUID uuid = player.getUniqueId();
        List<BountyReward> rewards = storage.loadRewards(uuid);
        int perPage = CLAIM_HEAD_SLOTS.length;
        int totalPages = Math.max(1, (rewards.size() + perPage - 1) / perPage);
        int page = Math.max(0, Math.min(requestedPage, totalPages - 1));

        GuiConfig gui = plugin.guiConfig();
        Component title = gui.title(
                s.bountyClaimGuiTitle(),
                Placeholder.unparsed("page", String.valueOf(page + 1)),
                Placeholder.unparsed("total_pages", String.valueOf(totalPages))
        );

        Map<Integer, BountyReward> slotMap = new HashMap<>();
        ClaimGuiHolder holder = new ClaimGuiHolder(uuid, page, totalPages, slotMap);
        Inventory inv = Bukkit.createInventory(holder, 45, title);
        holder.setInventory(inv);

        // Bingkai dekoratif
        ItemStack blackGlass = glassPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack grayGlass = glassPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int slot = 0; slot < 45; slot++) {
            int row = slot / 9;
            int col = slot % 9;
            if (row == 0 || row == 4 || col == 0 || col == 8) {
                inv.setItem(slot, (row == 0 || row == 4) ? blackGlass.clone() : grayGlass.clone());
            }
        }

        // Info header (slot 4)
        int totalGold = 0;
        for (BountyReward r : rewards) {
            totalGold += r.goldReward();
        }
        String queueText = s.bountyMaxRewardQueue() > 0
                ? rewards.size() + "/" + s.bountyMaxRewardQueue()
                : String.valueOf(rewards.size());
        inv.setItem(4, gui.item(
                Material.GOLD_INGOT,
                "claim-reward.header",
                "<gold><bold>Claim Reward</bold></gold>",
                List.of(
                        "<gray>Queue: <yellow><queue></yellow></gray>",
                        "<gray>Total Gold: <gold><total_gold></gold></gray>",
                        "<gray>Click a target head to claim Gold Ingots.</gray>"
                ),
                Placeholder.unparsed("queue", queueText),
                Placeholder.unparsed("count", String.valueOf(rewards.size())),
                Placeholder.unparsed("max_queue", s.bountyMaxRewardQueue() > 0 ? String.valueOf(s.bountyMaxRewardQueue()) : "∞"),
                Placeholder.unparsed("total_gold", String.valueOf(totalGold))
        ));

        // Daftar kepala target
        if (rewards.isEmpty()) {
            inv.setItem(22, gui.item(
                    Material.PAPER,
                    "claim-reward.empty",
                    "<yellow><bold>No Rewards Available</bold></yellow>",
                    List.of("<gray>You have no pending rewards to claim.</gray>")
            ));
        } else {
            int start = page * perPage;
            int end = Math.min(rewards.size(), start + perPage);
            for (int i = start; i < end; i++) {
                BountyReward reward = rewards.get(i);
                int slot = CLAIM_HEAD_SLOTS[i - start];
                slotMap.put(slot, reward);
                inv.setItem(slot, buildRewardHead(reward));
            }
        }

        // Navigasi bawah
        if (page > 0) {
            inv.setItem(CLAIM_PREV_SLOT, gui.item(
                    Material.ARROW,
                    "claim-reward.prev-page",
                    "<yellow><bold>Previous Page</bold></yellow>",
                    List.of("<gray>Go to page <white><page></white>.</gray>"),
                    Placeholder.unparsed("page", String.valueOf(page))
            ));
        }
        inv.setItem(CLAIM_PAGE_SLOT, gui.item(
                Material.BOOK,
                "claim-reward.page-info",
                "<gold><bold>Page <page> / <total_pages></bold></gold>",
                List.of("<gray>Total rewards: <yellow><total></yellow></gray>"),
                Placeholder.unparsed("page", String.valueOf(page + 1)),
                Placeholder.unparsed("total_pages", String.valueOf(totalPages)),
                Placeholder.unparsed("total", String.valueOf(rewards.size()))
        ));
        if (page + 1 < totalPages) {
            inv.setItem(CLAIM_NEXT_SLOT, gui.item(
                    Material.ARROW,
                    "claim-reward.next-page",
                    "<yellow><bold>Next Page</bold></yellow>",
                    List.of("<gray>Go to page <white><page></white>.</gray>"),
                    Placeholder.unparsed("page", String.valueOf(page + 2))
            ));
        }
        inv.setItem(CLAIM_CLOSE_SLOT, gui.item(
                Material.BARRIER,
                "claim-reward.close",
                "<red><bold>Close</bold></red>",
                List.of("<gray>Close this menu.</gray>")
        ));

        player.openInventory(inv);
    }

    private ItemStack buildRewardHead(BountyReward reward) {
        String formattedTime = TIME_FORMAT.format(Instant.ofEpochMilli(reward.createdAt()));
        return plugin.guiConfig().head(
                reward.victimUuid(),
                "claim-reward.reward-head",
                "<gold><bold><victim></bold></gold>",
                List.of(
                        "<gray>Target Bounty: <yellow><victim_bounty></yellow></gray>",
                        "<gray>Reward: <gold><gold_amount> Gold Ingots</gold></gray>",
                        "<gray>Date: <white><time></white></gray>",
                        "<green>Click to claim reward.</green>"
                ),
                Placeholder.unparsed("victim", GuiConfig.safe(reward.victimName(), "Unknown")),
                Placeholder.unparsed("victim_bounty", String.valueOf(reward.victimBounty())),
                Placeholder.unparsed("gold_amount", String.valueOf(reward.goldReward())),
                Placeholder.unparsed("time", formattedTime)
        );
    }

    // ------------------------------------------------------------------ GUI Penebusan Bounty

    public void openRedeemGui(Player player) {
        openRedeemGui(player, false);
    }

    public void openRedeemGui(Player player, boolean playOpenSound) {
        Settings s = plugin.settings();
        if (!s.bountyEnabled()) {
            plugin.messages().send(player, "bounty-disabled");
            return;
        }
        if (playOpenSound) {
            player.playSound(player.getLocation(), s.bountyRedeemOpenSound(),
                    SoundCategory.MASTER, s.bountyRedeemOpenVolume(), s.bountyRedeemOpenPitch());
        }

        UUID uuid = player.getUniqueId();
        int bounty = getBounty(uuid);
        int maxRedeem = getEffectiveMaxRedeem(s);
        int costPer = s.bountyRedeemCostPerBounty();
        double discountPct = getRedeemDiscountPercent(player);
        int partial = Math.min(bounty, s.bountyRedeemPartialAmount());
        int invGold = countInventoryGold(player);

        GuiConfig gui = plugin.guiConfig();
        Component title = gui.title(s.bountyRedeemGuiTitle(),
                Placeholder.unparsed("player", player.getName()),
                Placeholder.unparsed("bounty", String.valueOf(bounty)));
        RedeemGuiHolder holder = new RedeemGuiHolder(uuid, partial);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

        ItemStack blackGlass = glassPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack grayGlass = glassPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int slot = 0; slot < 27; slot++) {
            int row = slot / 9;
            inv.setItem(slot, row == 1 ? grayGlass.clone() : blackGlass.clone());
        }

        inv.setItem(4, gui.item(
                Material.BOOK,
                "redeem-bounty.info",
                "<gold><bold>Redeem Info</bold></gold>",
                List.of(
                        "<gray>Bounty: <gold><bounty></gold></gray>",
                        "<gray>Max Redeem: <yellow><max_redeem></yellow></gray>",
                        "<gray>Cost: <gold><cost_per> Gold</gold> per Bounty</gray>",
                        "<gray>Your Gold: <yellow><inv_gold></yellow></gray>"
                ),
                Placeholder.unparsed("bounty", String.valueOf(bounty)),
                Placeholder.unparsed("max_redeem", String.valueOf(maxRedeem)),
                Placeholder.unparsed("cost_per", String.valueOf(costPer)),
                Placeholder.unparsed("discount", PerkResolver.formatPercent(discountPct)),
                Placeholder.unparsed("inv_gold", String.valueOf(invGold))
        ));

        if (bounty == 0) {
            inv.setItem(REDEEM_SINGLE_SLOT, gui.item(
                    Material.LIME_DYE,
                    "redeem-bounty.no-bounty",
                    "<green><bold>No Bounty</bold></green>",
                    List.of(
                            "<gray>You have no Bounty to redeem.</gray>",
                            "<gray>Use <yellow>/pvp on/off</yellow> freely.</gray>"
                    )
            ));
        } else if (bounty > maxRedeem) {
            inv.setItem(REDEEM_SINGLE_SLOT, gui.item(
                    Material.BARRIER,
                    "redeem-bounty.locked",
                    "<red><bold>Redeem Locked</bold></red>",
                    List.of(
                            "<gray>Your Bounty (<gold><bounty></gold>) exceeds <yellow><max_redeem></yellow>.</gray>",
                            "<red>It can only drop through PvP.</red>"
                    ),
                    Placeholder.unparsed("bounty", String.valueOf(bounty)),
                    Placeholder.unparsed("max_redeem", String.valueOf(maxRedeem))
            ));
        } else {
            boolean hasTwoButtons = bounty > partial && partial > 0;
            if (hasTwoButtons) {
                int partialCost = getEffectiveRedeemCost(player, partial);
                inv.setItem(REDEEM_PARTIAL_SLOT, gui.item(
                        Material.GOLD_NUGGET,
                        "redeem-bounty.partial",
                        "<yellow><bold>Redeem <amount> Bounty</bold></yellow>",
                        List.of(
                                "<gray>Cost: <gold><cost_gold> Gold Ingots</gold></gray>",
                                "<gray>Remaining Bounty: <yellow><remaining></yellow></gray>",
                                "<green>Click to redeem.</green>"
                        ),
                        Placeholder.unparsed("amount", String.valueOf(partial)),
                        Placeholder.unparsed("cost_gold", String.valueOf(partialCost)),
                        Placeholder.unparsed("discount", PerkResolver.formatPercent(discountPct)),
                        Placeholder.unparsed("remaining", String.valueOf(bounty - partial)),
                        Placeholder.unparsed("bounty", String.valueOf(bounty))
                ));
            }
            int fullCost = getEffectiveRedeemCost(player, bounty);
            inv.setItem(hasTwoButtons ? REDEEM_ALL_SLOT : REDEEM_SINGLE_SLOT, gui.item(
                    Material.EMERALD_BLOCK,
                    "redeem-bounty.all",
                    "<green><bold>Redeem All (<amount> Bounty)</bold></green>",
                    List.of(
                            "<gray>Cost: <gold><cost_gold> Gold Ingots</gold></gray>",
                            "<gray>Remaining Bounty: <green>0</green></gray>",
                            "<green>Click to redeem all.</green>"
                    ),
                    Placeholder.unparsed("amount", String.valueOf(bounty)),
                    Placeholder.unparsed("cost_gold", String.valueOf(fullCost)),
                    Placeholder.unparsed("discount", PerkResolver.formatPercent(discountPct)),
                    Placeholder.unparsed("bounty", String.valueOf(bounty))
            ));
        }

        player.openInventory(inv);
    }

    // ------------------------------------------------------------------ GUI Events

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof BountyGuiHolder
                || top.getHolder() instanceof MostWantedGuiHolder
                || top.getHolder() instanceof ClaimGuiHolder
                || top.getHolder() instanceof RedeemGuiHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof BountyGuiHolder holder) {
            handleMainClick(event, holder);
        } else if (top.getHolder() instanceof MostWantedGuiHolder holder) {
            handleMostWantedClick(event, holder);
        } else if (top.getHolder() instanceof ClaimGuiHolder holder) {
            handleClaimClick(event, holder);
        } else if (top.getHolder() instanceof RedeemGuiHolder holder) {
            handleRedeemClick(event, holder);
        }
    }

    private void handleMainClick(InventoryClickEvent event, BountyGuiHolder holder) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!player.isOnline() || player.isDead() || !holder.owner().equals(player.getUniqueId())) {
            player.closeInventory();
            return;
        }
        Settings s = plugin.settings();
        int rawSlot = event.getRawSlot();
        if (rawSlot == MAIN_PVP_SLOT) {
            boolean ok = togglePvp(player, null);
            (ok ? s.bountyClickSound() : s.bountyErrorSound()).play(player);
            openMainGui(player, false);
        } else if (rawSlot == MAIN_MOST_WANTED_SLOT) {
            s.bountyClickSound().play(player);
            openMostWantedGui(player, 0);
        } else if (rawSlot == MAIN_CLOSE_SLOT) {
            s.bountyClickSound().play(player);
            player.closeInventory();
        }
    }

    private void handleMostWantedClick(InventoryClickEvent event, MostWantedGuiHolder holder) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!player.isOnline() || player.isDead() || !holder.owner().equals(player.getUniqueId())) {
            player.closeInventory();
            return;
        }
        Settings s = plugin.settings();
        int rawSlot = event.getRawSlot();
        if (rawSlot == WANTED_BACK_SLOT) {
            s.bountyClickSound().play(player);
            openMainGui(player, false);
        } else if (rawSlot == WANTED_PREV_SLOT && holder.page() > 0) {
            s.bountyClickSound().play(player);
            openMostWantedGui(player, holder.page() - 1);
        } else if (rawSlot == WANTED_NEXT_SLOT && holder.page() + 1 < holder.totalPages()) {
            s.bountyClickSound().play(player);
            openMostWantedGui(player, holder.page() + 1);
        } else if (rawSlot == WANTED_CLOSE_SLOT) {
            s.bountyClickSound().play(player);
            player.closeInventory();
        }
    }

    private void handleClaimClick(InventoryClickEvent event, ClaimGuiHolder holder) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!player.isOnline() || player.isDead() || !holder.owner().equals(player.getUniqueId())) {
            player.closeInventory();
            return;
        }
        Settings s = plugin.settings();
        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= holder.getInventory().getSize()) {
            return;
        }
        if (rawSlot == CLAIM_CLOSE_SLOT) {
            s.bountyClickSound().play(player);
            player.closeInventory();
            return;
        }
        if (rawSlot == CLAIM_PREV_SLOT && holder.page() > 0) {
            s.bountyClickSound().play(player);
            openClaimGui(player, holder.page() - 1);
            return;
        }
        if (rawSlot == CLAIM_NEXT_SLOT && holder.page() + 1 < holder.totalPages()) {
            s.bountyClickSound().play(player);
            openClaimGui(player, holder.page() + 1);
            return;
        }

        BountyReward reward = holder.rewardAt(rawSlot);
        if (reward == null) {
            return;
        }

        int freeSpace = countFreeGoldSpace(player);
        if (freeSpace < reward.goldReward()) {
            int neededSlots = (reward.goldReward() + 63) / 64;
            plugin.messages().send(player, "bounty-claim-no-space",
                    Placeholder.unparsed("gold_amount", String.valueOf(reward.goldReward())),
                    Placeholder.unparsed("slots", String.valueOf(neededSlots)));
            s.bountyErrorSound().play(player);
            return;
        }

        // Hapus secara atomik dari DB terlebih dahulu agar anti-dupe.
        if (!storage.deleteReward(reward.id(), player.getUniqueId())) {
            openClaimGui(player, holder.page());
            return;
        }

        int remaining = reward.goldReward();
        while (remaining > 0) {
            int amt = Math.min(64, remaining);
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(new ItemStack(Material.GOLD_INGOT, amt));
            for (ItemStack rem : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), rem);
            }
            remaining -= amt;
        }
        s.bountyClaimSound().play(player);
        plugin.messages().send(player, "bounty-claim-success",
                Placeholder.unparsed("gold_amount", String.valueOf(reward.goldReward())),
                Placeholder.unparsed("victim", reward.victimName()));
        openClaimGui(player, holder.page());
    }

    private void handleRedeemClick(InventoryClickEvent event, RedeemGuiHolder holder) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!player.isOnline() || player.isDead() || !holder.owner().equals(player.getUniqueId())) {
            player.closeInventory();
            return;
        }
        Settings s = plugin.settings();
        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= holder.getInventory().getSize()) {
            return;
        }

        int amount = 0;
        UUID uuid = player.getUniqueId();
        int currentBounty = getBounty(uuid);

        if (currentBounty == 0) {
            plugin.messages().send(player, "bounty-redeem-zero");
            player.closeInventory();
            return;
        }
        if (currentBounty > getEffectiveMaxRedeem(s)) {
            plugin.messages().send(player, "bounty-redeem-locked",
                    Placeholder.unparsed("bounty", String.valueOf(currentBounty)),
                    Placeholder.unparsed("max", String.valueOf(getEffectiveMaxRedeem(s))));
            s.bountyErrorSound().play(player);
            return;
        }

        boolean hasTwoButtons = currentBounty > holder.partialAmount() && holder.partialAmount() > 0;
        if (hasTwoButtons) {
            if (rawSlot == REDEEM_PARTIAL_SLOT) {
                amount = holder.partialAmount();
            } else if (rawSlot == REDEEM_ALL_SLOT) {
                amount = currentBounty;
            } else {
                return;
            }
        } else if (rawSlot == REDEEM_SINGLE_SLOT) {
            amount = currentBounty;
        } else {
            return;
        }

        int cost = getEffectiveRedeemCost(player, amount);
        if (countInventoryGold(player) < cost) {
            plugin.messages().send(player, "bounty-redeem-not-enough-gold",
                    Placeholder.unparsed("cost", String.valueOf(cost)));
            s.bountyErrorSound().play(player);
            return;
        }

        if (!deductInventoryGold(player, cost)) {
            plugin.messages().send(player, "bounty-redeem-not-enough-gold",
                    Placeholder.unparsed("cost", String.valueOf(cost)));
            s.bountyErrorSound().play(player);
            return;
        }
        int newBounty = Math.max(0, currentBounty - amount);
        setBounty(uuid, player.getName(), newBounty);

        s.bountyRedeemSound().play(player);
        plugin.messages().send(player, "bounty-redeem-success",
                Placeholder.unparsed("amount", String.valueOf(amount)),
                Placeholder.unparsed("cost", String.valueOf(cost)),
                Placeholder.unparsed("bounty", String.valueOf(newBounty)));

        if (newBounty == 0) {
            player.closeInventory();
        } else {
            openRedeemGui(player);
        }
    }

    // ------------------------------------------------------------------ Inventory Helpers

    private int getEffectiveMaxRedeem(Settings s) {
        SkillConfig sc = plugin.skillConfig();
        if (sc != null && sc.bountyLockBlockRedeem()) {
            return Math.min(s.bountyRedeemMax(), sc.bountyLockThreshold());
        }
        return s.bountyRedeemMax();
    }

    private double getRedeemDiscountPercent(Player player) {
        return plugin.perkResolver() != null ? plugin.perkResolver().getRedeemDiscountPercent(player) : 0.0;
    }

    private int getEffectiveRedeemCost(Player player, int amount) {
        int base = amount * plugin.settings().bountyRedeemCostPerBounty();
        return PerkResolver.applyDiscount(base, getRedeemDiscountPercent(player));
    }

    private static int countFreeGoldSpace(Player player) {
        int space = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || item.getType().isAir()) {
                space += 64;
            } else if (item.getType() == Material.GOLD_INGOT && item.getAmount() < 64) {
                space += (64 - item.getAmount());
            }
        }
        return space;
    }

    private static int countInventoryGold(Player player) {
        int total = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() == Material.GOLD_INGOT) {
                total += item.getAmount();
            }
        }
        return total;
    }

    private static boolean deductInventoryGold(Player player, int amount) {
        if (countInventoryGold(player) < amount) {
            return false;
        }
        int remaining = amount;
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (item == null || item.getType() != Material.GOLD_INGOT) {
                continue;
            }
            int take = Math.min(remaining, item.getAmount());
            int left = item.getAmount() - take;
            contents[i] = left <= 0 ? null : new ItemStack(Material.GOLD_INGOT, left);
            remaining -= take;
        }
        if (remaining > 0) {
            return false;
        }
        player.getInventory().setContents(contents);
        return true;
    }

    // ------------------------------------------------------------------ Formatting Helpers

    private static ItemStack glassPane(Material mat) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            item.setItemMeta(meta);
        }
        return item;
    }

    public static String formatDecimal(double value) {
        if (Math.abs(value - Math.rint(value)) < 1e-6) {
            return String.valueOf((int) Math.rint(value));
        }
        return String.format(Locale.ROOT, "%.1f", value);
    }

    public static String formatDuration(long seconds) {
        if (seconds < 60) {
            return seconds + "s";
        }
        if (seconds < 3600) {
            long m = seconds / 60;
            long s = seconds % 60;
            return s == 0 ? m + "m" : m + "m " + s + "s";
        }
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        return m == 0 ? h + "h" : h + "h " + m + "m";
    }

    public void shutdown() {
        for (BukkitTask task : respawnProtectionTasks.values()) {
            task.cancel();
        }
        respawnProtectionTasks.clear();
        respawnProtectionExpiry.clear();
        storage.close();
    }
}
