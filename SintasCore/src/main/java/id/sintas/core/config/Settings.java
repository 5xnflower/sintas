package id.sintas.core.config;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.potion.PotionType;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.time.ZoneId;
import java.util.Set;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * Snapshot immutable dari config.yml. Dibuat ulang setiap reload.
 */
public record Settings(
        // Disabled mobs
        boolean disabledMobsEnabled,
        Set<EntityType> disabledMobTypes,
        Set<CreatureSpawnEvent.SpawnReason> allowedSpawnReasons,
        boolean removeDisabledMobsOnChunkLoad,
        boolean stripGoldDrops,
        // Zombified Piglin gold drop blocker
        boolean zombifiedPiglinBlockGoldDrops,
        Set<Material> zombifiedPiglinBlockedDrops,
        // Recipes
        boolean recipeBlockEnabled,
        Set<Material> blockedRecipeResults,
        // End crystal
        boolean crystalBlockPlacement,
        Set<World.Environment> crystalAllowedEnvironments,
        boolean crystalCancelPlayerDamage,
        // Bed & anchor
        boolean bedBlockExplosion,
        boolean anchorBlockExplosion,
        boolean anchorBlockPlacement,
        // TNT minecart
        boolean tntMinecartBlockSpawn,
        boolean tntMinecartRemoveOnChunkLoad,
        boolean tntMinecartCancelPlayerDamage,
        // Totem
        boolean totemDropEnabled,
        Set<EntityType> totemDropEntities,
        // Stage 2: Enchant limits & Mace
        boolean enchantLimitsEnabled,
        int netheriteArmorMaxProtection,
        int diamondArmorMaxProtection,
        int netheriteToolsMaxSharpness,
        boolean blockSwordKnockback,
        boolean maceBlockAllEnchants,
        int maceCooldownSeconds,
        boolean maceCooldownOnlyOnPlayers,
        // Stage 2: Restricted items & potions
        boolean blockEnchantedGapple,
        boolean blockTippedArrowUse,
        boolean blockTippedArrowCraft,
        boolean blockSpectralArrow,
        boolean potionsEnabled,
        PotionFilterMode potionMode,
        Set<PotionType> potionAlwaysAllowBase,
        Set<PotionType> potionAllowedTypes,
        Set<PotionType> potionBlockedTypes,
        boolean potionBlockCustomHarmful,
        // Stage 2: Inventory limits & Ender Pearl
        boolean inventoryLimitsEnabled,
        Map<Material, Integer> inventoryMaxItems,
        boolean enderPearlEnabled,
        int enderPearlMaxStackSize,
        int enderPearlCooldownSeconds,
        // Stage 3: Fast Smelt & Fast Brew
        boolean fastSmeltEnabled,
        double fastSmeltSeconds,
        boolean fastSmeltScaleFuel,
        boolean fastBrewEnabled,
        double fastBrewSeconds,
        // Stage 3: Custom Crafting
        boolean customRecipesEnabled,
        boolean customRecipesDiscoverOnJoin,
        boolean customGoldenAppleEnabled,
        int customGoldenAppleAmount,
        boolean customGoldenAppleReplaceVanilla,
        boolean customCobwebEnabled,
        int customCobwebAmount,
        boolean customBreezeRodEnabled,
        Material customBreezeRodResult,
        int customBreezeRodAmount,
        boolean customEnderChestEnabled,
        int customEnderChestAmount,
        boolean customEnderChestReplaceVanilla,
        boolean customAnvilEnabled,
        int customAnvilAmount,
        boolean customAnvilReplaceVanilla,
        // Stage 4: Gold Storage
        boolean goldStorageEnabled,
        boolean goldBlockContainers,
        boolean goldBlockBundles,
        boolean goldBlockEntities,
        Set<EntityType> goldBlockedPickupEntities,
        // Stage 4: Wallet
        boolean walletEnabled,
        int walletCloseCooldownSeconds,
        String walletTitle,
        String walletLockedSlotName,
        List<String> walletLockedSlotLore,
        int walletFreeSlots,
        int walletRegularSlots,
        int walletPremiumSlots,
        String walletRegularPermission,
        String walletPremiumPermission,
        boolean walletVaultEconomyEnabled,
        WalletOverflowMode walletVaultOverflowMode,
        String walletVaultCurrencySingular,
        String walletVaultCurrencyPlural,
        String walletVaultFormatSuffix,
        SoundSetting walletOpenSound,
        SoundSetting walletTransferSound,
        SoundSetting walletCloseSound,
        SoundSetting walletErrorSound,
        // Stage 4: Ore Generator
        boolean oreGeneratorEnabled,
        boolean oreGeneratorCobblestone,
        boolean oreGeneratorStone,
        Map<Material, Double> oreGeneratorChances,
        // Stage 5: Bounty & PvP
        boolean bountyEnabled,
        String bountyGuiTitle,
        String bountyMostWantedGuiTitle,
        SoundSetting bountyOpenSound,
        SoundSetting bountyClickSound,
        SoundSetting bountyClaimSound,
        SoundSetting bountyRedeemSound,
        SoundSetting bountyErrorSound,
        int pvpToggleCooldownSeconds,
        int bountyBuffStep,
        int bountyMaxBuffBounty,
        double bountyMeleeDamagePerStep,
        double bountyMaxMeleeDamage,
        double bountyDefensePercentPerStep,
        double bountyMaxDefensePercent,
        int bountyTargetCooldownSeconds,
        boolean bountyCheckSameIp,
        int bountyMinVictimPlaytimeMinutes,
        int bountyZeroKillGain,
        double bountyPositiveGainPercent,
        int bountyPositiveMinGain,
        double bountyPositiveLossPercent,
        int bountyZeroKillGold,
        int bountyPositiveBaseGold,
        int bountyPositiveBonusPerStep,
        int bountyPositiveBountyStep,
        int bountyPositiveMaxGold,
        int bountyMaxRewardQueue,
        String bountyClaimGuiTitle,
        Sound bountyClaimOpenSound,
        float bountyClaimOpenVolume,
        float bountyClaimOpenPitch,
        int bountyRespawnProtectionSeconds,
        boolean bountyAutoPvpOffOnZeroBounty,
        boolean bountyKillEffectsEnabled,
        boolean bountyKillLightning,
        SoundSetting bountyKillSound,
        double bountyKillSoundRadius,
        String bountyKillTitle,
        String bountyKillSubtitle,
        int bountyKillTitleFadeInTicks,
        int bountyKillTitleStayTicks,
        int bountyKillTitleFadeOutTicks,
        int bountyRedeemMax,
        int bountyRedeemCostPerBounty,
        int bountyRedeemPartialAmount,
        String bountyRedeemGuiTitle,
        Sound bountyRedeemOpenSound,
        float bountyRedeemOpenVolume,
        float bountyRedeemOpenPitch,
        // Stage 6: Casual Skills (Bounty 0)
        boolean skillsEnabled,
        int skillCombatTagFallbackSeconds,
        int skillReadyWindowSeconds,
        boolean hasteSkillEnabled,
        int hasteSkillLevel,
        int hasteSkillDurationSeconds,
        int hasteSkillCooldownSeconds,
        Sound hasteRaiseSound,
        float hasteRaiseVolume,
        float hasteRaisePitch,
        Sound hasteActivateSound,
        float hasteActivateVolume,
        float hasteActivatePitch,
        boolean speedSkillEnabled,
        int speedSkillLevel,
        int speedSkillDurationSeconds,
        int speedSkillCooldownSeconds,
        Sound speedSound,
        float speedVolume,
        float speedPitch,
        // Stage 7: Scoreboard & Tab List
        boolean scoreboardEnabled,
        int scoreboardUpdateTicks,
        String scoreboardTitle,
        String scoreboardPvpLocked,
        String scoreboardPvpOn,
        String scoreboardPvpOff,
        String scoreboardNoFaction,
        List<String> scoreboardLines,
        boolean tabListEnabled,
        int tabListUpdateTicks,
        boolean tabListFormatNames,
        boolean tabListSortByRank,
        boolean tabStaffEnabled,
        String tabStaffPermission,
        String tabStaffGroup,
        String tabStaffName,
        String tabStaffTag,
        int tabStaffOrder,
        String tabPremiumPermission,
        String tabPremiumGroup,
        String tabPremiumName,
        String tabPremiumTag,
        int tabPremiumOrder,
        String tabRegularPermission,
        String tabRegularGroup,
        String tabRegularName,
        String tabRegularTag,
        int tabRegularOrder,
        String tabListDefaultPrefix,
        String tabListDefaultRankName,
        Map<String, Integer> tabListGroupWeights,
        String tabListNameFormat,
        List<String> tabListHeader,
        List<String> tabListFooter,
        // Stage 8: Carry, Shift Pickup & Fraksi
        boolean carryEnabled,
        double carryMaxDistance,
        boolean carryUncarryOnCombatTag,
        double carryMaxTeleportDistance,
        boolean shiftPickupEnabled,
        boolean shiftPickupShowHint,
        boolean fraksiEnabled,
        int fraksiMinBounty,
        int fraksiCreateCostGold,
        int fraksiMaxMembers,
        int fraksiMinNameLength,
        int fraksiMaxNameLength,
        int fraksiInviteExpireSeconds,
        int fraksiNamePromptSeconds,
        Sound fraksiNpcOpenSound,
        float fraksiNpcOpenVolume,
        float fraksiNpcOpenPitch,
        SoundSetting fraksiOpenSound,
        SoundSetting fraksiClickSound,
        SoundSetting fraksiCreatedSound,
        SoundSetting fraksiInviteSound,
        SoundSetting fraksiJoinSound,
        SoundSetting fraksiKickSound,
        SoundSetting fraksiLeaveSound,
        SoundSetting fraksiDisbandSound,
        SoundSetting fraksiErrorSound,
        String fraksiNpcGuiTitle,
        String fraksiGuiTitle,
        String fraksiInviteGuiTitle,
        // Stage 9: Report & Redeem Code
        boolean reportEnabled,
        int reportCooldownSeconds,
        int reportMinLength,
        int reportMaxLength,
        boolean reportLogToConsole,
        SoundSetting reportStaffSound,
        SoundSetting reportSubmitSound,
        boolean redeemCodeEnabled,
        int redeemCodePromptSeconds,
        String redeemCodeGuiTitle,
        SoundSetting redeemCodeOpenSound,
        SoundSetting redeemCodeClickSound,
        SoundSetting redeemCodeSuccessSound,
        SoundSetting redeemCodeErrorSound,
        // Stage 10: Rank Tickets (Voucher Membership)
        TicketSettings tickets
) {

    public record TicketSettings(
            boolean enabled,
            ZoneId timezone,
            int expireCheckIntervalSeconds,
            String confirmGuiTitle,
            Material regularMaterial,
            boolean regularGlow,
            String regularGroup,
            String regularDisplayName,
            Material premiumMaterial,
            boolean premiumGlow,
            String premiumGroup,
            String premiumDisplayName,
            SoundSetting openSound,
            SoundSetting confirmSound,
            SoundSetting cancelSound,
            SoundSetting errorSound
    ) {
    }

    public record SoundSetting(Sound sound, float volume, float pitch) {
        public void play(Player player) {
            if (player != null && sound != null && volume > 0.0f) {
                player.playSound(player.getLocation(), sound, SoundCategory.MASTER, volume, pitch);
            }
        }
    }

    public enum PotionFilterMode {
        WHITELIST,
        DEBUFF_ONLY
    }

    public enum WalletOverflowMode {
        INVENTORY,
        CANCEL
    }

    private static final List<String> DEFAULT_ZOMBIFIED_PIGLIN_BLOCKED_DROPS = List.of(
            "GOLD_NUGGET", "GOLD_INGOT", "GOLD_BLOCK", "RAW_GOLD",
            "GOLDEN_SWORD", "GOLDEN_AXE", "GOLDEN_PICKAXE", "GOLDEN_SHOVEL", "GOLDEN_HOE",
            "GOLDEN_HELMET", "GOLDEN_CHESTPLATE", "GOLDEN_LEGGINGS", "GOLDEN_BOOTS",
            "GOLDEN_HORSE_ARMOR"
    );

    private static final List<String> DEFAULT_ALWAYS_ALLOW_BASE = List.of(
            "WATER", "AWKWARD", "MUNDANE", "THICK"
    );

    private static final List<String> DEFAULT_ALLOWED_POTIONS = List.of(
            "SWIFTNESS", "LONG_SWIFTNESS",
            "HEALING", "STRONG_HEALING",
            "TURTLE_MASTER", "LONG_TURTLE_MASTER", "STRONG_TURTLE_MASTER"
    );

    private static final List<String> DEFAULT_BLOCKED_POTIONS = List.of(
            "STRONG_SWIFTNESS",
            "STRENGTH", "LONG_STRENGTH", "STRONG_STRENGTH",
            "REGENERATION", "LONG_REGENERATION", "STRONG_REGENERATION",
            "INVISIBILITY", "LONG_INVISIBILITY",
            "SLOW_FALLING", "LONG_SLOW_FALLING"
    );

    private static final List<String> DEFAULT_GOLD_PICKUP_ENTITIES = List.of(
            "ALLAY", "FOX", "COPPER_GOLEM"
    );

    private static final List<String> DEFAULT_WALLET_LOCKED_LORE = List.of(
            "<gray>Current capacity: <yellow><max></yellow> Gold Ingots.</gray>",
            "<gray>Withdraw below the limit to deposit again.</gray>"
    );

    private static final List<String> DEFAULT_SCOREBOARD_LINES = List.of(
            "",
            "<#f59e0b>▎</#f59e0b> <gray>Faction:</gray> <white><faction></white>",
            "<#f59e0b>▎</#f59e0b> <gray>Bounty:</gray> <white><bounty></white>",
            "<#f59e0b>▎</#f59e0b> <gray>Wallet:</gray> <#fde047><wallet> Gold</#fde047>",
            "<#f59e0b>▎</#f59e0b> <gray>PvP:</gray> <pvp>",
            ""
    );

    private static final List<String> DEFAULT_TAB_HEADER = List.of(
            "",
            "<gradient:#f59e0b:#fde047><bold>SINTAS SMP</bold></gradient>",
            "<gray>Most Wanted</gray>",
            ""
    );

    private static final List<String> DEFAULT_TAB_FOOTER = List.of(
            "",
            "<gray>Online:</gray> <white><online></white><dark_gray>/<gray><max_players></gray></dark_gray>  <dark_gray>│</dark_gray>  <gray>Ping:</gray> <ping_colored>  <dark_gray>│</dark_gray>  <gray>TPS:</gray> <tps_colored>",
            ""
    );

    public static Settings load(FileConfiguration c, Logger log) {
        PotionFilterMode mode = parsePotionMode(
                c.getString("restricted-items.potions.mode", "WHITELIST"), log);

        List<String> alwaysAllowBaseRaw = c.isList("restricted-items.potions.always-allow-base")
                ? c.getStringList("restricted-items.potions.always-allow-base")
                : DEFAULT_ALWAYS_ALLOW_BASE;
        List<String> allowedTypesRaw = c.isList("restricted-items.potions.allowed-types")
                ? c.getStringList("restricted-items.potions.allowed-types")
                : DEFAULT_ALLOWED_POTIONS;
        List<String> blockedTypesRaw = c.isList("restricted-items.potions.blocked-types")
                ? c.getStringList("restricted-items.potions.blocked-types")
                : DEFAULT_BLOCKED_POTIONS;

        Material breezeRodResult = parseItemMaterial(
                c.getString("custom-recipes.breeze-rod.result", "BREEZE_ROD"),
                Material.BREEZE_ROD,
                "custom-recipes.breeze-rod.result",
                log
        );

        List<String> goldPickupRaw = c.isList("gold-storage.blocked-pickup-entities")
                ? c.getStringList("gold-storage.blocked-pickup-entities")
                : DEFAULT_GOLD_PICKUP_ENTITIES;

        List<String> lockedLoreRaw = c.isList("wallet.locked-slot-lore")
                ? List.copyOf(c.getStringList("wallet.locked-slot-lore"))
                : DEFAULT_WALLET_LOCKED_LORE;

        List<String> piglinBlockedRaw = c.isList("zombified-piglin-gold-drops.blocked-materials")
                ? c.getStringList("zombified-piglin-gold-drops.blocked-materials")
                : DEFAULT_ZOMBIFIED_PIGLIN_BLOCKED_DROPS;

        WalletOverflowMode overflowMode = parseWalletOverflowMode(
                c.getString("wallet.vault-economy.overflow-mode", "INVENTORY"), log);

        return new Settings(
                c.getBoolean("disabled-mobs.enabled", true),
                parseEnums(c.getStringList("disabled-mobs.types"), EntityType.class, "disabled-mobs.types", log),
                parseEnums(c.getStringList("disabled-mobs.allowed-spawn-reasons"), CreatureSpawnEvent.SpawnReason.class,
                        "disabled-mobs.allowed-spawn-reasons", log),
                c.getBoolean("disabled-mobs.remove-on-chunk-load", true),
                c.getBoolean("disabled-mobs.strip-gold-drops", true),

                c.getBoolean("zombified-piglin-gold-drops.enabled", true),
                parseEnums(piglinBlockedRaw, Material.class, "zombified-piglin-gold-drops.blocked-materials", log),

                c.getBoolean("blocked-recipe-results.enabled", true),
                parseEnums(c.getStringList("blocked-recipe-results.materials"), Material.class,
                        "blocked-recipe-results.materials", log),

                c.getBoolean("explosive-pvp.end-crystal.block-placement", true),
                parseEnums(c.getStringList("explosive-pvp.end-crystal.allowed-environments"), World.Environment.class,
                        "explosive-pvp.end-crystal.allowed-environments", log),
                c.getBoolean("explosive-pvp.end-crystal.cancel-player-damage", true),

                c.getBoolean("explosive-pvp.bed.block-explosion", true),
                c.getBoolean("explosive-pvp.respawn-anchor.block-explosion", true),
                c.getBoolean("explosive-pvp.respawn-anchor.block-placement", false),

                c.getBoolean("explosive-pvp.tnt-minecart.block-spawn", true),
                c.getBoolean("explosive-pvp.tnt-minecart.remove-on-chunk-load", true),
                c.getBoolean("explosive-pvp.tnt-minecart.cancel-player-damage", true),

                c.getBoolean("totem-drop.enabled", true),
                parseEnums(c.getStringList("totem-drop.entities"), EntityType.class, "totem-drop.entities", log),

                c.getBoolean("enchant-limits.enabled", true),
                c.getInt("enchant-limits.netherite-armor-max-protection", 3),
                c.getInt("enchant-limits.diamond-armor-max-protection", 4),
                c.getInt("enchant-limits.netherite-tools-max-sharpness", 5),
                c.getBoolean("enchant-limits.block-sword-knockback", true),
                c.getBoolean("enchant-limits.mace.block-all-enchants", true),
                Math.max(0, c.getInt("enchant-limits.mace.cooldown-seconds", 180)),
                c.getBoolean("enchant-limits.mace.cooldown-only-on-players", false),

                c.getBoolean("restricted-items.enchanted-golden-apple.block-use", true),
                c.getBoolean("restricted-items.tipped-arrow.block-use", true),
                c.getBoolean("restricted-items.tipped-arrow.block-craft", true),
                c.getBoolean("restricted-items.tipped-arrow.block-spectral-arrow", true),
                c.getBoolean("restricted-items.potions.enabled", false),
                mode,
                parseEnums(alwaysAllowBaseRaw, PotionType.class, "restricted-items.potions.always-allow-base", log),
                parseEnums(allowedTypesRaw, PotionType.class, "restricted-items.potions.allowed-types", log),
                parseEnums(blockedTypesRaw, PotionType.class, "restricted-items.potions.blocked-types", log),
                c.getBoolean("restricted-items.potions.block-custom-harmful", true),

                c.getBoolean("inventory-limits.enabled", true),
                parseInventoryMaxItems(c.getConfigurationSection("inventory-limits.max-items"), log),
                c.getBoolean("inventory-limits.ender-pearl.enabled", true),
                Math.max(1, Math.min(99, c.getInt("inventory-limits.ender-pearl.max-stack-size", 8))),
                Math.max(0, c.getInt("inventory-limits.ender-pearl.cooldown-seconds", 15)),

                c.getBoolean("qol.fast-smelt.enabled", true),
                Math.max(0.05, c.getDouble("qol.fast-smelt.seconds", 0.3)),
                c.getBoolean("qol.fast-smelt.scale-fuel-consumption", true),
                c.getBoolean("qol.fast-brew.enabled", true),
                Math.max(0.05, c.getDouble("qol.fast-brew.seconds", 0.5)),

                c.getBoolean("custom-recipes.enabled", true),
                c.getBoolean("custom-recipes.discover-on-join", true),
                c.getBoolean("custom-recipes.golden-apple.enabled", true),
                clampAmount(c.getInt("custom-recipes.golden-apple.amount", 1)),
                c.getBoolean("custom-recipes.golden-apple.replace-vanilla", true),
                c.getBoolean("custom-recipes.cobweb.enabled", true),
                clampAmount(c.getInt("custom-recipes.cobweb.amount", 1)),
                c.getBoolean("custom-recipes.breeze-rod.enabled", true),
                breezeRodResult,
                clampAmount(c.getInt("custom-recipes.breeze-rod.amount", 1)),
                c.getBoolean("custom-recipes.ender-chest.enabled", true),
                clampAmount(c.getInt("custom-recipes.ender-chest.amount", 1)),
                c.getBoolean("custom-recipes.ender-chest.replace-vanilla", false),
                c.getBoolean("custom-recipes.anvil.enabled", true),
                clampAmount(c.getInt("custom-recipes.anvil.amount", 1)),
                c.getBoolean("custom-recipes.anvil.replace-vanilla", false),

                c.getBoolean("gold-storage.enabled", true),
                c.getBoolean("gold-storage.block-containers", true),
                c.getBoolean("gold-storage.block-bundles", true),
                c.getBoolean("gold-storage.block-entities", true),
                parseEnums(goldPickupRaw, EntityType.class, "gold-storage.blocked-pickup-entities", log),

                c.getBoolean("wallet.enabled", true),
                Math.max(0, c.getInt("wallet.close-cooldown-seconds", 10)),
                c.getString("wallet.title", "<gold><bold>Wallet</bold></gold> <dark_gray>(<yellow><balance></yellow>/<gray><max></gray>)</dark_gray>"),
                c.getString("wallet.locked-slot-name", "<red>Locked Slot (Read-Only)</red>"),
                lockedLoreRaw,
                normalizeWalletSlots(c.getInt("wallet.slots.free", 9)),
                normalizeWalletSlots(c.getInt("wallet.slots.regular", 18)),
                normalizeWalletSlots(c.getInt("wallet.slots.premium", 27)),
                c.getString("wallet.permissions.regular", "sintascore.wallet.regular"),
                c.getString("wallet.permissions.premium", "sintascore.wallet.premium"),
                c.getBoolean("wallet.vault-economy.enabled", true),
                overflowMode,
                c.getString("wallet.vault-economy.currency-singular", "Gold Ingot"),
                c.getString("wallet.vault-economy.currency-plural", "Gold Ingots"),
                c.getString("wallet.vault-economy.format-suffix", " Gold"),
                parseSoundSetting(c, "wallet.sounds.open", "minecraft:block.chest.open",
                        Sound.BLOCK_CHEST_OPEN, 0.7, 1.1, log),
                parseSoundSetting(c, "wallet.sounds.transfer", "minecraft:entity.experience_orb.pickup",
                        Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5, 1.3, log),
                parseSoundSetting(c, "wallet.sounds.close", "minecraft:block.chest.close",
                        Sound.BLOCK_CHEST_CLOSE, 0.7, 1.1, log),
                parseSoundSetting(c, "wallet.sounds.error", "minecraft:entity.villager.no",
                        Sound.ENTITY_VILLAGER_NO, 0.9, 1.0, log),

                c.getBoolean("ore-generator.enabled", true),
                c.getBoolean("ore-generator.apply-to-cobblestone", true),
                c.getBoolean("ore-generator.apply-to-stone", true),
                parseOreChances(c.getConfigurationSection("ore-generator.ores"), log),

                c.getBoolean("bounty.enabled", true),
                c.getString("bounty.gui-title", "<gold><bold>Bounty</bold></gold>"),
                c.getString("bounty.most-wanted-gui-title", "<gold><bold>Most Wanted</bold></gold> <dark_gray>(<page>/<total_pages>)</dark_gray>"),
                parseSoundSetting(c, "bounty.sounds.open", "minecraft:ui.button.click",
                        Sound.UI_BUTTON_CLICK, 0.7, 1.1, log),
                parseSoundSetting(c, "bounty.sounds.click", "minecraft:ui.button.click",
                        Sound.UI_BUTTON_CLICK, 0.8, 1.0, log),
                parseSoundSetting(c, "bounty.sounds.claim", "minecraft:entity.experience_orb.pickup",
                        Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0, 1.2, log),
                parseSoundSetting(c, "bounty.sounds.redeem", "minecraft:entity.player.levelup",
                        Sound.ENTITY_PLAYER_LEVELUP, 1.0, 1.2, log),
                parseSoundSetting(c, "bounty.sounds.error", "minecraft:entity.villager.no",
                        Sound.ENTITY_VILLAGER_NO, 1.0, 1.0, log),
                Math.max(0, c.getInt("bounty.pvp-toggle-cooldown-seconds", 5)),
                Math.max(1, c.getInt("bounty.buff.bounty-step", 100)),
                Math.max(0, c.getInt("bounty.buff.max-bounty", 1000)),
                Math.max(0.0, c.getDouble("bounty.buff.melee-damage-per-step", 0.6)),
                Math.max(0.0, c.getDouble("bounty.buff.max-melee-damage", 6.0)),
                Math.max(0.0, c.getDouble("bounty.buff.defense-percent-per-step", 4.0)),
                Math.max(0.0, Math.min(95.0, c.getDouble("bounty.buff.max-defense-percent", 40.0))),
                Math.max(0, c.getInt("bounty.kill-conditions.target-cooldown-seconds", 7200)),
                c.getBoolean("bounty.kill-conditions.check-same-ip", true),
                Math.max(0, c.getInt("bounty.kill-conditions.min-victim-playtime-minutes", 0)),
                Math.max(0, c.getInt("bounty.transfer.zero-bounty-gain", 50)),
                Math.max(0.0, c.getDouble("bounty.transfer.positive-gain-percent", 25.0)),
                Math.max(0, c.getInt("bounty.transfer.positive-min-gain", 50)),
                Math.max(0.0, Math.min(100.0, c.getDouble("bounty.transfer.positive-loss-percent", 30.0))),
                Math.max(0, c.getInt("bounty.reward.zero-bounty-gold", 10)),
                Math.max(0, c.getInt("bounty.reward.positive-base-gold", 20)),
                Math.max(0, c.getInt("bounty.reward.positive-bonus-per-step", 15)),
                Math.max(1, c.getInt("bounty.reward.positive-bounty-step", 50)),
                Math.max(0, c.getInt("bounty.reward.positive-max-gold", 192)),
                Math.max(0, c.getInt("bounty.reward.max-queue", 27)),
                c.getString("bounty.reward.gui-title", "<gold><bold>Claim Reward</bold></gold> <dark_gray>(<page>/<total_pages>)</dark_gray>"),
                parseSound(c.getString("bounty.reward.open-sound", "minecraft:item.armor.equip_gold"),
                        Sound.ITEM_ARMOR_EQUIP_GOLD, "bounty.reward.open-sound", log),
                (float) Math.max(0.0, c.getDouble("bounty.reward.open-sound-volume", 1.0)),
                (float) Math.max(0.1, Math.min(2.0, c.getDouble("bounty.reward.open-sound-pitch", 1.0))),
                Math.max(0, c.getInt("bounty.respawn.protection-seconds", 60)),
                c.getBoolean("bounty.respawn.auto-pvp-off-on-zero-bounty", true),
                c.getBoolean("bounty.kill-effects.enabled", true),
                c.getBoolean("bounty.kill-effects.lightning", true),
                new SoundSetting(
                        parseSound(c.getString("bounty.kill-effects.sound", "minecraft:entity.wither.spawn"),
                                Sound.ENTITY_WITHER_SPAWN, "bounty.kill-effects.sound", log),
                        (float) Math.max(0.0, c.getDouble("bounty.kill-effects.sound-volume", 1.0)),
                        (float) Math.max(0.1, Math.min(2.0, c.getDouble("bounty.kill-effects.sound-pitch", 1.0)))
                ),
                Math.max(0.0, c.getDouble("bounty.kill-effects.sound-radius", 32.0)),
                c.getString("bounty.kill-effects.title", "<red><bold>YOU KILLED <victim></bold></red>"),
                c.getString("bounty.kill-effects.subtitle", "<gold>+<gain> Bounty</gold> <dark_gray>|</dark_gray> <yellow>+<gold_amount> Gold Ingot</yellow>"),
                Math.max(0, c.getInt("bounty.kill-effects.title-fade-in-ticks", 10)),
                Math.max(0, c.getInt("bounty.kill-effects.title-stay-ticks", 50)),
                Math.max(0, c.getInt("bounty.kill-effects.title-fade-out-ticks", 15)),
                Math.max(0, c.getInt("bounty.redeem.max-bounty", 250)),
                Math.max(1, c.getInt("bounty.redeem.cost-per-bounty", 2)),
                Math.max(1, c.getInt("bounty.redeem.partial-amount", 50)),
                c.getString("bounty.redeem.gui-title", "<gold><bold>Redeem Bounty</bold></gold>"),
                parseSound(c.getString("bounty.redeem.open-sound", "minecraft:item.armor.equip_gold"),
                        Sound.ITEM_ARMOR_EQUIP_GOLD, "bounty.redeem.open-sound", log),
                (float) Math.max(0.0, c.getDouble("bounty.redeem.open-sound-volume", 1.0)),
                (float) Math.max(0.1, Math.min(2.0, c.getDouble("bounty.redeem.open-sound-pitch", 1.0))),

                c.getBoolean("skills.enabled", true),
                Math.max(0, c.getInt("skills.combat-tag-fallback-seconds", 15)),
                Math.max(1, c.getInt("skills.ready-window-seconds", 5)),

                c.getBoolean("skills.haste.enabled", true),
                Math.max(1, Math.min(10, c.getInt("skills.haste.level", 2))),
                Math.max(1, c.getInt("skills.haste.duration-seconds", 15)),
                Math.max(0, c.getInt("skills.haste.cooldown-seconds", 120)),
                parseSound(c.getString("skills.haste.raise-sound", "entity.experience_orb.pickup"),
                        Sound.ENTITY_EXPERIENCE_ORB_PICKUP, "skills.haste.raise-sound", log),
                (float) Math.max(0.0, c.getDouble("skills.haste.raise-volume", 0.8)),
                (float) Math.max(0.1, Math.min(2.0, c.getDouble("skills.haste.raise-pitch", 1.2))),
                parseSound(c.getString("skills.haste.activate-sound", "entity.player.levelup"),
                        Sound.ENTITY_PLAYER_LEVELUP, "skills.haste.activate-sound", log),
                (float) Math.max(0.0, c.getDouble("skills.haste.activate-volume", 0.7)),
                (float) Math.max(0.1, Math.min(2.0, c.getDouble("skills.haste.activate-pitch", 1.3))),

                c.getBoolean("skills.speed.enabled", true),
                Math.max(1, Math.min(10, c.getInt("skills.speed.level", 2))),
                Math.max(1, c.getInt("skills.speed.duration-seconds", 15)),
                Math.max(0, c.getInt("skills.speed.cooldown-seconds", 60)),
                parseSound(c.getString("skills.speed.sound", "entity.experience_orb.pickup"),
                        Sound.ENTITY_EXPERIENCE_ORB_PICKUP, "skills.speed.sound", log),
                (float) Math.max(0.0, c.getDouble("skills.speed.volume", 0.8)),
                (float) Math.max(0.1, Math.min(2.0, c.getDouble("skills.speed.pitch", 1.4))),

                c.getBoolean("scoreboard.enabled", true),
                Math.max(10, c.getInt("scoreboard.update-interval-ticks", 40)),
                c.getString("scoreboard.title", "<#fbbf24><bold><player></bold></#fbbf24>"),
                c.getString("scoreboard.pvp-locked", "<red><bold>LOCKED</bold></red>"),
                c.getString("scoreboard.pvp-on", "<green><bold>ON</bold></green>"),
                c.getString("scoreboard.pvp-off", "<gray><bold>OFF</bold></gray>"),
                c.getString("scoreboard.no-faction", "<gray>None</gray>"),
                c.isList("scoreboard.lines")
                        ? List.copyOf(c.getStringList("scoreboard.lines"))
                        : DEFAULT_SCOREBOARD_LINES,

                c.getBoolean("tab-list.enabled", true),
                Math.max(10, c.getInt("tab-list.update-interval-ticks", 60)),
                c.getBoolean("tab-list.format-player-names", true),
                c.getBoolean("tab-list.sort-by-rank", true),
                c.getBoolean("tab-list.staff.enabled", true),
                c.getString("tab-list.staff.permission", "sintascore.staff.report"),
                c.getString("tab-list.staff.group", "staff"),
                c.getString("tab-list.staff.name", "Staff"),
                c.getString("tab-list.staff.tag", "<aqua><bold>STAFF</bold></aqua> "),
                Math.max(0, c.getInt("tab-list.staff.order", 300)),
                c.getString("tab-list.membership.premium.permission", "sintascore.wallet.premium"),
                c.getString("tab-list.membership.premium.group", "premium"),
                c.getString("tab-list.membership.premium.name", "Premium"),
                c.getString("tab-list.membership.premium.tag", "<red><bold>PREM</bold></red> "),
                Math.max(0, c.getInt("tab-list.membership.premium.order", 200)),
                c.getString("tab-list.membership.regular.permission", "sintascore.wallet.regular"),
                c.getString("tab-list.membership.regular.group", "regular"),
                c.getString("tab-list.membership.regular.name", "Regular"),
                c.getString("tab-list.membership.regular.tag", "<yellow><bold>REG</bold></yellow> "),
                Math.max(0, c.getInt("tab-list.membership.regular.order", 100)),
                c.getString("tab-list.default-prefix", ""),
                c.getString("tab-list.default-rank-name", "Free"),
                parseGroupWeights(c.getConfigurationSection("tab-list.group-weights")),
                c.getString("tab-list.name-format", "<prefix><white><player></white>"),
                c.isList("tab-list.header")
                        ? List.copyOf(c.getStringList("tab-list.header"))
                        : DEFAULT_TAB_HEADER,
                c.isList("tab-list.footer")
                        ? List.copyOf(c.getStringList("tab-list.footer"))
                        : DEFAULT_TAB_FOOTER,

                c.getBoolean("carry.enabled", true),
                Math.max(1.0, Math.min(10.0, c.getDouble("carry.max-distance", 3.5))),
                c.getBoolean("carry.uncarry-on-combat-tag", true),
                Math.max(2.0, c.getDouble("carry.max-teleport-distance", 16.0)),

                c.getBoolean("shift-pickup.enabled", true),
                c.getBoolean("shift-pickup.show-hint", false),

                c.getBoolean("fraksi.enabled", true),
                Math.max(0, c.getInt("fraksi.min-bounty", 300)),
                Math.max(0, c.getInt("fraksi.create-cost-gold", 500)),
                Math.max(1, Math.min(21, c.getInt("fraksi.max-members", 10))),
                Math.max(2, c.getInt("fraksi.min-name-length", 3)),
                Math.max(3, Math.min(32, c.getInt("fraksi.max-name-length", 16))),
                Math.max(10, c.getInt("fraksi.invite-expire-seconds", 60)),
                Math.max(10, c.getInt("fraksi.name-prompt-seconds", 30)),
                parseSound(c.getString("fraksi.npc-open-sound", "minecraft:item.armor.equip_gold"),
                        Sound.ITEM_ARMOR_EQUIP_GOLD, "fraksi.npc-open-sound", log),
                (float) Math.max(0.0, c.getDouble("fraksi.npc-open-volume", 1.0)),
                (float) Math.max(0.1, Math.min(2.0, c.getDouble("fraksi.npc-open-pitch", 1.0))),
                parseSoundSetting(c, "fraksi.sounds.open", "minecraft:ui.button.click",
                        Sound.UI_BUTTON_CLICK, 0.7, 1.1, log),
                parseSoundSetting(c, "fraksi.sounds.click", "minecraft:ui.button.click",
                        Sound.UI_BUTTON_CLICK, 0.8, 1.0, log),
                parseSoundSetting(c, "fraksi.sounds.created", "minecraft:ui.toast.challenge_complete",
                        Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8, 1.1, log),
                parseSoundSetting(c, "fraksi.sounds.invite", "minecraft:entity.experience_orb.pickup",
                        Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8, 1.2, log),
                parseSoundSetting(c, "fraksi.sounds.join", "minecraft:entity.player.levelup",
                        Sound.ENTITY_PLAYER_LEVELUP, 0.8, 1.2, log),
                parseSoundSetting(c, "fraksi.sounds.kick", "minecraft:entity.villager.no",
                        Sound.ENTITY_VILLAGER_NO, 0.9, 0.9, log),
                parseSoundSetting(c, "fraksi.sounds.leave", "minecraft:block.wooden_door.close",
                        Sound.BLOCK_WOODEN_DOOR_CLOSE, 0.8, 1.0, log),
                parseSoundSetting(c, "fraksi.sounds.disband", "minecraft:entity.item.break",
                        Sound.ENTITY_ITEM_BREAK, 0.8, 0.9, log),
                parseSoundSetting(c, "fraksi.sounds.error", "minecraft:entity.villager.no",
                        Sound.ENTITY_VILLAGER_NO, 1.0, 1.0, log),
                c.getString("fraksi.npc-gui-title", "<gold><bold>Faction NPC</bold></gold>"),
                c.getString("fraksi.gui-title", "<gold><bold>Faction: <faction></bold></gold>"),
                c.getString("fraksi.invite-gui-title", "<gold><bold>Invite Member</bold></gold>"),

                c.getBoolean("report.enabled", true),
                Math.max(0, c.getInt("report.cooldown-seconds", 60)),
                Math.max(1, c.getInt("report.min-length", 3)),
                Math.max(10, Math.min(500, c.getInt("report.max-length", 250))),
                c.getBoolean("report.log-to-console", true),
                parseSoundSetting(c, "report.staff-sound", "minecraft:block.note_block.pling",
                        Sound.BLOCK_NOTE_BLOCK_PLING, 1.0, 1.4, log),
                parseSoundSetting(c, "report.submit-sound", "minecraft:entity.experience_orb.pickup",
                        Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8, 1.2, log),

                c.getBoolean("redeem-code.enabled", true),
                Math.max(10, c.getInt("redeem-code.prompt-seconds", 30)),
                c.getString("redeem-code.gui-title", "<gold><bold>Redeem Code</bold></gold>"),
                parseSoundSetting(c, "redeem-code.sounds.open", "minecraft:ui.button.click",
                        Sound.UI_BUTTON_CLICK, 0.7, 1.1, log),
                parseSoundSetting(c, "redeem-code.sounds.click", "minecraft:ui.button.click",
                        Sound.UI_BUTTON_CLICK, 0.8, 1.0, log),
                parseSoundSetting(c, "redeem-code.sounds.success", "minecraft:ui.toast.challenge_complete",
                        Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9, 1.1, log),
                parseSoundSetting(c, "redeem-code.sounds.error", "minecraft:entity.villager.no",
                        Sound.ENTITY_VILLAGER_NO, 1.0, 1.0, log),

                new TicketSettings(
                        c.getBoolean("tickets.enabled", true),
                        parseZoneId(c.getString("tickets.timezone", "Asia/Jakarta"), log),
                        Math.max(10, c.getInt("tickets.expire-check-interval-seconds", 60)),
                        c.getString("tickets.confirm-gui-title", "<gold><bold>Activate <rank> Rank</bold></gold>"),
                        parseItemMaterial(c.getString("tickets.regular.material", "MOJANG_BANNER_PATTERN"),
                                Material.MOJANG_BANNER_PATTERN, "tickets.regular.material", log),
                        c.getBoolean("tickets.regular.glow", true),
                        c.getString("tickets.regular.luckperms-group", "regular"),
                        c.getString("tickets.regular.display-name", "Regular"),
                        parseItemMaterial(c.getString("tickets.premium.material", "FLOWER_BANNER_PATTERN"),
                                Material.FLOWER_BANNER_PATTERN, "tickets.premium.material", log),
                        c.getBoolean("tickets.premium.glow", true),
                        c.getString("tickets.premium.luckperms-group", "premium"),
                        c.getString("tickets.premium.display-name", "Premium"),
                        parseSoundSetting(c, "tickets.sounds.open", "minecraft:ui.button.click",
                                Sound.UI_BUTTON_CLICK, 0.8, 1.1, log),
                        parseSoundSetting(c, "tickets.sounds.confirm", "minecraft:ui.toast.challenge_complete",
                                Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9, 1.1, log),
                        parseSoundSetting(c, "tickets.sounds.cancel", "minecraft:ui.button.click",
                                Sound.UI_BUTTON_CLICK, 0.7, 0.9, log),
                        parseSoundSetting(c, "tickets.sounds.error", "minecraft:entity.villager.no",
                                Sound.ENTITY_VILLAGER_NO, 1.0, 1.0, log)
                )
        );
    }

    private static Map<String, Integer> parseGroupWeights(ConfigurationSection section) {
        LinkedHashMap<String, Integer> result = new LinkedHashMap<>();
        if (section == null) {
            result.put("owner", 50);
            result.put("admin", 50);
            result.put("staff", 50);
            result.put("default", 0);
            return Collections.unmodifiableMap(result);
        }
        for (String key : section.getKeys(false)) {
            int weight = Math.max(0, section.getInt(key, 0));
            result.put(key.trim().toLowerCase(Locale.ROOT), weight);
        }
        return Collections.unmodifiableMap(result);
    }

    private static SoundSetting parseSoundSetting(FileConfiguration c, String path,
                                                  String defaultSound, Sound fallback,
                                                  double defaultVolume, double defaultPitch,
                                                  Logger log) {
        Sound sound = parseSound(c.getString(path + ".sound", defaultSound), fallback, path + ".sound", log);
        float volume = (float) Math.max(0.0, c.getDouble(path + ".volume", defaultVolume));
        float pitch = (float) Math.max(0.1, Math.min(2.0, c.getDouble(path + ".pitch", defaultPitch)));
        return new SoundSetting(sound, volume, pitch);
    }

    private static Sound parseSound(String raw, Sound fallback, String path, Logger log) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String trimmed = raw.trim();
        Registry<Sound> registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.SOUND_EVENT);
        String lower = trimmed.toLowerCase(Locale.ROOT);
        NamespacedKey key = NamespacedKey.fromString(lower);
        if (key != null) {
            Sound sound = registry.get(key);
            if (sound != null) {
                return sound;
            }
        }
        // Dukung juga penulisan nama konstanta seperti ENTITY_EXPERIENCE_ORB_PICKUP.
        String normalized = lower.replace('.', '_');
        NamespacedKey matchedKey = registry.keyStream()
                .filter(k -> k.getKey().replace('.', '_').equals(normalized))
                .findFirst()
                .orElse(null);
        if (matchedKey != null) {
            Sound sound = registry.get(matchedKey);
            if (sound != null) {
                return sound;
            }
        }
        log.warning("Unknown sound '" + raw + "' at " + path + " (using fallback).");
        return fallback;
    }

    private static int normalizeWalletSlots(int raw) {
        int clamped = Math.max(9, Math.min(54, raw));
        return ((clamped + 8) / 9) * 9;
    }

    private static int clampAmount(int amount) {
        return Math.max(1, Math.min(64, amount));
    }

    private static Material parseItemMaterial(String raw, Material fallback, String path, Logger log) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            Material mat = Material.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            if (!mat.isItem()) {
                log.warning("Material '" + raw + "' pada " + path + " bukan item (fallback ke " + fallback + ").");
                return fallback;
            }
            return mat;
        } catch (IllegalArgumentException ex) {
            log.warning("Material tidak dikenal '" + raw + "' pada " + path + " (fallback ke " + fallback + ").");
            return fallback;
        }
    }

    private static ZoneId parseZoneId(String raw, Logger log) {
        if (raw == null || raw.isBlank()) {
            return ZoneId.of("Asia/Jakarta");
        }
        try {
            return ZoneId.of(raw.trim());
        } catch (RuntimeException ex) {
            log.warning("Invalid timezone '" + raw + "' at tickets.timezone (fallback to Asia/Jakarta).");
            return ZoneId.of("Asia/Jakarta");
        }
    }

    private static WalletOverflowMode parseWalletOverflowMode(String raw, Logger log) {
        if (raw == null || raw.isBlank()) {
            return WalletOverflowMode.INVENTORY;
        }
        try {
            return WalletOverflowMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            log.warning("Unknown wallet.vault-economy.overflow-mode '" + raw + "' (fallback to INVENTORY).");
            return WalletOverflowMode.INVENTORY;
        }
    }

    private static PotionFilterMode parsePotionMode(String raw, Logger log) {
        if (raw == null) {
            return PotionFilterMode.WHITELIST;
        }
        try {
            return PotionFilterMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            log.warning("Nilai tidak dikenal '" + raw + "' pada restricted-items.potions.mode (fallback ke WHITELIST).");
            return PotionFilterMode.WHITELIST;
        }
    }

    private static Map<Material, Integer> parseInventoryMaxItems(ConfigurationSection section, Logger log) {
        EnumMap<Material, Integer> result = new EnumMap<>(Material.class);
        if (section == null) {
            result.put(Material.TOTEM_OF_UNDYING, 1);
            result.put(Material.COBWEB, 128);
            result.put(Material.GOLDEN_APPLE, 128);
            result.put(Material.EXPERIENCE_BOTTLE, 128);
            return Collections.unmodifiableMap(result);
        }
        for (String key : section.getKeys(false)) {
            Material material;
            try {
                material = Material.valueOf(key.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                log.warning("Material tidak dikenal '" + key + "' pada inventory-limits.max-items (dilewati).");
                continue;
            }
            int max = section.getInt(key, -1);
            if (max <= 0) {
                log.warning("Batas tidak valid (" + max + ") untuk '" + key + "' pada inventory-limits.max-items (dilewati).");
                continue;
            }
            result.put(material, max);
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map<Material, Double> parseOreChances(ConfigurationSection section, Logger log) {
        LinkedHashMap<Material, Double> result = new LinkedHashMap<>();
        if (section == null) {
            result.put(Material.GOLD_ORE, 1.5);
            result.put(Material.COAL_ORE, 3.0);
            result.put(Material.COPPER_ORE, 2.5);
            result.put(Material.IRON_ORE, 2.0);
            result.put(Material.REDSTONE_ORE, 1.0);
            result.put(Material.LAPIS_ORE, 1.0);
            result.put(Material.DIAMOND_ORE, 0.3);
            result.put(Material.EMERALD_ORE, 0.2);
            return Collections.unmodifiableMap(result);
        }
        for (String key : section.getKeys(false)) {
            Material material;
            try {
                material = Material.valueOf(key.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                log.warning("Material tidak dikenal '" + key + "' pada ore-generator.ores (dilewati).");
                continue;
            }
            if (!material.isBlock()) {
                log.warning("Material '" + key + "' pada ore-generator.ores bukan blok (dilewati).");
                continue;
            }
            double chance = section.getDouble(key, 0.0);
            if (chance <= 0.0) {
                log.warning("Peluang tidak valid (" + chance + ") untuk '" + key + "' pada ore-generator.ores (dilewati).");
                continue;
            }
            result.put(material, chance);
        }
        return Collections.unmodifiableMap(result);
    }

    private static <E extends Enum<E>> Set<E> parseEnums(List<String> raw, Class<E> type, String path, Logger log) {
        Function<String, E> parser = s -> Enum.valueOf(type, s.trim().toUpperCase(Locale.ROOT));
        EnumSet<E> result = EnumSet.noneOf(type);
        for (String entry : raw) {
            try {
                result.add(parser.apply(entry));
            } catch (IllegalArgumentException ex) {
                log.warning("Nilai tidak dikenal '" + entry + "' pada " + path + " (dilewati).");
            }
        }
        return Collections.unmodifiableSet(result);
    }
}
