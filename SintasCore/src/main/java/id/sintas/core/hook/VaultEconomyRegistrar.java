package id.sintas.core.hook;

import id.sintas.core.SintasCore;
import id.sintas.core.wallet.WalletManager;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.plugin.ServicePriority;

/**
 * Helper terpisah agar SintasCore tetap aman dimuat walaupun plugin Vault tidak terpasang.
 */
@SuppressWarnings("deprecation")
public final class VaultEconomyRegistrar {

    private VaultEconomyRegistrar() {
    }

    public static Object register(SintasCore plugin, WalletManager walletManager) {
        SintasVaultEconomy provider = new SintasVaultEconomy(plugin, walletManager);
        Bukkit.getServicesManager().register(Economy.class, provider, plugin, ServicePriority.Highest);
        plugin.getLogger().info("Hook Vault Economy aktif: Gold /wallet = Balance (priority: Highest).");
        return provider;
    }

    public static void unregister(SintasCore plugin, Object provider) {
        if (provider instanceof Economy economy) {
            Bukkit.getServicesManager().unregister(Economy.class, economy);
        }
    }
}
