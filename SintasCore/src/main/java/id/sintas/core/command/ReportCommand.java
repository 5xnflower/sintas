package id.sintas.core.command;

import id.sintas.core.SintasCore;
import id.sintas.core.report.ReportManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

public final class ReportCommand implements CommandExecutor {

    private final SintasCore plugin;
    private final ReportManager reportManager;

    public ReportCommand(SintasCore plugin, ReportManager reportManager) {
        this.plugin = plugin;
        this.reportManager = reportManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        if (!player.hasPermission("sintascore.report")) {
            plugin.messages().send(player, "no-permission");
            return true;
        }
        if (args.length == 0) {
            plugin.messages().send(player, "report-usage");
            return true;
        }
        reportManager.submitReport(player, String.join(" ", args));
        return true;
    }
}
