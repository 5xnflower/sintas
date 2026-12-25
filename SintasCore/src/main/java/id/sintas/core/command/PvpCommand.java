package id.sintas.core.command;

import id.sintas.core.SintasCore;
import id.sintas.core.bounty.BountyManager;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class PvpCommand implements TabExecutor {

    private final SintasCore plugin;
    private final BountyManager bountyManager;

    public PvpCommand(SintasCore plugin, BountyManager bountyManager) {
        this.plugin = plugin;
        this.bountyManager = bountyManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!plugin.settings().bountyEnabled()) {
            plugin.messages().send(sender, "bounty-disabled");
            return true;
        }
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        if (!player.hasPermission("sintascore.pvp")) {
            plugin.messages().send(player, "no-permission");
            return true;
        }

        if (args.length == 0) {
            bountyManager.togglePvp(player, null);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "on" -> bountyManager.togglePvp(player, true);
            case "off" -> bountyManager.togglePvp(player, false);
            case "status" -> {
                UUID uuid = player.getUniqueId();
                String status = bountyManager.isPvpLocked(uuid)
                        ? "LOCKED"
                        : (bountyManager.isPvpEnabled(uuid) ? "ON" : "OFF");
                plugin.messages().send(player, "pvp-status",
                        Placeholder.unparsed("pvp", status),
                        Placeholder.unparsed("bounty", String.valueOf(bountyManager.getBounty(uuid))));
            }
            default -> bountyManager.togglePvp(player, null);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (args.length != 1 || !sender.hasPermission("sintascore.pvp")) {
            return List.of();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String sub : List.of("on", "off", "status")) {
            if (sub.startsWith(prefix)) {
                result.add(sub);
            }
        }
        return result;
    }
}
