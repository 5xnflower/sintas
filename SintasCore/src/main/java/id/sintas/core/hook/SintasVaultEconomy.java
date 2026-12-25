package id.sintas.core.hook;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import id.sintas.core.wallet.WalletManager;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * Provider Vault Economy yang terhubung langsung ke saldo Gold Ingot di /wallet (wallets.db).
 * Dipakai oleh EconomyShopGUI dan plugin ekonomi lain agar Gold = Balance.
 */
@SuppressWarnings("deprecation")
public final class SintasVaultEconomy implements Economy {

    private static final double EPS = 1e-9;

    private final SintasCore plugin;
    private final WalletManager walletManager;

    public SintasVaultEconomy(SintasCore plugin, WalletManager walletManager) {
        this.plugin = plugin;
        this.walletManager = walletManager;
    }

    @Override
    public boolean isEnabled() {
        Settings s = plugin.settings();
        return plugin.isEnabled() && s != null && s.walletEnabled() && s.walletVaultEconomyEnabled();
    }

    @Override
    public String getName() {
        return "SintasCore Wallet";
    }

    @Override
    public boolean hasBankSupport() {
        return false;
    }

    @Override
    public int fractionalDigits() {
        return 0;
    }

    @Override
    public String format(double amount) {
        long whole = Math.round(amount);
        Settings s = plugin.settings();
        String suffix = s != null ? s.walletVaultFormatSuffix() : " Gold";
        return whole + suffix;
    }

    @Override
    public String currencyNamePlural() {
        Settings s = plugin.settings();
        return s != null ? s.walletVaultCurrencyPlural() : "Gold Ingots";
    }

    @Override
    public String currencyNameSingular() {
        Settings s = plugin.settings();
        return s != null ? s.walletVaultCurrencySingular() : "Gold Ingot";
    }

    // ------------------------------------------------------------------ Account checks

    @Override
    @SuppressWarnings("deprecation")
    public boolean hasAccount(String playerName) {
        return resolvePlayer(playerName) != null;
    }

    @Override
    public boolean hasAccount(OfflinePlayer player) {
        return player != null && player.getUniqueId() != null;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean hasAccount(String playerName, String worldName) {
        return hasAccount(playerName);
    }

    @Override
    public boolean hasAccount(OfflinePlayer player, String worldName) {
        return hasAccount(player);
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean createPlayerAccount(String playerName) {
        return hasAccount(playerName);
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player) {
        return hasAccount(player);
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean createPlayerAccount(String playerName, String worldName) {
        return hasAccount(playerName);
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
        return hasAccount(player);
    }

    // ------------------------------------------------------------------ Balance / Has

    @Override
    @SuppressWarnings("deprecation")
    public double getBalance(String playerName) {
        return getBalance(resolvePlayer(playerName));
    }

    @Override
    public double getBalance(OfflinePlayer player) {
        if (player == null || player.getUniqueId() == null) {
            return 0.0;
        }
        return walletManager.getBalance(player.getUniqueId());
    }

    @Override
    @SuppressWarnings("deprecation")
    public double getBalance(String playerName, String world) {
        return getBalance(playerName);
    }

    @Override
    public double getBalance(OfflinePlayer player, String world) {
        return getBalance(player);
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean has(String playerName, double amount) {
        return has(resolvePlayer(playerName), amount);
    }

    @Override
    public boolean has(OfflinePlayer player, double amount) {
        if (player == null || player.getUniqueId() == null || !isFiniteNonNegative(amount)) {
            return false;
        }
        int required = (int) Math.ceil(amount - EPS);
        return walletManager.getBalance(player.getUniqueId()) >= required;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean has(String playerName, String worldName, double amount) {
        return has(playerName, amount);
    }

    @Override
    public boolean has(OfflinePlayer player, String worldName, double amount) {
        return has(player, amount);
    }

    // ------------------------------------------------------------------ Withdraw / Deposit

    @Override
    @SuppressWarnings("deprecation")
    public EconomyResponse withdrawPlayer(String playerName, double amount) {
        return withdrawPlayer(resolvePlayer(playerName), amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        if (!isFiniteNonNegative(amount)) {
            return new EconomyResponse(0.0, getBalance(player),
                    EconomyResponse.ResponseType.FAILURE, "Invalid amount.");
        }
        // Gunakan ceil agar harga pecahan tidak pernah bisa dibayar lebih murah.
        int whole = (int) Math.ceil(amount - EPS);
        WalletManager.TransactionResult res = walletManager.vaultWithdraw(player, whole);
        return new EconomyResponse(
                res.appliedAmount(),
                res.newBalance(),
                res.success() ? EconomyResponse.ResponseType.SUCCESS : EconomyResponse.ResponseType.FAILURE,
                res.errorMessage()
        );
    }

    @Override
    @SuppressWarnings("deprecation")
    public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount) {
        return withdrawPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount) {
        return withdrawPlayer(player, amount);
    }

    @Override
    @SuppressWarnings("deprecation")
    public EconomyResponse depositPlayer(String playerName, double amount) {
        return depositPlayer(resolvePlayer(playerName), amount);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        if (!isFiniteNonNegative(amount)) {
            return new EconomyResponse(0.0, getBalance(player),
                    EconomyResponse.ResponseType.FAILURE, "Invalid amount.");
        }
        // Gunakan floor agar pecahan tidak pernah menciptakan Gold baru.
        int whole = (int) Math.floor(amount + EPS);
        WalletManager.TransactionResult res = walletManager.vaultDeposit(player, whole);
        return new EconomyResponse(
                res.appliedAmount(),
                res.newBalance(),
                res.success() ? EconomyResponse.ResponseType.SUCCESS : EconomyResponse.ResponseType.FAILURE,
                res.errorMessage()
        );
    }

    @Override
    @SuppressWarnings("deprecation")
    public EconomyResponse depositPlayer(String playerName, String worldName, double amount) {
        return depositPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount) {
        return depositPlayer(player, amount);
    }

    // ------------------------------------------------------------------ Banks (unsupported)

    private static EconomyResponse unsupported() {
        return new EconomyResponse(0.0, 0.0, EconomyResponse.ResponseType.NOT_IMPLEMENTED,
                "Banks are not supported.");
    }

    @Override
    public EconomyResponse createBank(String name, String player) {
        return unsupported();
    }

    @Override
    public EconomyResponse createBank(String name, OfflinePlayer player) {
        return unsupported();
    }

    @Override
    public EconomyResponse deleteBank(String name) {
        return unsupported();
    }

    @Override
    public EconomyResponse bankBalance(String name) {
        return unsupported();
    }

    @Override
    public EconomyResponse bankHas(String name, double amount) {
        return unsupported();
    }

    @Override
    public EconomyResponse bankWithdraw(String name, double amount) {
        return unsupported();
    }

    @Override
    public EconomyResponse bankDeposit(String name, double amount) {
        return unsupported();
    }

    @Override
    public EconomyResponse isBankOwner(String name, String playerName) {
        return unsupported();
    }

    @Override
    public EconomyResponse isBankOwner(String name, OfflinePlayer player) {
        return unsupported();
    }

    @Override
    public EconomyResponse isBankMember(String name, String playerName) {
        return unsupported();
    }

    @Override
    public EconomyResponse isBankMember(String name, OfflinePlayer player) {
        return unsupported();
    }

    @Override
    public List<String> getBanks() {
        return List.of();
    }

    // ------------------------------------------------------------------ Helpers

    private static boolean isFiniteNonNegative(double amount) {
        return Double.isFinite(amount) && amount >= 0.0;
    }

    @SuppressWarnings("deprecation")
    private static OfflinePlayer resolvePlayer(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        Player exact = Bukkit.getPlayerExact(name);
        if (exact != null) {
            return exact;
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        if (cached != null) {
            return cached;
        }
        return Bukkit.getOfflinePlayer(name);
    }
}
