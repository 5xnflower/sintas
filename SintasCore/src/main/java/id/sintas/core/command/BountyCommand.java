package id.sintas.core.command;

import id.sintas.core.SintasCore;
import id.sintas.core.bounty.BountyManager;
import id.sintas.core.bounty.BountyTopEntry;
import id.sintas.core.config.Settings;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class BountyCommand implements TabExecutor {

    private final SintasCore plugin;
    private final BountyManager bountyManager;

    public BountyCommand(SintasCore plugin, BountyManager bountyManager) {
        this.plugin = plugin;
        this.bountyManager = bountyManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        Settings s = plugin.settings();
        if (!s.bountyEnabled()) {
            plugin.messages().send(sender, "bounty-disabled");
            return true;
        }
        if (!sender.hasPermission("sintascore.bounty")) {
            plugin.messages().send(sender, "no-permission");
            return true;
        }

        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                plugin.messages().send(sender, "player-only");
                return true;
            }
            bountyManager.openMainGui(player, true);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "top" -> {
                sendTop(sender);
                return true;
            }
            case "claim" -> {
                plugin.messages().send(sender, "bounty-claim-npc-only");
                return true;
            }
            case "redeem", "tebus" -> {
                plugin.messages().send(sender, "bounty-redeem-npc-only");
                return true;
            }
            default -> {
                sendOtherInfo(sender, args[0]);
                return true;
            }
        }
    }

    private void sendOtherInfo(CommandSender sender, String targetName) {
        OfflinePlayer target = findPlayer(targetName);
        if (target == null) {
            plugin.messages().send(sender, "bounty-player-not-found",
                    Placeholder.unparsed("player", targetName));
            return;
        }
        UUID uuid = target.getUniqueId();
        String name = target.getName() != null ? target.getName() : targetName;
        int bounty = bountyManager.getBounty(uuid);
        double meleeBonus = bountyManager.getMeleeDamageBonus(uuid);
        double def = bountyManager.getDefenseBuffPercent(uuid);

        plugin.messages().send(sender, "bounty-other-info",
                Placeholder.unparsed("player", name),
                Placeholder.unparsed("bounty", String.valueOf(bounty)),
                Placeholder.unparsed("pvp", formatPvpText(uuid)),
                Placeholder.unparsed("atk", BountyManager.formatDecimal(meleeBonus)),
                Placeholder.unparsed("def", BountyManager.formatDecimal(def)));
    }

    private void sendTop(CommandSender sender) {
        List<BountyTopEntry> top = bountyManager.getTopBounties(10);
        if (top.isEmpty()) {
            plugin.messages().send(sender, "bounty-top-empty");
            return;
        }
        plugin.messages().send(sender, "bounty-top-header");
        for (int i = 0; i < top.size(); i++) {
            BountyTopEntry entry = top.get(i);
            plugin.messages().send(sender, "bounty-top-entry",
                    Placeholder.unparsed("rank", String.valueOf(i + 1)),
                    Placeholder.unparsed("player", entry.name()),
                    Placeholder.unparsed("bounty", String.valueOf(entry.bounty())));
        }
    }

    private String formatPvpText(UUID uuid) {
        if (bountyManager.isPvpLocked(uuid)) {
            return "LOCKED";
        }
        return bountyManager.isPvpEnabled(uuid) ? "ON" : "OFF";
    }

    static OfflinePlayer findPlayer(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        return Bukkit.getOfflinePlayerIfCached(name);
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (args.length != 1 || !sender.hasPermission("sintascore.bounty")) {
            return List.of();
        }
        String prefix = args[0].toLowerCase(Locale.ROOT);
        List<String> suggestions = new ArrayList<>();
        if ("top".startsWith(prefix)) {
            suggestions.add("top");
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                suggestions.add(player.getName());
            }
        }
        return suggestions;
    }
}
