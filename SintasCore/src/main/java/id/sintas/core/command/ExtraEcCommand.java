package id.sintas.core.command;

import id.sintas.core.SintasCore;
import id.sintas.core.perk.ExtraEnderchestManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class ExtraEcCommand implements CommandExecutor {

    private final SintasCore plugin;
    private final ExtraEnderchestManager extraEnderchestManager;

    public ExtraEcCommand(SintasCore plugin, ExtraEnderchestManager extraEnderchestManager) {
        this.plugin = plugin;
        this.extraEnderchestManager = extraEnderchestManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        extraEnderchestManager.openExtraCommand(player);
        return true;
    }
}
