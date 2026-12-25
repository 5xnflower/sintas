package id.sintas.core.skill;

import id.sintas.core.config.Settings;
import id.sintas.core.display.TextFormatter;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Logger;

/**
 * Reloadable configuration wrapper backed by skills.yml.
 */
public final class SkillConfig {

    public record WeaponSkillSpec(
            CasualWeapon weapon,
            boolean enabled,
            String name,
            int slot,
            Material icon,
            int unlockHours,
            int durationSeconds,
            int cooldownSeconds,
            String description,
            String effectsSummary,
            Settings.SoundSetting primarySound,
            Settings.SoundSetting secondarySound,
            int hasteLevel,
            int speedLevel,
            int jumpLevel,
            int regenLevel,
            int absorptionLevel,
            int resistanceLevel,
            int slownessLevel,
            int strengthLevel,
            double dashStrength,
            double dashYBoost
    ) {
    }

    public record BountyMilestone(
            int bounty,
            double strengthPercent,
            double resistancePercent,
            String statText,
            String passiveText,
            String noteText
    ) {
    }

    public record BountyBuff(
            double meleeDamage,
            double defensePercent,
            double strengthPercent,
            double resistancePercent,
            String label,
            int milestoneBounty
    ) {
    }

    public record PassiveSettings(
            int markedBounty, int markedDurationSec, int markedCooldownSec,
            int heatShieldBounty, int heatShieldDurationSec, int heatShieldCooldownSec,
            int venomBounty, int venomHitsRequired, int venomDurationSec, int venomAmplifier, int venomCooldownSec,
            int lastStandBounty, double lastStandHpPct, int lastStandDurationSec, int lastStandAmplifier, int lastStandCooldownSec,
            int webTrapBounty, double webTrapTargetHpPct, int webTrapDurationSec, int webTrapCooldownSec,
            int cleanseBounty, int cleanseFireResDurationSec, int cleanseCooldownSec,
            int apexBounty, double apexCooldownReductionPct
    ) {
    }

    public record InfoItemSpec(
            boolean enabled,
            int slot,
            Material material,
            String name,
            List<String> lore
    ) {
    }

    public record MilestoneItemSpec(
            Material unlockedMaterial,
            Material lockedMaterial,
            boolean glintActive,
            String unlockedName,
            String lockedName,
            List<String> lore
    ) {
    }

    public record CutsceneSpec(
            boolean enabled,
            String title,
            String subtitle,
            String actionbar,
            int fadeInTicks,
            int stayTicks,
            int fadeOutTicks,
            Particle particle,
            int particleCount,
            int particlePulses,
            Settings.SoundSetting primarySound,
            Settings.SoundSetting secondarySound
    ) {
    }

    private final boolean enabled;
    private final Settings.SoundSetting guiOpenSound;
    private final Settings.SoundSetting guiErrorSound;

    private final String playtimeGuiTitle;
    private final int playtimeGuiSize;
    private final InfoItemSpec playtimeInfoItem;
    private final List<String> weaponLoreTemplate;

    private final String bountyGuiTitle;
    private final int bountyGuiSize;
    private final Material bountyBackgroundMaterial;
    private final InfoItemSpec bountyInfoItem;
    private final List<Integer> milestoneSlots;
    private final MilestoneItemSpec milestoneItem;

    private final String labelWeaponReady;
    private final String labelWeaponCooldown;
    private final String labelWeaponLockedPlaytime;
    private final String labelWeaponRequiresPvpOff;
    private final String labelMilestoneUnlocked;
    private final String labelMilestoneLocked;
    private final String labelLockActive;
    private final String labelLockInactive;
    private final String labelStatLineFormat;
    private final String labelPassiveLineFormat;
    private final String labelNoteLineFormat;

    private final boolean playtimeSkillsEnabled;
    private final boolean requireShiftLeftClick;
    private final Map<CasualWeapon, WeaponSkillSpec> weapons;

    private final boolean bountySkillsEnabled;
    private final double maxMeleeDamage;
    private final double maxDefensePercent;
    private final PassiveSettings passives;
    private final List<BountyMilestone> milestones;
    private final int maxMilestoneBounty;

    private final CutsceneSpec firstBountyCutscene;
    private final CutsceneSpec bountyLockCutscene;
    private final int bountyLockThreshold;
    private final boolean bountyLockBlockRedeem;
    private final boolean bountyLockBlockWaystones;
    private final boolean bountyLockBlockKits;
    private final boolean bountyLockBlockExtraEc;

    public SkillConfig(FileConfiguration c, Logger log) {
        this.enabled = c.getBoolean("enabled", true);
        this.guiOpenSound = sound(c, "gui-sounds.open", "minecraft:ui.button.click",
                Sound.UI_BUTTON_CLICK, 0.8, 1.1, log);
        this.guiErrorSound = sound(c, "gui-sounds.error", "minecraft:entity.villager.no",
                Sound.ENTITY_VILLAGER_NO, 1.0, 1.0, log);

        this.playtimeGuiTitle = c.getString("gui.playtime.title", "<gold><bold>Skills</bold></gold>");
        this.playtimeGuiSize = normalizeGuiSize(c.getInt("gui.playtime.size", 27));
        this.playtimeInfoItem = parseInfoItem(c, "gui.playtime.info-item", this.playtimeGuiSize,
                true, 4, Material.CLOCK, "<gold><bold>Playtime Progress</bold></gold>",
                List.of(
                        "<gray>Playtime: <white><playtime></white></gray>",
                        "<gray>Unlocked: <green><unlocked>/<total></green></gray>",
                        "<gray>PvP Status: <pvp_status></gray>",
                        "<gray>Trigger: <yellow>Shift + Left Click</yellow></gray>"
                ), log);
        List<String> wLore = c.getStringList("gui.playtime.weapon-lore");
        this.weaponLoreTemplate = (wLore == null || wLore.isEmpty())
                ? List.of(
                "<gray><description></gray>",
                "<gray>Effects: <aqua><effects></aqua></gray>",
                "<gray>Duration: <white><duration>s</white></gray>",
                "<gray>Cooldown: <white><cooldown></white></gray>",
                "<gray>Trigger: <yellow>Shift + Left Click</yellow></gray>",
                "<status>"
        )
                : List.copyOf(wLore);

        this.bountyGuiTitle = c.getString("gui.bounty.title", "<red><bold>Bounty Progress</bold></red>");
        this.bountyGuiSize = normalizeGuiSize(c.getInt("gui.bounty.size", 54));
        this.bountyBackgroundMaterial = parseBackgroundMaterial(
                c.getString("gui.bounty.background-material", "AIR"), Material.AIR,
                "gui.bounty.background-material", log);
        this.bountyInfoItem = parseInfoItem(c, "gui.bounty.info-item", this.bountyGuiSize,
                true, 4, Material.TOTEM_OF_UNDYING, "<red><bold>Bounty Overview</bold></red>",
                List.of(
                        "<gray>Your Bounty: <gold><bounty></gold></gray>",
                        "<gray>Active Milestone: <yellow><tier></yellow></gray>",
                        "<gray>Strength: <green>+<strength_pct>%</green> <dark_gray>(+<atk> DMG)</dark_gray></gray>",
                        "<gray>Resistance: <aqua>+<resistance_pct>%</aqua> <dark_gray>(-<def>% DMG)</dark_gray></gray>",
                        "<gray>High Bounty Lock: <yellow><threshold>+</yellow></gray>",
                        "<lock_status>"
                ), log);
        this.milestoneSlots = parseSlotList(c.getIntegerList("gui.bounty.milestone-slots"), this.bountyGuiSize);
        List<String> mLore = c.getStringList("gui.bounty.milestone-item.lore");
        this.milestoneItem = new MilestoneItemSpec(
                parseMaterial(c.getString("gui.bounty.milestone-item.material-unlocked", "LIME_STAINED_GLASS_PANE"),
                        Material.LIME_STAINED_GLASS_PANE, "gui.bounty.milestone-item.material-unlocked", log),
                parseMaterial(c.getString("gui.bounty.milestone-item.material-locked", "GRAY_STAINED_GLASS_PANE"),
                        Material.GRAY_STAINED_GLASS_PANE, "gui.bounty.milestone-item.material-locked", log),
                c.getBoolean("gui.bounty.milestone-item.glint-active", true),
                c.getString("gui.bounty.milestone-item.name-unlocked", "<green><bold>Bounty <bounty></bold></green>"),
                c.getString("gui.bounty.milestone-item.name-locked", "<gray><bold>Bounty <bounty></bold></gray>"),
                (mLore == null || mLore.isEmpty())
                        ? List.of("<status>", "<stat_line>", "<passive_line>", "<note_line>")
                        : List.copyOf(mLore)
        );

        this.labelWeaponReady = c.getString("gui.status-labels.weapon-ready", "<green>Unlocked and ready.</green>");
        this.labelWeaponCooldown = c.getString("gui.status-labels.weapon-cooldown",
                "<yellow>Cooldown left: <white><remaining></white></yellow>");
        this.labelWeaponLockedPlaytime = c.getString("gui.status-labels.weapon-locked-playtime",
                "<red>Locked (Unlocks at <required>, yours: <playtime>)</red>");
        this.labelWeaponRequiresPvpOff = c.getString("gui.status-labels.weapon-requires-pvp-off",
                "<red>Requires 0 Bounty and PvP OFF.</red>");
        this.labelMilestoneUnlocked = c.getString("gui.status-labels.milestone-unlocked", "<green>Status: Unlocked</green>");
        this.labelMilestoneLocked = c.getString("gui.status-labels.milestone-locked", "<red>Status: Locked</red>");
        this.labelLockActive = c.getString("gui.status-labels.lock-active",
                "<dark_red>Status: High Bounty lock active.</dark_red>");
        this.labelLockInactive = c.getString("gui.status-labels.lock-inactive",
                "<red>Status: PvP locked ON.</red>");
        this.labelStatLineFormat = c.getString("gui.status-labels.stat-line-format",
                "<gray>Stat: <green><stat></green></gray>");
        this.labelPassiveLineFormat = c.getString("gui.status-labels.passive-line-format",
                "<gray>Passive: <aqua><passive></aqua></gray>");
        this.labelNoteLineFormat = c.getString("gui.status-labels.note-line-format",
                "<yellow><note></yellow>");

        String playtimeBase = c.isConfigurationSection("playtime-skills") ? "playtime-skills" : "casual-path";
        this.playtimeSkillsEnabled = c.getBoolean(playtimeBase + ".enabled", true);
        this.requireShiftLeftClick = c.getBoolean(playtimeBase + ".require-shift-left-click", true);
        this.weapons = parseWeapons(c, playtimeBase + ".weapons", this.playtimeGuiSize, log);

        String bountyBase = c.isConfigurationSection("bounty-skills") ? "bounty-skills" : "bounty-path";
        this.bountySkillsEnabled = c.getBoolean(bountyBase + ".enabled", true);
        this.maxMeleeDamage = Math.max(0.0, c.getDouble(bountyBase + ".max-melee-damage", 6.0));
        this.maxDefensePercent = Math.max(0.0, Math.min(95.0, c.getDouble(bountyBase + ".max-defense-percent", 40.0)));
        this.passives = parsePassives(c, bountyBase + ".passives");
        this.milestones = parseMilestones(c, bountyBase + ".milestones");
        int maxBounty = 0;
        for (BountyMilestone m : this.milestones) {
            maxBounty = Math.max(maxBounty, m.bounty());
        }
        this.maxMilestoneBounty = maxBounty;

        String firstBountyCutscenePath = c.isConfigurationSection("cutscenes.first-bounty")
                ? "cutscenes.first-bounty" : "cutscenes.enter-bounty";
        this.firstBountyCutscene = parseCutscene(c, firstBountyCutscenePath,
                "<red><bold>WANTED</bold></red>",
                "<gold>You now have a Bounty. PvP is locked ON.</gold>",
                "<red>Bounty progress active. Weapon skills disabled.</red>",
                Particle.FLAME, 30, 3,
                "minecraft:entity.ender_dragon.growl", Sound.ENTITY_ENDER_DRAGON_GROWL, 0.7, 1.1,
                "", null, 0.0, 1.0, log);

        this.bountyLockThreshold = Math.max(1, c.getInt("cutscenes.bounty-lock.threshold", 250));
        this.bountyLockCutscene = parseCutscene(c, "cutscenes.bounty-lock",
                "<dark_red><bold>BOUNTY LOCKED</bold></dark_red>",
                "<red>Bounty exceeded <threshold>. No turning back.</red>",
                "<dark_red>High Bounty lock active above <threshold>.</dark_red>",
                Particle.SOUL_FIRE_FLAME, 40, 3,
                "minecraft:entity.wither.ambient", Sound.ENTITY_WITHER_AMBIENT, 0.9, 0.9,
                "minecraft:block.anvil.land", Sound.BLOCK_ANVIL_LAND, 0.7, 0.8, log);

        this.bountyLockBlockRedeem = c.getBoolean("cutscenes.bounty-lock.restrictions.block-bounty-redeem", true);
        this.bountyLockBlockWaystones = c.getBoolean("cutscenes.bounty-lock.restrictions.block-waystones", false);
        this.bountyLockBlockKits = c.getBoolean("cutscenes.bounty-lock.restrictions.block-kits", false);
        this.bountyLockBlockExtraEc = c.getBoolean("cutscenes.bounty-lock.restrictions.block-extra-enderchest", false);
    }

    public BountyBuff resolveBountyBuff(int bounty) {
        if (bounty <= 0 || milestones.isEmpty()) {
            return new BountyBuff(0.0, 0.0, 0.0, 0.0, "None", 0);
        }
        double bestStrengthPct = 0.0;
        double bestResistancePct = 0.0;
        int highestBounty = 0;
        for (BountyMilestone m : milestones) {
            if (bounty >= m.bounty()) {
                bestStrengthPct = Math.max(bestStrengthPct, m.strengthPercent());
                bestResistancePct = Math.max(bestResistancePct, m.resistancePercent());
                highestBounty = m.bounty();
            } else {
                break;
            }
        }
        if (highestBounty == 0) {
            return new BountyBuff(0.0, 0.0, 0.0, 0.0, "None", 0);
        }
        double melee = maxMeleeDamage * (bestStrengthPct / 100.0);
        double def = maxDefensePercent * (bestResistancePct / 100.0);
        return new BountyBuff(melee, def, bestStrengthPct, bestResistancePct, "Bounty " + highestBounty, highestBounty);
    }

    public static Component cleanParse(String raw, TagResolver resolver) {
        try {
            return TextFormatter.parse(raw != null ? raw : "", resolver)
                    .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
        } catch (RuntimeException ex) {
            return Component.text(raw != null ? raw : "")
                    .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
        }
    }

    public boolean enabled() { return enabled; }
    public Settings.SoundSetting guiOpenSound() { return guiOpenSound; }
    public Settings.SoundSetting guiErrorSound() { return guiErrorSound; }

    public String playtimeGuiTitle() { return playtimeGuiTitle; }
    public int playtimeGuiSize() { return playtimeGuiSize; }
    public InfoItemSpec playtimeInfoItem() { return playtimeInfoItem; }
    public List<String> weaponLoreTemplate() { return weaponLoreTemplate; }

    public String bountyGuiTitle() { return bountyGuiTitle; }
    public int bountyGuiSize() { return bountyGuiSize; }
    public Material bountyBackgroundMaterial() { return bountyBackgroundMaterial; }
    public InfoItemSpec bountyInfoItem() { return bountyInfoItem; }
    public List<Integer> milestoneSlots() { return milestoneSlots; }
    public MilestoneItemSpec milestoneItem() { return milestoneItem; }

    public String labelWeaponReady() { return labelWeaponReady; }
    public String labelWeaponCooldown() { return labelWeaponCooldown; }
    public String labelWeaponLockedPlaytime() { return labelWeaponLockedPlaytime; }
    public String labelWeaponRequiresPvpOff() { return labelWeaponRequiresPvpOff; }
    public String labelMilestoneUnlocked() { return labelMilestoneUnlocked; }
    public String labelMilestoneLocked() { return labelMilestoneLocked; }
    public String labelLockActive() { return labelLockActive; }
    public String labelLockInactive() { return labelLockInactive; }
    public String labelStatLineFormat() { return labelStatLineFormat; }
    public String labelPassiveLineFormat() { return labelPassiveLineFormat; }
    public String labelNoteLineFormat() { return labelNoteLineFormat; }

    public boolean casualPathEnabled() { return playtimeSkillsEnabled; }
    public boolean requireShiftLeftClick() { return requireShiftLeftClick; }
    public Map<CasualWeapon, WeaponSkillSpec> weapons() { return weapons; }
    public WeaponSkillSpec weapon(CasualWeapon w) { return weapons.get(w); }

    public boolean bountyPathEnabled() { return bountySkillsEnabled; }
    public PassiveSettings passives() { return passives; }
    public List<BountyMilestone> milestones() { return milestones; }
    public double maxMeleeDamage() { return maxMeleeDamage; }
    public double maxDefensePercent() { return maxDefensePercent; }
    public int maxMilestoneBounty() { return maxMilestoneBounty; }

    public CutsceneSpec firstBountyCutscene() { return firstBountyCutscene; }
    public CutsceneSpec bountyLockCutscene() { return bountyLockCutscene; }
    public int bountyLockThreshold() { return bountyLockThreshold; }
    public boolean bountyLockBlockRedeem() { return bountyLockBlockRedeem; }
    public boolean bountyLockBlockWaystones() { return bountyLockBlockWaystones; }
    public boolean bountyLockBlockKits() { return bountyLockBlockKits; }
    public boolean bountyLockBlockExtraEc() { return bountyLockBlockExtraEc; }

    // ------------------------------------------------------------------ Parsers

    private PassiveSettings parsePassives(FileConfiguration c, String base) {
        return new PassiveSettings(
                Math.max(1, c.getInt(base + ".marked.bounty", 100)),
                Math.max(1, c.getInt(base + ".marked.duration-seconds", 3)),
                Math.max(0, c.getInt(base + ".marked.cooldown-seconds", 10)),
                Math.max(1, c.getInt(base + ".heat-shield.bounty", 200)),
                Math.max(1, c.getInt(base + ".heat-shield.duration-seconds", 5)),
                Math.max(0, c.getInt(base + ".heat-shield.cooldown-seconds", 30)),
                Math.max(1, c.getInt(base + ".venom-edge.bounty", 300)),
                Math.max(1, c.getInt(base + ".venom-edge.hits-required", 5)),
                Math.max(1, c.getInt(base + ".venom-edge.duration-seconds", 3)),
                Math.max(0, c.getInt(base + ".venom-edge.amplifier", 0)),
                Math.max(0, c.getInt(base + ".venom-edge.cooldown-seconds", 15)),
                Math.max(1, c.getInt(base + ".last-stand.bounty", 400)),
                Math.max(1.0, Math.min(99.0, c.getDouble(base + ".last-stand.hp-threshold-percent", 30.0))),
                Math.max(1, c.getInt(base + ".last-stand.duration-seconds", 4)),
                Math.max(0, c.getInt(base + ".last-stand.amplifier", 0)),
                Math.max(0, c.getInt(base + ".last-stand.cooldown-seconds", 45)),
                Math.max(1, c.getInt(base + ".web-trap.bounty", 500)),
                Math.max(1.0, Math.min(99.0, c.getDouble(base + ".web-trap.target-hp-threshold-percent", 25.0))),
                Math.max(1, c.getInt(base + ".web-trap.duration-seconds", 4)),
                Math.max(0, c.getInt(base + ".web-trap.cooldown-seconds", 30)),
                Math.max(1, c.getInt(base + ".cleanse.bounty", 600)),
                Math.max(1, c.getInt(base + ".cleanse.fire-res-duration-seconds", 6)),
                Math.max(0, c.getInt(base + ".cleanse.cooldown-seconds", 45)),
                Math.max(1, c.getInt(base + ".apex.bounty", 700)),
                Math.max(0.0, Math.min(90.0, c.getDouble(base + ".apex.cooldown-reduction-percent", 25.0)))
        );
    }

    private InfoItemSpec parseInfoItem(FileConfiguration c, String path, int guiSize,
                                       boolean defEnabled, int defSlot, Material defMat,
                                       String defName, List<String> defLore, Logger log) {
        boolean en = c.getBoolean(path + ".enabled", defEnabled);
        int slot = clampSlot(c.getInt(path + ".slot", defSlot), guiSize);
        Material mat = parseMaterial(c.getString(path + ".material", defMat.name()), defMat, path + ".material", log);
        String name = c.getString(path + ".name", defName);
        List<String> lore = c.getStringList(path + ".lore");
        return new InfoItemSpec(en, slot, mat, name, (lore == null || lore.isEmpty()) ? defLore : List.copyOf(lore));
    }

    private static List<Integer> parseSlotList(List<Integer> raw, int guiSize) {
        if (raw == null || raw.isEmpty()) {
            return List.of(19, 28, 37, 38, 39, 30, 21, 22, 23, 32, 41, 42, 43, 34, 25);
        }
        List<Integer> out = new ArrayList<>(raw.size());
        for (Integer s : raw) {
            if (s != null) {
                out.add(clampSlot(s, guiSize));
            }
        }
        return List.copyOf(out);
    }

    private Map<CasualWeapon, WeaponSkillSpec> parseWeapons(FileConfiguration c, String basePath, int guiSize, Logger log) {
        EnumMap<CasualWeapon, WeaponSkillSpec> map = new EnumMap<>(CasualWeapon.class);
        map.put(CasualWeapon.SHOVEL, parseWeapon(c, basePath, guiSize, CasualWeapon.SHOVEL, "<yellow><bold>Shovel</bold></yellow>",
                10, Material.IRON_SHOVEL, 2, 15, 90,
                "Dig faster and move smoothly.", "Haste II + Speed I",
                "minecraft:block.gravel.break", Sound.BLOCK_GRAVEL_BREAK, 0.8, 1.0,
                "minecraft:item.shovel.flatten", Sound.ITEM_SHOVEL_FLATTEN, 0.9, 1.1,
                2, 1, 0, 0, 0, 0, 0, 0, 0.0, 0.0, log));
        map.put(CasualWeapon.PICKAXE, parseWeapon(c, basePath, guiSize, CasualWeapon.PICKAXE, "<aqua><bold>Pickaxe</bold></aqua>",
                11, Material.IRON_PICKAXE, 4, 15, 120,
                "Mine faster with lighter hops.", "Haste II + Jump Boost I",
                "minecraft:block.stone.break", Sound.BLOCK_STONE_BREAK, 0.8, 1.0,
                "minecraft:block.amethyst_block.chime", Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9, 1.2,
                2, 0, 1, 0, 0, 0, 0, 0, 0.0, 0.0, log));
        map.put(CasualWeapon.HOE, parseWeapon(c, basePath, guiSize, CasualWeapon.HOE, "<green><bold>Hoe</bold></green>",
                12, Material.IRON_HOE, 6, 10, 120,
                "Quick recovery and extra hearts.", "Regeneration II + Absorption II",
                "minecraft:item.hoe.till", Sound.ITEM_HOE_TILL, 0.8, 1.0,
                "minecraft:entity.player.levelup", Sound.ENTITY_PLAYER_LEVELUP, 0.8, 1.2,
                0, 0, 0, 2, 2, 0, 0, 0, 0.0, 0.0, log));
        map.put(CasualWeapon.SHIELD, parseWeapon(c, basePath, guiSize, CasualWeapon.SHIELD, "<gray><bold>Shield</bold></gray>",
                14, Material.SHIELD, 8, 8, 120,
                "Heavy guard stance.", "Resistance II + Slowness II",
                "minecraft:item.shield.block", Sound.ITEM_SHIELD_BLOCK, 0.9, 0.9,
                "minecraft:block.anvil.land", Sound.BLOCK_ANVIL_LAND, 0.6, 0.8,
                0, 0, 0, 0, 0, 2, 2, 0, 0.0, 0.0, log));
        map.put(CasualWeapon.AXE, parseWeapon(c, basePath, guiSize, CasualWeapon.AXE, "<gold><bold>Axe</bold></gold>",
                15, Material.IRON_AXE, 10, 10, 120,
                "Heavy power burst.", "Strength II + Slowness I",
                "minecraft:item.axe.strip", Sound.ITEM_AXE_STRIP, 0.9, 0.9,
                "minecraft:entity.player.attack.strong", Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.9, 0.9,
                0, 0, 0, 0, 0, 0, 1, 2, 0.0, 0.0, log));
        map.put(CasualWeapon.SWORD, parseWeapon(c, basePath, guiSize, CasualWeapon.SWORD, "<light_purple><bold>Sword</bold></light_purple>",
                16, Material.IRON_SWORD, 12, 10, 60,
                "Swift forward dash and speed.", "Speed II + Dash",
                "minecraft:entity.player.attack.sweep", Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.9, 1.1,
                "minecraft:entity.breeze.wind_burst", Sound.ENTITY_BREEZE_WIND_BURST, 0.8, 1.0,
                0, 2, 0, 0, 0, 0, 0, 0, 1.25, 0.25, log));
        return Collections.unmodifiableMap(map);
    }

    private WeaponSkillSpec parseWeapon(FileConfiguration c, String basePath, int guiSize, CasualWeapon w,
                                        String defName, int defSlot, Material defIcon,
                                        int defHours, int defDur, int defCd,
                                        String defDesc, String defEffects,
                                        String defS1Key, Sound defS1, double defV1, double defP1,
                                        String defS2Key, Sound defS2, double defV2, double defP2,
                                        int defHaste, int defSpeed, int defJump, int defRegen,
                                        int defAbs, int defRes, int defSlow, int defStr,
                                        double defDash, double defDashY, Logger log) {
        String base = basePath + "." + w.configKey();
        boolean en = c.getBoolean(base + ".enabled", true);
        String name = c.getString(base + ".name", defName);
        int slot = clampSlot(c.getInt(base + ".slot", defSlot), guiSize);
        Material icon = parseMaterial(c.getString(base + ".icon", defIcon.name()), defIcon, base + ".icon", log);
        int hours = Math.max(0, c.getInt(base + ".unlock-hours", defHours));
        int dur = Math.max(1, c.getInt(base + ".duration-seconds", defDur));
        int cd = Math.max(0, c.getInt(base + ".cooldown-seconds", defCd));
        String desc = c.getString(base + ".description", defDesc);
        String effects = c.getString(base + ".effects-summary", defEffects);
        Settings.SoundSetting s1 = sound(c, base + ".sounds.primary", defS1Key, defS1, defV1, defP1, log);
        Settings.SoundSetting s2 = sound(c, base + ".sounds.secondary", defS2Key, defS2, defV2, defP2, log);
        return new WeaponSkillSpec(
                w, en, name, slot, icon, hours, dur, cd, desc, effects, s1, s2,
                Math.max(0, c.getInt(base + ".haste-level", defHaste)),
                Math.max(0, c.getInt(base + ".speed-level", defSpeed)),
                Math.max(0, c.getInt(base + ".jump-level", defJump)),
                Math.max(0, c.getInt(base + ".regen-level", defRegen)),
                Math.max(0, c.getInt(base + ".absorption-level", defAbs)),
                Math.max(0, c.getInt(base + ".resistance-level", defRes)),
                Math.max(0, c.getInt(base + ".slowness-level", defSlow)),
                Math.max(0, c.getInt(base + ".strength-level", defStr)),
                Math.max(0.0, Math.min(3.5, c.getDouble(base + ".dash-strength", defDash))),
                Math.max(0.0, Math.min(1.2, c.getDouble(base + ".dash-y-boost", defDashY)))
        );
    }

    private List<BountyMilestone> parseMilestones(FileConfiguration c, String path) {
        TreeMap<Integer, BountyMilestone> sorted = new TreeMap<>();
        ConfigurationSection sec = c.getConfigurationSection(path);
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                int bountyVal;
                try {
                    bountyVal = Integer.parseInt(key.trim());
                } catch (NumberFormatException ignored) {
                    continue;
                }
                if (bountyVal <= 0) {
                    continue;
                }
                ConfigurationSection entry = sec.getConfigurationSection(key);
                if (entry == null) {
                    continue;
                }
                double strPct = Math.max(0.0, Math.min(100.0, entry.getDouble("strength-percent", 0.0)));
                double resPct = Math.max(0.0, Math.min(100.0, entry.getDouble("resistance-percent", 0.0)));
                String statText = entry.getString("stat-text", "");
                String passiveText = entry.getString("passive-text", "");
                String noteText = entry.getString("note-text", "");
                sorted.put(bountyVal, new BountyMilestone(bountyVal, strPct, resPct,
                        statText != null ? statText : "",
                        passiveText != null ? passiveText : "",
                        noteText != null ? noteText : ""));
            }
        }
        if (sorted.isEmpty()) {
            sorted.put(50, new BountyMilestone(50, 10.0, 0.0, "Strength +10%", "", ""));
            sorted.put(100, new BountyMilestone(100, 0.0, 0.0, "", "Marked: Glowing 3s on hit", ""));
            sorted.put(150, new BountyMilestone(150, 25.0, 0.0, "Strength +25%", "", ""));
            sorted.put(200, new BountyMilestone(200, 0.0, 15.0, "Resistance +15%", "Heat Shield: Fire Res 5s on fire or lava", ""));
            sorted.put(250, new BountyMilestone(250, 40.0, 0.0, "Strength +40%", "", "Warning: High Bounty lock above 250"));
            sorted.put(300, new BountyMilestone(300, 0.0, 0.0, "", "Venom Edge: Poison I 3s every 5th hit", ""));
            sorted.put(350, new BountyMilestone(350, 50.0, 0.0, "Strength +50%", "", ""));
            sorted.put(400, new BountyMilestone(400, 0.0, 35.0, "Resistance +35%", "Last Stand: Absorption I 4s below 30% HP", ""));
            sorted.put(450, new BountyMilestone(450, 65.0, 0.0, "Strength +65%", "", ""));
            sorted.put(500, new BountyMilestone(500, 0.0, 0.0, "", "Web Trap: Weaving 4s when target below 25% HP", ""));
            sorted.put(550, new BountyMilestone(550, 75.0, 0.0, "Strength +75%", "", ""));
            sorted.put(600, new BountyMilestone(600, 0.0, 60.0, "Resistance +60%", "Cleanse: Clear Poison + Fire Res 6s", ""));
            sorted.put(650, new BountyMilestone(650, 90.0, 0.0, "Strength +90%", "", ""));
            sorted.put(700, new BountyMilestone(700, 100.0, 0.0, "Strength +100% (Strength II)", "Apex: -25% passive cooldowns", ""));
            sorted.put(750, new BountyMilestone(750, 0.0, 100.0, "Resistance +100% (Resistance II)", "", "Final milestone"));
        }
        return List.copyOf(new ArrayList<>(sorted.values()));
    }

    private CutsceneSpec parseCutscene(FileConfiguration c, String path,
                                       String defTitle, String defSub, String defAction,
                                       Particle defParticle, int defCount, int defPulses,
                                       String defS1Key, Sound defS1, double defV1, double defP1,
                                       String defS2Key, Sound defS2, double defV2, double defP2,
                                       Logger log) {
        boolean en = c.getBoolean(path + ".enabled", true);
        String title = c.getString(path + ".title", defTitle);
        String sub = c.getString(path + ".subtitle", defSub);
        String action = c.getString(path + ".actionbar", defAction);
        int fadeIn = Math.max(0, c.getInt(path + ".fade-in-ticks", 10));
        int stay = Math.max(10, c.getInt(path + ".stay-ticks", 50));
        int fadeOut = Math.max(0, c.getInt(path + ".fade-out-ticks", 15));
        Particle particle = parseParticle(c.getString(path + ".particle", defParticle.name()),
                defParticle, path + ".particle", log);
        int count = Math.max(0, Math.min(100, c.getInt(path + ".particle-count", defCount)));
        int pulses = Math.max(1, Math.min(6, c.getInt(path + ".particle-pulses", defPulses)));

        String s1Raw = c.getString(path + ".sound", defS1Key);
        Settings.SoundSetting s1 = (s1Raw == null || s1Raw.isBlank() || defS1 == null)
                ? new Settings.SoundSetting(Sound.UI_BUTTON_CLICK, 0.0f, 1.0f)
                : new Settings.SoundSetting(parseSound(s1Raw, defS1, path + ".sound", log),
                (float) Math.max(0.0, c.getDouble(path + ".volume", defV1)),
                (float) Math.max(0.1, Math.min(2.0, c.getDouble(path + ".pitch", defP1))));

        String s2Raw = c.getString(path + ".secondary-sound", defS2Key);
        Settings.SoundSetting s2 = (s2Raw == null || s2Raw.isBlank() || defS2 == null)
                ? new Settings.SoundSetting(Sound.UI_BUTTON_CLICK, 0.0f, 1.0f)
                : new Settings.SoundSetting(parseSound(s2Raw, defS2, path + ".secondary-sound", log),
                (float) Math.max(0.0, c.getDouble(path + ".secondary-volume", defV2)),
                (float) Math.max(0.1, Math.min(2.0, c.getDouble(path + ".secondary-pitch", defP2))));

        return new CutsceneSpec(en, title, sub, action, fadeIn, stay, fadeOut, particle, count, pulses, s1, s2);
    }

    private static int normalizeGuiSize(int raw) {
        int clamped = Math.max(9, Math.min(54, raw));
        return ((clamped + 8) / 9) * 9;
    }

    private static int clampSlot(int raw, int guiSize) {
        return Math.max(0, Math.min(guiSize - 1, raw));
    }

    private static Material parseBackgroundMaterial(String raw, Material fallback, String path, Logger log) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if (norm.startsWith("MINECRAFT:")) {
            norm = norm.substring("MINECRAFT:".length());
        }
        if ("AIR".equals(norm) || "NONE".equals(norm) || "EMPTY".equals(norm)) {
            return Material.AIR;
        }
        return parseMaterial(norm, fallback, path, log);
    }

    private static Material parseMaterial(String raw, Material fallback, String path, Logger log) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if (norm.startsWith("MINECRAFT:")) {
            norm = norm.substring("MINECRAFT:".length());
        }
        Material mat = Material.matchMaterial(norm);
        if (mat == null || !mat.isItem()) {
            log.warning("Invalid material '" + raw + "' at " + path + " (using fallback).");
            return fallback;
        }
        return mat;
    }

    private static Particle parseParticle(String raw, Particle fallback, String path, Logger log) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if (norm.startsWith("MINECRAFT:")) {
            norm = norm.substring("MINECRAFT:".length());
        }
        try {
            Particle parsed = Particle.valueOf(norm);
            if (parsed.getDataType() != Void.class) {
                log.warning("Particle '" + raw + "' at " + path + " requires extra data (using fallback).");
                return fallback;
            }
            return parsed;
        } catch (IllegalArgumentException ex) {
            log.warning("Unknown particle '" + raw + "' at " + path + " (using fallback).");
            return fallback;
        }
    }

    private static Settings.SoundSetting sound(FileConfiguration c, String path, String defSound,
                                               Sound fallback, double defVol, double defPitch, Logger log) {
        String raw = c.getString(path + ".sound", defSound);
        Sound parsed = parseSound(raw, fallback, path + ".sound", log);
        float vol = (float) Math.max(0.0, c.getDouble(path + ".volume", defVol));
        float pitch = (float) Math.max(0.1, Math.min(2.0, c.getDouble(path + ".pitch", defPitch)));
        return new Settings.SoundSetting(parsed, vol, pitch);
    }

    private static Sound parseSound(String raw, Sound fallback, String path, Logger log) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        Registry<Sound> registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.SOUND_EVENT);
        NamespacedKey key = NamespacedKey.fromString(lower);
        if (key != null) {
            Sound s = registry.get(key);
            if (s != null) {
                return s;
            }
        }
        String norm = lower.replace('.', '_');
        NamespacedKey matched = registry.keyStream()
                .filter(k -> k.getKey().replace('.', '_').equals(norm))
                .findFirst()
                .orElse(null);
        if (matched != null) {
            Sound s = registry.get(matched);
            if (s != null) {
                return s;
            }
        }
        log.warning("Unknown sound '" + raw + "' at " + path + " (using fallback).");
        return fallback;
    }
}
