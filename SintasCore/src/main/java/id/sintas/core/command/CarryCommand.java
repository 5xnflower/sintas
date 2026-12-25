package id.sintas.core.command;

import id.sintas.core.SintasCore;
import id.sintas.core.feature.CarryManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class CarryCommand implements CommandExecutor {

    private final SintasCore plugin;
    private final CarryManager carryManager;

    public CarryCommand(SintasCore plugin, CarryManager carryManager) {
        this.plugin = plugin;
        this.carryManager = carryManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        if (!player.hasPermission("sintascore.carry")) {
            plugin.messages().send(player, "no-permission");
            return true;
        }
        carryManager.handleCarryCommand(player);
        return true;
    }
}
