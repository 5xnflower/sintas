package id.sintas.core.command;

import id.sintas.core.SintasCore;
import id.sintas.core.wallet.WalletManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class WalletCommand implements CommandExecutor {

    private final SintasCore plugin;
    private final WalletManager walletManager;

    public WalletCommand(SintasCore plugin, WalletManager walletManager) {
        this.plugin = plugin;
        this.walletManager = walletManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        if (!player.hasPermission("sintascore.wallet")) {
            plugin.messages().send(player, "no-permission");
            return true;
        }
        walletManager.openWallet(player);
        return true;
    }
}
