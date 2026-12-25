package id.sintas.core.command;

import id.sintas.core.SintasCore;
import id.sintas.core.fraksi.FactionRole;
import id.sintas.core.fraksi.Fraksi;
import id.sintas.core.fraksi.FraksiManager;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class FraksiCommand implements TabExecutor {

    private final SintasCore plugin;
    private final FraksiManager fraksiManager;

    public FraksiCommand(SintasCore plugin, FraksiManager fraksiManager) {
        this.plugin = plugin;
        this.fraksiManager = fraksiManager;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!plugin.factionConfig().enabled()) {
            plugin.messages().send(sender, "fraksi-disabled");
            return true;
        }
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "player-only");
            return true;
        }
        if (!player.hasPermission("sintascore.fraksi")) {
            plugin.messages().send(player, "no-permission");
            return true;
        }

        if (args.length == 0) {
            fraksiManager.openMainGui(player, true);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "create" -> plugin.messages().send(player, "fraksi-create-npc-only");
            case "disband" -> plugin.messages().send(player, "fraksi-disband-npc-only");
            case "accept", "join" -> fraksiManager.acceptInvite(player);
            case "deny", "decline" -> fraksiManager.denyInvite(player);
            case "leave" -> fraksiManager.leaveFraksi(player);
            case "top" -> fraksiManager.openTopGui(player, fraksiManager.getFraksiByPlayer(player.getUniqueId()) != null);
            case "color" -> {
                if (args.length < 2) {
                    fraksiManager.openColorGui(player);
                    return true;
                }
                fraksiManager.setFactionColor(player, args[1]);
            }
            case "invite" -> {
                if (args.length < 2) {
                    fraksiManager.openInviteGui(player);
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    plugin.messages().send(player, "bounty-player-not-found",
                            Placeholder.unparsed("player", args[1]));
                    return true;
                }
                fraksiManager.invitePlayer(player, target);
            }
            case "kick" -> {
                if (args.length < 2) {
                    fraksiManager.openMainGui(player, true);
                    return true;
                }
                Fraksi f = fraksiManager.getFraksiByPlayer(player.getUniqueId());
                if (f == null) {
                    plugin.messages().send(player, "fraksi-no-faction");
                    return true;
                }
                UUID targetUuid = findMemberUuid(f, args[1]);
                if (targetUuid == null) {
                    plugin.messages().send(player, "bounty-player-not-found",
                            Placeholder.unparsed("player", args[1]));
                    return true;
                }
                fraksiManager.kickMember(player, targetUuid, f.members().get(targetUuid));
            }
            case "ally" -> handleAlly(player, args);
            case "role", "roles" -> handleRole(player, args);
            default -> fraksiManager.openMainGui(player, true);
        }
        return true;
    }

    private void handleAlly(Player player, String[] args) {
        if (args.length < 2) {
            fraksiManager.openAllyGui(player);
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        if ((action.equals("accept") || action.equals("deny") || action.equals("remove")) && args.length >= 3) {
            String factionName = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
            Fraksi target = fraksiManager.getFraksiByName(factionName);
            switch (action) {
                case "accept" -> fraksiManager.acceptAllyRequest(player, target);
                case "deny" -> fraksiManager.denyAllyRequest(player, target);
                case "remove" -> fraksiManager.removeAlly(player, target);
            }
            return;
        }
        String factionName = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        Fraksi target = fraksiManager.getFraksiByName(factionName);
        if (target == null) {
            plugin.messages().send(player, "fraksi-ally-not-found",
                    Placeholder.unparsed("faction", factionName));
            return;
        }
        fraksiManager.sendAllyRequest(player, target);
    }

    private void handleRole(Player player, String[] args) {
        if (args.length < 2) {
            fraksiManager.openRolesGui(player);
            return;
        }
        Fraksi f = fraksiManager.getFraksiByPlayer(player.getUniqueId());
        if (f == null) {
            plugin.messages().send(player, "fraksi-no-faction");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        switch (action) {
            case "create" -> {
                if (args.length < 3) {
                    fraksiManager.startCreateRolePrompt(player);
                    return;
                }
                fraksiManager.createRole(player, String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            }
            case "delete", "remove" -> {
                if (args.length < 3) {
                    fraksiManager.openRolesGui(player);
                    return;
                }
                String roleName = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                FactionRole role = fraksiManager.findRoleByName(f, roleName);
                if (role == null) {
                    plugin.messages().send(player, "fraksi-role-not-found", Placeholder.unparsed("role", roleName));
                    return;
                }
                fraksiManager.deleteRole(player, role.id());
            }
            case "assign", "set" -> {
                if (args.length < 4) {
                    fraksiManager.openMainGui(player, true);
                    return;
                }
                UUID targetUuid = findMemberUuid(f, args[2]);
                if (targetUuid == null) {
                    plugin.messages().send(player, "bounty-player-not-found",
                            Placeholder.unparsed("player", args[2]));
                    return;
                }
                fraksiManager.assignMemberRole(player, targetUuid,
                        String.join(" ", Arrays.copyOfRange(args, 3, args.length)));
            }
            default -> fraksiManager.openRolesGui(player);
        }
    }

    private static UUID findMemberUuid(Fraksi f, String name) {
        for (Map.Entry<UUID, String> entry : f.members().entrySet()) {
            if (entry.getValue().equalsIgnoreCase(name)) {
                return entry.getKey();
            }
        }
        return null;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (!(sender instanceof Player player) || !player.hasPermission("sintascore.fraksi")) {
            return List.of();
        }
        if (args.length == 1) {
            return filter(List.of("accept", "deny", "invite", "kick", "leave", "top", "color", "ally", "role"), args[0]);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            return switch (sub) {
                case "invite" -> Bukkit.getOnlinePlayers().stream()
                        .filter(p -> !p.equals(player) && fraksiManager.getFraksiByPlayer(p.getUniqueId()) == null)
                        .map(Player::getName)
                        .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT)))
                        .toList();
                case "kick" -> memberNames(fraksiManager.getFraksiByPlayer(player.getUniqueId()), args[1]);
                case "color" -> filter(new ArrayList<>(plugin.factionConfig().colors().keySet()), args[1]);
                case "ally" -> {
                    List<String> opts = new ArrayList<>(List.of("accept", "deny", "remove"));
                    opts.addAll(fraksiManager.listFactionNames());
                    yield filter(opts, args[1]);
                }
                case "role", "roles" -> filter(List.of("create", "delete", "assign"), args[1]);
                default -> List.of();
            };
        }
        if (args.length == 3 && sub.equals("ally")) {
            return filter(fraksiManager.listFactionNames(), args[2]);
        }
        if (args.length == 3 && (sub.equals("role") || sub.equals("roles"))) {
            String action = args[1].toLowerCase(Locale.ROOT);
            Fraksi f = fraksiManager.getFraksiByPlayer(player.getUniqueId());
            if (f == null) {
                return List.of();
            }
            if (action.equals("assign") || action.equals("set")) {
                return memberNames(f, args[2]);
            }
            if (action.equals("delete") || action.equals("remove")) {
                return filter(f.roles().values().stream().map(FactionRole::name).toList(), args[2]);
            }
        }
        if (args.length == 4 && (sub.equals("role") || sub.equals("roles"))
                && (args[1].equalsIgnoreCase("assign") || args[1].equalsIgnoreCase("set"))) {
            Fraksi f = fraksiManager.getFraksiByPlayer(player.getUniqueId());
            List<String> opts = new ArrayList<>();
            opts.add("Member");
            if (f != null) {
                f.roles().values().forEach(r -> opts.add(r.name()));
            }
            return filter(opts, args[3]);
        }
        return List.of();
    }

    private static List<String> memberNames(Fraksi f, String input) {
        if (f == null) {
            return List.of();
        }
        String prefix = input.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (Map.Entry<UUID, String> entry : f.members().entrySet()) {
            if (!f.isLeader(entry.getKey()) && entry.getValue().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                out.add(entry.getValue());
            }
        }
        return out;
    }

    private static List<String> filter(List<String> options, String input) {
        String prefix = input.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String opt : options) {
            if (opt.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                out.add(opt);
            }
        }
        return out;
    }
}
