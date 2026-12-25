package id.sintas.core.command;

import id.sintas.core.SintasCore;
import id.sintas.core.display.DisplayManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ScoreboardCommand implements TabExecutor {

    private final SintasCore plugin;
    private final DisplayManager displayManager;

    public ScoreboardCommand(SintasCore plugin, DisplayManager displayManager) {
        this.plugin = plugin;
        this.displayManager = displayManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        if (!player.hasPermission("sintascore.scoreboard")) {
            plugin.messages().send(player, "no-permission");
            return true;
        }

        if (args.length == 0) {
            displayManager.toggleScoreboard(player, null);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "on", "show" -> displayManager.toggleScoreboard(player, true);
            case "off", "hide" -> displayManager.toggleScoreboard(player, false);
            default -> displayManager.toggleScoreboard(player, null);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (args.length != 1 || !sender.hasPermission("sintascore.scoreboard")) {
            return List.of();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String opt : List.of("on", "off")) {
            if (opt.startsWith(prefix)) {
                out.add(opt);
            }
        }
        return out;
    }
}
