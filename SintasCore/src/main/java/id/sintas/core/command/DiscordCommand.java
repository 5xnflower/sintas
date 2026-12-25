package id.sintas.core.command;

import id.sintas.core.SintasCore;
import id.sintas.core.info.InfoMenuManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class DiscordCommand implements CommandExecutor {

    private final SintasCore plugin;
    private final InfoMenuManager infoMenuManager;

    public DiscordCommand(SintasCore plugin, InfoMenuManager infoMenuManager) {
        this.plugin = plugin;
        this.infoMenuManager = infoMenuManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        infoMenuManager.openDiscord(player);
        return true;
    }
}
