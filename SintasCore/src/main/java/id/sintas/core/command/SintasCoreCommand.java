package id.sintas.core.command;

import id.sintas.core.SintasCore;
import id.sintas.core.bounty.BountyManager;
import id.sintas.core.fraksi.FraksiManager;
import id.sintas.core.kit.KitManager;
import id.sintas.core.redeem.RedeemCodeManager;
import id.sintas.core.report.ReportManager;
import id.sintas.core.ticket.RankTier;
import id.sintas.core.ticket.TicketManager;
import id.sintas.core.waystone.WaystoneManager;
import id.sintas.core.waystone.WaystoneType;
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

public final class SintasCoreCommand implements TabExecutor {

    private final SintasCore plugin;
    private final BountyManager bountyManager;
    private final FraksiManager fraksiManager;
    private final ReportManager reportManager;
    private final RedeemCodeManager redeemCodeManager;
    private final TicketManager ticketManager;
    private final WaystoneManager waystoneManager;
    private final KitManager kitManager;

    public SintasCoreCommand(SintasCore plugin,
                             BountyManager bountyManager,
                             FraksiManager fraksiManager,
                             ReportManager reportManager,
                             RedeemCodeManager redeemCodeManager,
                             TicketManager ticketManager,
                             WaystoneManager waystoneManager,
                             KitManager kitManager) {
        this.plugin = plugin;
        this.bountyManager = bountyManager;
        this.fraksiManager = fraksiManager;
        this.reportManager = reportManager;
        this.redeemCodeManager = redeemCodeManager;
        this.ticketManager = ticketManager;
        this.waystoneManager = waystoneManager;
        this.kitManager = kitManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            if (!sender.hasPermission("sintascore.admin")
                    && !sender.hasPermission("sintascore.admin.ticket")
                    && !sender.hasPermission("sintascore.admin.waystone")
                    && !sender.hasPermission("sintascore.admin.kits")) {
                plugin.messages().send(sender, "no-permission");
                return true;
            }
            plugin.messages().send(sender, "admin-usage");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("giveticket")) {
            if (!sender.hasPermission("sintascore.admin.ticket") && !sender.hasPermission("sintascore.admin")) {
                plugin.messages().send(sender, "no-permission");
                return true;
            }
            handleGiveTicket(sender, args);
            return true;
        }
        if (sub.equals("waystone")) {
            if (!sender.hasPermission("sintascore.admin.waystone") && !sender.hasPermission("sintascore.admin")) {
                plugin.messages().send(sender, "no-permission");
                return true;
            }
            handleWaystoneAdmin(sender, args);
            return true;
        }
        if (sub.equals("openkits")) {
            if (!sender.hasPermission("sintascore.admin.kits") && !sender.hasPermission("sintascore.admin")) {
                plugin.messages().send(sender, "no-permission");
                return true;
            }
            if (args.length < 2) {
                plugin.messages().send(sender, "admin-usage");
                return true;
            }
            Player target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                plugin.messages().send(sender, "bounty-player-not-found",
                        Placeholder.unparsed("player", args[1]));
                return true;
            }
            kitManager.openMainGui(target, true);
            return true;
        }

        if (!sender.hasPermission("sintascore.admin")) {
            plugin.messages().send(sender, "no-permission");
            return true;
        }

        switch (sub) {
            case "reload" -> {
                String error = plugin.reload();
                if (error == null) {
                    plugin.messages().send(sender, "reloaded");
                } else {
                    plugin.messages().send(sender, "reload-failed",
                            Placeholder.unparsed("error", error));
                }
                return true;
            }
            case "openclaim" -> {
                if (args.length < 2) {
                    plugin.messages().send(sender, "admin-usage");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    plugin.messages().send(sender, "bounty-player-not-found",
                            Placeholder.unparsed("player", args[1]));
                    return true;
                }
                bountyManager.openClaimGui(target, 0, true);
                return true;
            }
            case "openredeem" -> {
                if (args.length < 2) {
                    plugin.messages().send(sender, "admin-usage");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    plugin.messages().send(sender, "bounty-player-not-found",
                            Placeholder.unparsed("player", args[1]));
                    return true;
                }
                bountyManager.openRedeemGui(target, true);
                return true;
            }
            case "openfraksi" -> {
                if (args.length < 2) {
                    plugin.messages().send(sender, "admin-usage");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    plugin.messages().send(sender, "bounty-player-not-found",
                            Placeholder.unparsed("player", args[1]));
                    return true;
                }
                fraksiManager.openNpcGui(target, true);
                return true;
            }
            case "bounty" -> {
                handleBountyAdmin(sender, args);
                return true;
            }
            case "code" -> {
                handleCodeAdmin(sender, args);
                return true;
            }
            case "reports" -> {
                int limit = 10;
                if (args.length >= 2) {
                    Integer parsed = parseNonNegativeInt(args[1]);
                    if (parsed != null && parsed > 0) {
                        limit = parsed;
                    }
                }
                reportManager.listRecentReports(sender, limit);
                return true;
            }
            default -> {
                plugin.messages().send(sender, "admin-usage");
                return true;
            }
        }
    }

    private void handleBountyAdmin(CommandSender sender, String[] args) {
        if (args.length < 3) {
            plugin.messages().send(sender, "admin-usage");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        OfflinePlayer target = BountyCommand.findPlayer(args[2]);
        if (target == null) {
            plugin.messages().send(sender, "bounty-player-not-found",
                    Placeholder.unparsed("player", args[2]));
            return;
        }
        String targetName = target.getName() != null ? target.getName() : args[2];
        int current = bountyManager.getBounty(target.getUniqueId());
        int updated;

        switch (action) {
            case "reset" -> updated = 0;
            case "set" -> {
                if (args.length < 4) {
                    plugin.messages().send(sender, "admin-usage");
                    return;
                }
                Integer value = parseNonNegativeInt(args[3]);
                if (value == null) {
                    plugin.messages().send(sender, "admin-usage");
                    return;
                }
                updated = value;
            }
            case "add" -> {
                if (args.length < 4) {
                    plugin.messages().send(sender, "admin-usage");
                    return;
                }
                Integer value = parseInt(args[3]);
                if (value == null) {
                    plugin.messages().send(sender, "admin-usage");
                    return;
                }
                updated = Math.max(0, current + value);
            }
            default -> {
                plugin.messages().send(sender, "admin-usage");
                return;
            }
        }

        bountyManager.setBounty(target.getUniqueId(), targetName, updated);
        plugin.messages().send(sender, "bounty-admin-updated",
                Placeholder.unparsed("player", targetName),
                Placeholder.unparsed("bounty", String.valueOf(updated)));
    }

    private void handleCodeAdmin(CommandSender sender, String[] args) {
        if (args.length < 2) {
            plugin.messages().send(sender, "code-admin-usage");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "list" -> redeemCodeManager.adminList(sender);
            case "create" -> {
                if (args.length < 4) {
                    plugin.messages().send(sender, "code-admin-usage");
                    return;
                }
                String maxUses = args.length >= 5 ? args[4] : null;
                String expiry = args.length >= 6 ? String.join(" ", java.util.Arrays.copyOfRange(args, 5, args.length)) : null;
                redeemCodeManager.adminCreate(sender, args[2], args[3], maxUses, expiry);
            }
            case "additem" -> {
                if (args.length < 3) {
                    plugin.messages().send(sender, "code-admin-usage");
                    return;
                }
                if (!(sender instanceof Player admin)) {
                    plugin.messages().send(sender, "player-only");
                    return;
                }
                redeemCodeManager.adminAddItem(admin, args[2]);
            }
            case "clearitems" -> {
                if (args.length < 3) {
                    plugin.messages().send(sender, "code-admin-usage");
                    return;
                }
                redeemCodeManager.adminClearItems(sender, args[2]);
            }
            case "delete", "remove" -> {
                if (args.length < 3) {
                    plugin.messages().send(sender, "code-admin-usage");
                    return;
                }
                redeemCodeManager.adminDelete(sender, args[2]);
            }
            case "info" -> {
                if (args.length < 3) {
                    plugin.messages().send(sender, "code-admin-usage");
                    return;
                }
                redeemCodeManager.adminInfo(sender, args[2]);
            }
            default -> plugin.messages().send(sender, "code-admin-usage");
        }
    }

    private void handleGiveTicket(CommandSender sender, String[] args) {
        if (args.length < 3) {
            plugin.messages().send(sender, "ticket-give-usage");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            plugin.messages().send(sender, "bounty-player-not-found",
                    Placeholder.unparsed("player", args[1]));
            return;
        }
        RankTier rank = RankTier.fromString(args[2]);
        if (rank == null) {
            plugin.messages().send(sender, "ticket-invalid-rank");
            return;
        }
        int amount = 1;
        if (args.length >= 4) {
            Integer parsed = parseInt(args[3]);
            if (parsed == null || parsed < 1 || parsed > 36) {
                plugin.messages().send(sender, "ticket-invalid-amount");
                return;
            }
            amount = parsed;
        }
        ticketManager.giveTickets(sender, target, rank, amount);
    }

    private void handleWaystoneAdmin(CommandSender sender, String[] args) {
        if (args.length < 2) {
            plugin.messages().send(sender, "waystone-admin-usage");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "create" -> {
                if (!(sender instanceof Player admin)) {
                    plugin.messages().send(sender, "player-only");
                    return;
                }
                if (args.length < 5) {
                    plugin.messages().send(sender, "waystone-admin-usage");
                    return;
                }
                String id = args[2];
                WaystoneType type = WaystoneType.fromString(args[3]);
                if (type == null) {
                    plugin.messages().send(sender, "waystone-invalid-type");
                    return;
                }
                String displayName = String.join(" ", java.util.Arrays.copyOfRange(args, 4, args.length));
                waystoneManager.createWaystone(admin, id, type, displayName);
            }
            case "remove", "delete" -> {
                if (args.length < 3) {
                    plugin.messages().send(sender, "waystone-admin-usage");
                    return;
                }
                waystoneManager.removeWaystone(sender, args[2]);
            }
            case "list" -> waystoneManager.listWaystones(sender);
            case "settype" -> {
                if (args.length < 4) {
                    plugin.messages().send(sender, "waystone-admin-usage");
                    return;
                }
                WaystoneType type = WaystoneType.fromString(args[3]);
                if (type == null) {
                    plugin.messages().send(sender, "waystone-invalid-type");
                    return;
                }
                waystoneManager.setWaystoneType(sender, args[2], type);
            }
            default -> plugin.messages().send(sender, "waystone-admin-usage");
        }
    }

    private static Integer parseNonNegativeInt(String raw) {
        Integer value = parseInt(raw);
        return (value != null && value >= 0) ? value : null;
    }

    private static Integer parseInt(String raw) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        boolean isAdmin = sender.hasPermission("sintascore.admin");
        boolean isTicketAdmin = isAdmin || sender.hasPermission("sintascore.admin.ticket");
        boolean isWaystoneAdmin = isAdmin || sender.hasPermission("sintascore.admin.waystone");
        boolean isKitsAdmin = isAdmin || sender.hasPermission("sintascore.admin.kits");
        if (!isAdmin && !isTicketAdmin && !isWaystoneAdmin && !isKitsAdmin) {
            return List.of();
        }
        if (args.length == 1) {
            if (isAdmin) {
                return filterPrefix(List.of("reload", "openclaim", "openredeem", "openfraksi", "openkits",
                        "bounty", "code", "reports", "giveticket", "waystone"), args[0]);
            }
            List<String> allowed = new ArrayList<>();
            if (isTicketAdmin) {
                allowed.add("giveticket");
            }
            if (isWaystoneAdmin) {
                allowed.add("waystone");
            }
            if (isKitsAdmin) {
                allowed.add("openkits");
            }
            return filterPrefix(allowed, args[0]);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("openkits") && isKitsAdmin) {
            return args.length == 2 ? onlineNames(args[1]) : List.of();
        }
        if (sub.equals("giveticket") && isTicketAdmin) {
            if (args.length == 2) {
                return onlineNames(args[1]);
            }
            if (args.length == 3) {
                return filterPrefix(List.of("regular", "premium"), args[2]);
            }
            if (args.length == 4) {
                return filterPrefix(List.of("1", "2", "3", "5"), args[3]);
            }
            return List.of();
        }
        if (sub.equals("waystone") && isWaystoneAdmin) {
            if (args.length == 2) {
                return filterPrefix(List.of("create", "remove", "list", "settype"), args[1]);
            }
            String action = args[1].toLowerCase(Locale.ROOT);
            if (args.length == 3 && (action.equals("remove") || action.equals("delete") || action.equals("settype"))) {
                return filterPrefix(waystoneManager.listWaystoneIds(), args[2]);
            }
            if (args.length == 4 && (action.equals("create") || action.equals("settype"))) {
                return filterPrefix(List.of("global", "public"), args[3]);
            }
            return List.of();
        }
        if (!isAdmin) {
            return List.of();
        }
        if (args.length == 2) {
            if (sub.equals("openclaim") || sub.equals("openredeem") || sub.equals("openfraksi")) {
                return onlineNames(args[1]);
            }
            if (sub.equals("bounty")) {
                return filterPrefix(List.of("set", "add", "reset"), args[1]);
            }
            if (sub.equals("code")) {
                return filterPrefix(List.of("create", "additem", "clearitems", "delete", "info", "list"), args[1]);
            }
            if (sub.equals("reports")) {
                return filterPrefix(List.of("5", "10", "20"), args[1]);
            }
        }
        if (args.length == 3 && sub.equals("bounty")) {
            return onlineNames(args[2]);
        }
        if (args.length == 3 && sub.equals("code")) {
            String action = args[1].toLowerCase(Locale.ROOT);
            if (action.equals("additem") || action.equals("clearitems")
                    || action.equals("delete") || action.equals("remove") || action.equals("info")) {
                return filterPrefix(redeemCodeManager.listCodeNames(), args[2]);
            }
        }
        if (args.length == 6 && sub.equals("code") && args[1].equalsIgnoreCase("create")) {
            return filterPrefix(List.of("never", "1h", "1d", "7d", "30d"), args[5]);
        }
        return List.of();
    }

    private static List<String> filterPrefix(List<String> options, String input) {
        String prefix = input.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String opt : options) {
            if (opt.startsWith(prefix)) {
                out.add(opt);
            }
        }
        return out;
    }

    private static List<String> onlineNames(String input) {
        String prefix = input.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                out.add(player.getName());
            }
        }
        return out;
    }
}
