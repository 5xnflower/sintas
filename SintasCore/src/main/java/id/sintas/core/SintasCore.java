package id.sintas.core;

import id.sintas.core.bounty.BountyCombatListener;
import id.sintas.core.bounty.BountyManager;
import id.sintas.core.bounty.BountyStorage;
import id.sintas.core.command.BountyCommand;
import id.sintas.core.command.CarryCommand;
import id.sintas.core.command.DiscordCommand;
import id.sintas.core.command.ExtraEcCommand;
import id.sintas.core.command.FraksiCommand;
import id.sintas.core.command.PvpCommand;
import id.sintas.core.command.RedeemCommand;
import id.sintas.core.command.ReportCommand;
import id.sintas.core.command.RulesCommand;
import id.sintas.core.command.ScoreboardCommand;
import id.sintas.core.command.SintasCoreCommand;
import id.sintas.core.command.SkillCommand;
import id.sintas.core.command.WalletCommand;
import id.sintas.core.config.GuiConfig;
import id.sintas.core.config.Messages;
import id.sintas.core.config.Settings;
import id.sintas.core.display.DisplayManager;
import id.sintas.core.feature.CarryManager;
import id.sintas.core.feature.CasualSkillListener;
import id.sintas.core.feature.CustomRecipeManager;
import id.sintas.core.feature.DisabledMobListener;
import id.sintas.core.feature.EnchantLimitListener;
import id.sintas.core.feature.ExplosivePvpListener;
import id.sintas.core.feature.FastProcessListener;
import id.sintas.core.feature.GoldStorageListener;
import id.sintas.core.feature.InventoryLimitListener;
import id.sintas.core.feature.ItemPotionListener;
import id.sintas.core.feature.OreGeneratorListener;
import id.sintas.core.feature.RecipeBlocker;
import id.sintas.core.feature.ShiftPickupListener;
import id.sintas.core.feature.TotemDropListener;
import id.sintas.core.fraksi.FactionConfig;
import id.sintas.core.fraksi.FraksiManager;
import id.sintas.core.fraksi.FraksiStorage;
import id.sintas.core.hook.SintasPlaceholderExpansion;
import id.sintas.core.hook.VaultEconomyRegistrar;
import id.sintas.core.info.InfoConfig;
import id.sintas.core.info.InfoMenuManager;
import id.sintas.core.kit.KitConfig;
import id.sintas.core.kit.KitManager;
import id.sintas.core.kit.KitStorage;
import id.sintas.core.perk.ExtraEnderchestManager;
import id.sintas.core.perk.ExtraEnderchestStorage;
import id.sintas.core.perk.PerkConfig;
import id.sintas.core.perk.PerkResolver;
import id.sintas.core.redeem.CodeStorage;
import id.sintas.core.redeem.RedeemCodeManager;
import id.sintas.core.report.ReportManager;
import id.sintas.core.report.ReportStorage;
import id.sintas.core.skill.SkillConfig;
import id.sintas.core.skill.SkillManager;
import id.sintas.core.ticket.TicketManager;
import id.sintas.core.ticket.TicketStorage;
import id.sintas.core.wallet.WalletManager;
import id.sintas.core.wallet.WalletStorage;
import id.sintas.core.waystone.WaystoneConfig;
import id.sintas.core.waystone.WaystoneManager;
import id.sintas.core.waystone.WaystoneStorage;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public final class SintasCore extends JavaPlugin {

    private Settings settings;
    private Messages messages;
    private GuiConfig guiConfig;
    private FactionConfig factionConfig;
    private WaystoneConfig waystoneConfig;
    private PerkConfig perkConfig;
    private KitConfig kitConfig;
    private InfoConfig infoConfig;
    private SkillConfig skillConfig;
    private PerkResolver perkResolver;
    private RecipeBlocker recipeBlocker;
    private CustomRecipeManager customRecipeManager;
    private EnchantLimitListener enchantLimitListener;
    private InventoryLimitListener inventoryLimitListener;
    private WalletStorage walletStorage;
    private WalletManager walletManager;
    private BountyStorage bountyStorage;
    private BountyManager bountyManager;
    private CarryManager carryManager;
    private FraksiManager fraksiManager;
    private ReportManager reportManager;
    private RedeemCodeManager redeemCodeManager;
    private TicketManager ticketManager;
    private WaystoneManager waystoneManager;
    private ExtraEnderchestManager extraEnderchestManager;
    private KitManager kitManager;
    private InfoMenuManager infoMenuManager;
    private SkillManager skillManager;
    private DisplayManager displayManager;
    private Object vaultEconomyProvider;

    @Override
    public void onEnable() {
        try {
            saveDefaultConfig();
        } catch (RuntimeException ex) {
            getLogger().severe("Failed to save default config.yml: " + ex.getMessage());
        }

        String startupError = loadSettingsSafe(true);
        if (startupError != null) {
            getLogger().severe("config.yml error on startup (" + startupError
                    + "). Using bundled defaults so /sc and /sc reload stay active.");
        }

        recipeBlocker = new RecipeBlocker(this);
        customRecipeManager = new CustomRecipeManager(this);
        enchantLimitListener = new EnchantLimitListener(this);
        inventoryLimitListener = new InventoryLimitListener(this);
        perkResolver = new PerkResolver(this);

        walletStorage = new WalletStorage(this);
        runSafe("walletStorage.init", walletStorage::init);
        walletManager = new WalletManager(this, walletStorage);

        bountyStorage = new BountyStorage(this);
        runSafe("bountyStorage.init", bountyStorage::init);
        bountyManager = new BountyManager(this, bountyStorage);

        CasualSkillListener casualSkillListener = new CasualSkillListener(this, bountyManager);
        skillManager = new SkillManager(this, bountyManager, casualSkillListener);
        bountyManager.setSkillInvalidationCallback(player -> {
            casualSkillListener.cancelSkills(player);
            skillManager.cancelCasualSkills(player);
        });
        bountyManager.setBountyTransitionCallback((player, change) ->
                skillManager.onBountyChanged(player, change[0], change[1]));

        carryManager = new CarryManager(this, casualSkillListener);

        WaystoneStorage waystoneStorage = new WaystoneStorage(this);
        waystoneManager = new WaystoneManager(this, waystoneStorage, casualSkillListener);
        runSafe("waystoneManager.init", waystoneManager::init);

        ExtraEnderchestStorage extraEcStorage = new ExtraEnderchestStorage(this);
        extraEnderchestManager = new ExtraEnderchestManager(this, extraEcStorage, perkResolver, casualSkillListener);
        runSafe("extraEnderchestManager.init", extraEnderchestManager::init);

        KitStorage kitStorage = new KitStorage(this);
        kitManager = new KitManager(this, kitStorage, casualSkillListener);
        runSafe("kitManager.init", kitManager::init);

        infoMenuManager = new InfoMenuManager(this);

        casualSkillListener.setCombatTagCallback(player -> {
            carryManager.uncarryIfCombatTagged(player);
            waystoneManager.cancelIfCombatTagged(player);
            skillManager.cancelCasualSkills(player);
        });

        FraksiStorage fraksiStorage = new FraksiStorage(this);
        fraksiManager = new FraksiManager(this, fraksiStorage, bountyManager);
        runSafe("fraksiManager.init", fraksiManager::init);

        ReportStorage reportStorage = new ReportStorage(this);
        reportManager = new ReportManager(this, reportStorage);
        runSafe("reportManager.init", reportManager::init);

        CodeStorage codeStorage = new CodeStorage(this);
        redeemCodeManager = new RedeemCodeManager(this, codeStorage);
        runSafe("redeemCodeManager.init", redeemCodeManager::init);

        TicketStorage ticketStorage = new TicketStorage(this);
        ticketManager = new TicketManager(this, ticketStorage);
        runSafe("ticketManager.init", ticketManager::init);

        displayManager = new DisplayManager(this, bountyManager, walletManager, fraksiManager);
        bountyManager.setDisplayRefreshCallback(displayManager::refreshPlayer);
        walletManager.setDisplayRefreshCallback(displayManager::refreshPlayer);
        fraksiManager.setDisplayRefreshCallback(displayManager::refreshPlayer);
        fraksiManager.setDisplayRefreshAllCallback(displayManager::refreshAllDisplays);
        ticketManager.setDisplayRefreshCallback(displayManager::refreshPlayer);

        // Register commands FIRST so /sc and /sc reload remain available even if a later step fails.
        registerCommands();

        var pm = getServer().getPluginManager();
        pm.registerEvents(new DisabledMobListener(this), this);
        pm.registerEvents(recipeBlocker, this);
        pm.registerEvents(customRecipeManager, this);
        pm.registerEvents(new ExplosivePvpListener(this), this);
        pm.registerEvents(new TotemDropListener(this), this);
        pm.registerEvents(enchantLimitListener, this);
        pm.registerEvents(new ItemPotionListener(this), this);
        pm.registerEvents(new ShiftPickupListener(this), this);
        pm.registerEvents(inventoryLimitListener, this);
        pm.registerEvents(new FastProcessListener(this), this);
        pm.registerEvents(walletManager, this);
        pm.registerEvents(new GoldStorageListener(this), this);
        pm.registerEvents(new OreGeneratorListener(this), this);
        pm.registerEvents(bountyManager, this);
        pm.registerEvents(new BountyCombatListener(this, bountyManager, fraksiManager), this);
        pm.registerEvents(casualSkillListener, this);
        pm.registerEvents(skillManager, this);
        pm.registerEvents(carryManager, this);
        pm.registerEvents(fraksiManager, this);
        pm.registerEvents(reportManager, this);
        pm.registerEvents(redeemCodeManager, this);
        pm.registerEvents(ticketManager, this);
        pm.registerEvents(waystoneManager, this);
        pm.registerEvents(extraEnderchestManager, this);
        pm.registerEvents(kitManager, this);
        pm.registerEvents(infoMenuManager, this);
        pm.registerEvents(displayManager, this);

        runSafe("recipeBlocker.apply", recipeBlocker::apply);
        runSafe("customRecipeManager.apply", customRecipeManager::apply);
        runSafe("ticketManager.start", ticketManager::start);
        runSafe("waystoneManager.start", waystoneManager::start);
        runSafe("displayManager.start", displayManager::start);

        if (pm.isPluginEnabled("Vault") && settings.walletVaultEconomyEnabled()) {
            runSafe("VaultEconomy.register", () ->
                    vaultEconomyProvider = VaultEconomyRegistrar.register(this, walletManager));
        }

        if (pm.isPluginEnabled("PlaceholderAPI")) {
            runSafe("PlaceholderAPI.register", () -> {
                new SintasPlaceholderExpansion(this, bountyManager, walletManager, fraksiManager).register();
                getLogger().info("Hook PlaceholderAPI aktif (identifier: sintascore).");
            });
        }

        getLogger().info("SintasCore aktif (tahap 1-9).");
    }

    private void registerCommands() {
        PluginCommand adminCmd = getCommand("sintascore");
        if (adminCmd != null) {
            SintasCoreCommand executor = new SintasCoreCommand(
                    this, bountyManager, fraksiManager, reportManager, redeemCodeManager,
                    ticketManager, waystoneManager, kitManager);
            adminCmd.setExecutor(executor);
            adminCmd.setTabCompleter(executor);
            claimCommandAlias("sc", adminCmd);
        } else {
            getLogger().severe("Command 'sintascore' is missing from plugin.yml!");
        }

        PluginCommand walletCmd = getCommand("wallet");
        if (walletCmd != null) {
            walletCmd.setExecutor(new WalletCommand(this, walletManager));
        }

        PluginCommand bountyCmd = getCommand("bounty");
        if (bountyCmd != null) {
            BountyCommand executor = new BountyCommand(this, bountyManager);
            bountyCmd.setExecutor(executor);
            bountyCmd.setTabCompleter(executor);
        }

        PluginCommand pvpCmd = getCommand("pvp");
        if (pvpCmd != null) {
            PvpCommand executor = new PvpCommand(this, bountyManager);
            pvpCmd.setExecutor(executor);
            pvpCmd.setTabCompleter(executor);
        }

        PluginCommand scoreboardCmd = getCommand("scoreboard");
        if (scoreboardCmd != null) {
            ScoreboardCommand executor = new ScoreboardCommand(this, displayManager);
            scoreboardCmd.setExecutor(executor);
            scoreboardCmd.setTabCompleter(executor);
        }

        PluginCommand carryCmd = getCommand("carry");
        if (carryCmd != null) {
            carryCmd.setExecutor(new CarryCommand(this, carryManager));
        }

        PluginCommand fraksiCmd = getCommand("fraksi");
        if (fraksiCmd != null) {
            FraksiCommand executor = new FraksiCommand(this, fraksiManager);
            fraksiCmd.setExecutor(executor);
            fraksiCmd.setTabCompleter(executor);
        }

        PluginCommand reportCmd = getCommand("report");
        if (reportCmd != null) {
            reportCmd.setExecutor(new ReportCommand(this, reportManager));
        }

        PluginCommand redeemCmd = getCommand("redeem");
        if (redeemCmd != null) {
            redeemCmd.setExecutor(new RedeemCommand(this, redeemCodeManager));
        }

        PluginCommand extraEcCmd = getCommand("extraec");
        if (extraEcCmd != null) {
            extraEcCmd.setExecutor(new ExtraEcCommand(this, extraEnderchestManager));
        }

        PluginCommand rulesCmd = getCommand("rules");
        if (rulesCmd != null) {
            rulesCmd.setExecutor(new RulesCommand(this, infoMenuManager));
        }

        PluginCommand discordCmd = getCommand("discord");
        if (discordCmd != null) {
            discordCmd.setExecutor(new DiscordCommand(this, infoMenuManager));
        }

        PluginCommand skillCmd = getCommand("skill");
        if (skillCmd != null) {
            skillCmd.setExecutor(new SkillCommand(this, skillManager));
        }
    }

    /**
     * Klaim ulang alias /sc di CommandMap agar tidak tertutup plugin lain
     * (misalnya GriefPrevention yang juga mendaftarkan alias [sc, subdivideclaim]).
     */
    private void claimCommandAlias(String alias, PluginCommand target) {
        try {
            Map<String, Command> known = Bukkit.getCommandMap().getKnownCommands();
            Command previous = known.get(alias);
            if (previous != null && previous != target) {
                getLogger().info("Overriding alias '/" + alias + "' from '"
                        + previous.getName() + "' to SintasCore.");
            }
            known.put(alias, target);
            known.put(getName().toLowerCase() + ":" + alias, target);
        } catch (RuntimeException ex) {
            getLogger().warning("Could not claim alias '/" + alias + "': " + ex.getMessage());
        }
    }

    @Override
    public void onDisable() {
        if (vaultEconomyProvider != null) {
            runSafe("VaultEconomy.unregister", () -> VaultEconomyRegistrar.unregister(this, vaultEconomyProvider));
            vaultEconomyProvider = null;
        }
        if (carryManager != null) {
            carryManager.shutdown();
        }
        if (displayManager != null) {
            displayManager.shutdown();
        }
        if (redeemCodeManager != null) {
            redeemCodeManager.shutdown();
        }
        if (ticketManager != null) {
            ticketManager.shutdown();
        }
        if (waystoneManager != null) {
            waystoneManager.shutdown();
        }
        if (extraEnderchestManager != null) {
            extraEnderchestManager.shutdown();
        }
        if (kitManager != null) {
            kitManager.shutdown();
        }
        if (infoMenuManager != null) {
            infoMenuManager.shutdown();
        }
        if (skillManager != null) {
            skillManager.shutdown();
        }
        if (reportManager != null) {
            reportManager.shutdown();
        }
        if (fraksiManager != null) {
            fraksiManager.shutdown();
        }
        if (walletManager != null) {
            walletManager.shutdown();
        }
        if (bountyManager != null) {
            bountyManager.shutdown();
        }
        getLogger().info("SintasCore dimatikan.");
    }

    /**
     * Membaca ulang config.yml, GuiConfig, dan seluruh manager/listener yang mendukung reload.
     * Mengembalikan {@code null} jika sukses, atau pesan error singkat jika config gagal diparse.
     */
    public String reload() {
        String error = loadSettingsSafe(false);
        if (error != null) {
            getLogger().severe("Failed to reload config.yml (" + error + "). Keeping previous settings.");
            return error;
        }

        if (recipeBlocker != null) {
            runSafe("recipeBlocker.apply", recipeBlocker::apply);
        }
        if (customRecipeManager != null) {
            runSafe("customRecipeManager.apply", customRecipeManager::apply);
        }
        if (enchantLimitListener != null) {
            runSafe("enchantLimitListener.sanitizeAllOnline", enchantLimitListener::sanitizeAllOnline);
        }
        if (inventoryLimitListener != null) {
            runSafe("inventoryLimitListener.enforceAllOnline", inventoryLimitListener::enforceAllOnline);
        }
        if (bountyManager != null) {
            runSafe("bountyManager.invalidateTopCache", bountyManager::invalidateTopCache);
        }
        if (redeemCodeManager != null) {
            runSafe("redeemCodeManager.syncConfigCodes", redeemCodeManager::syncConfigCodes);
        }
        if (ticketManager != null) {
            runSafe("ticketManager.reload", ticketManager::reload);
        }
        if (waystoneManager != null) {
            runSafe("waystoneManager.reload", waystoneManager::reload);
        }
        if (displayManager != null) {
            runSafe("displayManager.reload", displayManager::reload);
        }
        return null;
    }

    private String loadSettingsSafe(boolean initial) {
        FileConfiguration validated;
        try {
            validated = loadValidatedConfig();
        } catch (IOException | InvalidConfigurationException | RuntimeException ex) {
            String msg = summarizeError(ex);
            getLogger().severe("YAML error in config.yml: " + msg);
            if (initial) {
                FileConfiguration defaults = loadBundledDefaults();
                this.settings = Settings.load(defaults, getLogger());
                this.messages = new Messages(defaults);
                this.guiConfig = new GuiConfig(defaults);
                this.factionConfig = new FactionConfig(loadBundledResource("factions.yml"), getLogger());
                this.waystoneConfig = new WaystoneConfig(loadBundledResource("waystones.yml"), getLogger());
                this.perkConfig = new PerkConfig(loadBundledResource("perks.yml"), getLogger());
                this.kitConfig = new KitConfig(loadBundledResource("kits.yml"), getLogger());
                this.infoConfig = new InfoConfig(loadBundledResource("info.yml"), getLogger());
                this.skillConfig = new SkillConfig(loadBundledResource("skills.yml"), getLogger());
            }
            return msg;
        }

        try {
            Settings candidateSettings = Settings.load(validated, getLogger());
            Messages candidateMessages = new Messages(validated);
            GuiConfig candidateGui = new GuiConfig(validated);
            FactionConfig candidateFactions = loadFactionConfigSafe(initial);
            WaystoneConfig candidateWaystones = loadWaystoneConfigSafe(initial);
            PerkConfig candidatePerks = loadPerkConfigSafe(initial);
            KitConfig candidateKits = loadKitConfigSafe(initial);
            InfoConfig candidateInfo = loadInfoConfigSafe(initial);
            SkillConfig candidateSkills = loadSkillConfigSafe(initial);
            // Apply only after every parser succeeds so active settings stay consistent.
            reloadConfig();
            this.settings = candidateSettings;
            this.messages = candidateMessages;
            this.guiConfig = candidateGui;
            if (candidateFactions != null) {
                this.factionConfig = candidateFactions;
            }
            if (candidateWaystones != null) {
                this.waystoneConfig = candidateWaystones;
            }
            if (candidatePerks != null) {
                this.perkConfig = candidatePerks;
            }
            if (candidateKits != null) {
                this.kitConfig = candidateKits;
            }
            if (candidateInfo != null) {
                this.infoConfig = candidateInfo;
            }
            if (candidateSkills != null) {
                this.skillConfig = candidateSkills;
            }
            return null;
        } catch (RuntimeException ex) {
            String msg = summarizeError(ex);
            getLogger().severe("Error parsing config.yml settings: " + msg);
            if (initial) {
                FileConfiguration defaults = loadBundledDefaults();
                this.settings = Settings.load(defaults, getLogger());
                this.messages = new Messages(defaults);
                this.guiConfig = new GuiConfig(defaults);
                this.factionConfig = new FactionConfig(loadBundledResource("factions.yml"), getLogger());
                this.waystoneConfig = new WaystoneConfig(loadBundledResource("waystones.yml"), getLogger());
                this.perkConfig = new PerkConfig(loadBundledResource("perks.yml"), getLogger());
                this.kitConfig = new KitConfig(loadBundledResource("kits.yml"), getLogger());
                this.infoConfig = new InfoConfig(loadBundledResource("info.yml"), getLogger());
                this.skillConfig = new SkillConfig(loadBundledResource("skills.yml"), getLogger());
            }
            return msg;
        }
    }

    private FactionConfig loadFactionConfigSafe(boolean initial) {
        File file = new File(getDataFolder(), "factions.yml");
        if (!file.exists()) {
            try {
                saveResource("factions.yml", false);
            } catch (IllegalArgumentException ex) {
                getLogger().warning("Bundled factions.yml not found: " + ex.getMessage());
            }
        }
        try {
            YamlConfiguration loaded = new YamlConfiguration();
            if (file.exists()) {
                loaded.load(file);
            }
            loaded.setDefaults(loadBundledResource("factions.yml"));
            return new FactionConfig(loaded, getLogger());
        } catch (IOException | InvalidConfigurationException | RuntimeException ex) {
            getLogger().severe("YAML error in factions.yml: " + summarizeError(ex));
            if (initial) {
                return new FactionConfig(loadBundledResource("factions.yml"), getLogger());
            }
            return null;
        }
    }

    private WaystoneConfig loadWaystoneConfigSafe(boolean initial) {
        File file = new File(getDataFolder(), "waystones.yml");
        if (!file.exists()) {
            try {
                saveResource("waystones.yml", false);
            } catch (IllegalArgumentException ex) {
                getLogger().warning("Bundled waystones.yml not found: " + ex.getMessage());
            }
        }
        try {
            YamlConfiguration loaded = new YamlConfiguration();
            if (file.exists()) {
                loaded.load(file);
            }
            loaded.setDefaults(loadBundledResource("waystones.yml"));
            return new WaystoneConfig(loaded, getLogger());
        } catch (IOException | InvalidConfigurationException | RuntimeException ex) {
            getLogger().severe("YAML error in waystones.yml: " + summarizeError(ex));
            if (initial) {
                return new WaystoneConfig(loadBundledResource("waystones.yml"), getLogger());
            }
            return null;
        }
    }

    private PerkConfig loadPerkConfigSafe(boolean initial) {
        File file = new File(getDataFolder(), "perks.yml");
        if (!file.exists()) {
            try {
                saveResource("perks.yml", false);
            } catch (IllegalArgumentException ex) {
                getLogger().warning("Bundled perks.yml not found: " + ex.getMessage());
            }
        }
        try {
            YamlConfiguration loaded = new YamlConfiguration();
            if (file.exists()) {
                loaded.load(file);
            }
            loaded.setDefaults(loadBundledResource("perks.yml"));
            return new PerkConfig(loaded, getLogger());
        } catch (IOException | InvalidConfigurationException | RuntimeException ex) {
            getLogger().severe("YAML error in perks.yml: " + summarizeError(ex));
            if (initial) {
                return new PerkConfig(loadBundledResource("perks.yml"), getLogger());
            }
            return null;
        }
    }

    private KitConfig loadKitConfigSafe(boolean initial) {
        File file = new File(getDataFolder(), "kits.yml");
        if (!file.exists()) {
            try {
                saveResource("kits.yml", false);
            } catch (IllegalArgumentException ex) {
                getLogger().warning("Bundled kits.yml not found: " + ex.getMessage());
            }
        }
        try {
            YamlConfiguration loaded = new YamlConfiguration();
            if (file.exists()) {
                loaded.load(file);
            }
            loaded.setDefaults(loadBundledResource("kits.yml"));
            return new KitConfig(loaded, getLogger());
        } catch (IOException | InvalidConfigurationException | RuntimeException ex) {
            getLogger().severe("YAML error in kits.yml: " + summarizeError(ex));
            if (initial) {
                return new KitConfig(loadBundledResource("kits.yml"), getLogger());
            }
            return null;
        }
    }

    private InfoConfig loadInfoConfigSafe(boolean initial) {
        File file = new File(getDataFolder(), "info.yml");
        if (!file.exists()) {
            try {
                saveResource("info.yml", false);
            } catch (IllegalArgumentException ex) {
                getLogger().warning("Bundled info.yml not found: " + ex.getMessage());
            }
        }
        try {
            YamlConfiguration loaded = new YamlConfiguration();
            if (file.exists()) {
                loaded.load(file);
            }
            loaded.setDefaults(loadBundledResource("info.yml"));
            return new InfoConfig(loaded, getLogger());
        } catch (IOException | InvalidConfigurationException | RuntimeException ex) {
            getLogger().severe("YAML error in info.yml: " + summarizeError(ex));
            if (initial) {
                return new InfoConfig(loadBundledResource("info.yml"), getLogger());
            }
            return null;
        }
    }

    private SkillConfig loadSkillConfigSafe(boolean initial) {
        File file = new File(getDataFolder(), "skills.yml");
        if (!file.exists()) {
            try {
                saveResource("skills.yml", false);
            } catch (IllegalArgumentException ex) {
                getLogger().warning("Bundled skills.yml not found: " + ex.getMessage());
            }
        }
        try {
            YamlConfiguration loaded = new YamlConfiguration();
            if (file.exists()) {
                loaded.load(file);
            }
            loaded.setDefaults(loadBundledResource("skills.yml"));
            return new SkillConfig(loaded, getLogger());
        } catch (IOException | InvalidConfigurationException | RuntimeException ex) {
            getLogger().severe("YAML error in skills.yml: " + summarizeError(ex));
            if (initial) {
                return new SkillConfig(loadBundledResource("skills.yml"), getLogger());
            }
            return null;
        }
    }

    private FileConfiguration loadValidatedConfig() throws IOException, InvalidConfigurationException {
        File file = new File(getDataFolder(), "config.yml");
        if (!file.exists()) {
            saveDefaultConfig();
        }
        YamlConfiguration loaded = new YamlConfiguration();
        loaded.load(file);
        loaded.setDefaults(loadBundledDefaults());
        return loaded;
    }

    private FileConfiguration loadBundledDefaults() {
        return loadBundledResource("config.yml");
    }

    private FileConfiguration loadBundledResource(String resourceName) {
        YamlConfiguration defaults = new YamlConfiguration();
        try (InputStream stream = getResource(resourceName)) {
            if (stream != null) {
                try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    defaults.load(reader);
                }
            }
        } catch (IOException | InvalidConfigurationException ex) {
            getLogger().severe("Failed to load bundled " + resourceName + ": " + ex.getMessage());
        }
        return defaults;
    }

    private void runSafe(String label, Runnable task) {
        try {
            task.run();
        } catch (RuntimeException ex) {
            getLogger().severe("Error during " + label + ": " + ex.getMessage());
        }
    }

    private static String summarizeError(Throwable ex) {
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        int nl = msg.indexOf('\n');
        return (nl >= 0 ? msg.substring(0, nl) : msg).trim();
    }

    public Settings settings() {
        return settings;
    }

    public Messages messages() {
        return messages;
    }

    public GuiConfig guiConfig() {
        return guiConfig;
    }

    public FactionConfig factionConfig() {
        return factionConfig;
    }

    public WaystoneConfig waystoneConfig() {
        return waystoneConfig;
    }

    public PerkConfig perkConfig() {
        return perkConfig;
    }

    public KitConfig kitConfig() {
        return kitConfig;
    }

    public InfoConfig infoConfig() {
        return infoConfig;
    }

    public SkillConfig skillConfig() {
        return skillConfig;
    }

    public SkillManager skillManager() {
        return skillManager;
    }

    public PerkResolver perkResolver() {
        return perkResolver;
    }
}
