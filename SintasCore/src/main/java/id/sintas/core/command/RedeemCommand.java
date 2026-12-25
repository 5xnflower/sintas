package id.sintas.core.command;

import id.sintas.core.SintasCore;
import id.sintas.core.redeem.RedeemCodeManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class RedeemCommand implements CommandExecutor {

    private final SintasCore plugin;
    private final RedeemCodeManager redeemCodeManager;

    public RedeemCommand(SintasCore plugin, RedeemCodeManager redeemCodeManager) {
        this.plugin = plugin;
        this.redeemCodeManager = redeemCodeManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        if (!player.hasPermission("sintascore.redeem")) {
            plugin.messages().send(player, "no-permission");
            return true;
        }
        if (args.length == 0) {
            redeemCodeManager.openGui(player);
            return true;
        }
        redeemCodeManager.redeemCode(player, args[0]);
        return true;
    }
}
