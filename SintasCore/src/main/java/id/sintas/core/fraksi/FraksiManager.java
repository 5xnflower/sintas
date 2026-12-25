package id.sintas.core.fraksi;

import id.sintas.core.SintasCore;
import id.sintas.core.bounty.BountyManager;
import id.sintas.core.perk.PerkResolver;
import id.sintas.core.config.GuiConfig;
import id.sintas.core.config.Settings;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Full Faction system backed by factions.yml and SQLite (fraksi.db):
 * - NPC Faction Master: Create (300 Bounty / 250 Gold / 10 initial slots), Upgrade slots (up to 25), Disband (NPC only)
 * - Allies with friendly-fire prevention
 * - Leader-defined Custom Roles with toggleable permissions
 * - Faction Colors applied to player nametags &amp; sidebar Scoreboard
 * - Top Bounty Factions leaderboard
 */
public final class FraksiManager implements Listener {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Pattern NAME_PATTERN = Pattern.compile("^[A-Za-z0-9 _-]+$");

    private static final int[] GRID_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private static final int[] ROLE_PERM_SLOTS = {11, 12, 13, 14, 15};

    private static final int NPC_CENTER_SLOT = 13;
    private static final int NPC_LEFT_SLOT = 11;
    private static final int NPC_RIGHT_SLOT = 15;
    private static final int NPC_DUAL_LEFT = 12;
    private static final int NPC_DUAL_RIGHT = 14;

    private static final int ALLY_SEND_SLOT = 39;
    private static final int ALLY_BACK_SLOT = 41;
    private static final int BACK_CENTER_SLOT = 40;
    private static final int ROLE_CREATE_SLOT = 39;
    private static final int ROLE_BACK_SLOT = 41;
    private static final int ROLE_EDIT_DELETE_SLOT = 23;
    private static final int ROLE_EDIT_BACK_SLOT = 21;

    private record PendingInvite(int fraksiId, String inviterName, long expiresAt) {}
    private record PendingRolePrompt(int fraksiId, long expiresAt) {}

    private final SintasCore plugin;
    private final FraksiStorage storage;
    private final BountyManager bountyManager;

    private final Map<Integer, Fraksi> byId = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> playerToFraksi = new ConcurrentHashMap<>();
    private final Map<String, Integer> nameToId = new ConcurrentHashMap<>();

    private final Map<UUID, PendingInvite> pendingInvites = new ConcurrentHashMap<>();
    private final Map<Integer, Map<Integer, Long>> pendingAllyRequests = new ConcurrentHashMap<>();
    private final Map<UUID, Long> pendingNamePrompts = new ConcurrentHashMap<>();
    private final Map<UUID, PendingRolePrompt> pendingRolePrompts = new ConcurrentHashMap<>();

    private Consumer<Player> displayRefreshCallback;
    private Runnable displayRefreshAllCallback;

    public FraksiManager(SintasCore plugin, FraksiStorage storage, BountyManager bountyManager) {
        this.plugin = plugin;
        this.storage = storage;
        this.bountyManager = bountyManager;
    }

    public void setDisplayRefreshCallback(Consumer<Player> callback) {
        this.displayRefreshCallback = callback;
    }

    public void setDisplayRefreshAllCallback(Runnable callback) {
        this.displayRefreshAllCallback = callback;
    }

    private FactionConfig cfg() {
        return plugin.factionConfig();
    }

    public void init() {
        FactionConfig fc = cfg();
        storage.init(fc.initialMaxMembers(), fc.defaultColorId());
        byId.clear();
        playerToFraksi.clear();
        nameToId.clear();
        for (Fraksi f : storage.loadAll(fc.initialMaxMembers(), fc.defaultColorId())) {
            byId.put(f.id(), f);
            nameToId.put(f.name().toLowerCase(Locale.ROOT), f.id());
            for (UUID memberUuid : f.members().keySet()) {
                playerToFraksi.put(memberUuid, f.id());
            }
        }
        plugin.getLogger().info("Loaded " + byId.size() + " factions from SQLite.");
    }

    public void shutdown() {
        pendingInvites.clear();
        pendingAllyRequests.clear();
        pendingNamePrompts.clear();
        pendingRolePrompts.clear();
        storage.close();
    }

    // ------------------------------------------------------------------ Queries

    public Collection<Fraksi> allFactions() {
        return byId.values();
    }

    public Fraksi getFraksiById(int id) {
        return byId.get(id);
    }

    public Fraksi getFraksiByPlayer(UUID uuid) {
        Integer id = playerToFraksi.get(uuid);
        return id == null ? null : byId.get(id);
    }

    public Fraksi getFraksiByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        Integer id = nameToId.get(name.trim().toLowerCase(Locale.ROOT));
        return id == null ? null : byId.get(id);
    }

    public FactionColor getColor(Fraksi f) {
        return cfg().resolveColor(f != null ? f.colorId() : null);
    }

    public Component coloredName(Fraksi f) {
        if (f == null) {
            return Component.empty();
        }
        FactionColor color = getColor(f);
        return Component.text(f.name()).color(color.textColor());
    }

    public int getTotalBounty(Fraksi f) {
        if (f == null) {
            return 0;
        }
        int total = 0;
        for (UUID memberUuid : f.members().keySet()) {
            total += bountyManager.getBounty(memberUuid);
        }
        return total;
    }

    public boolean isFriendly(UUID a, UUID b) {
        if (a == null || b == null || a.equals(b)) {
            return true;
        }
        Fraksi fa = getFraksiByPlayer(a);
        Fraksi fb = getFraksiByPlayer(b);
        if (fa == null || fb == null) {
            return false;
        }
        if (fa.id() == fb.id()) {
            return true;
        }
        return cfg().allyEnabled() && cfg().allyPreventFriendlyFire() && fa.isAlly(fb.id());
    }

    public List<Fraksi> getSortedByBounty() {
        List<Fraksi> list = new ArrayList<>(byId.values());
        list.sort(Comparator.<Fraksi>comparingInt(f -> -getTotalBounty(f))
                .thenComparingInt(f -> -f.size())
                .thenComparing(f -> f.name().toLowerCase(Locale.ROOT)));
        return list;
    }

    public boolean hasPendingInvite(UUID uuid) {
        PendingInvite inv = pendingInvites.get(uuid);
        if (inv == null) {
            return false;
        }
        if (System.currentTimeMillis() > inv.expiresAt()) {
            pendingInvites.remove(uuid);
            return false;
        }
        return byId.containsKey(inv.fraksiId());
    }

    public String getPendingInviteName(UUID uuid) {
        PendingInvite inv = pendingInvites.get(uuid);
        if (inv == null) {
            return "";
        }
        Fraksi f = byId.get(inv.fraksiId());
        return f != null ? f.name() : "";
    }

    public List<String> listFactionNames() {
        List<String> names = new ArrayList<>(byId.size());
        for (Fraksi f : byId.values()) {
            names.add(f.name());
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private double getFactionDiscountPercent(Player player) {
        return plugin.perkResolver() != null ? plugin.perkResolver().getFactionDiscountPercent(player) : 0.0;
    }

    private int getEffectiveCreateCost(Player player) {
        return PerkResolver.applyDiscount(cfg().createCostGold(), getFactionDiscountPercent(player));
    }

    private int getEffectiveUpgradeCost(Player player) {
        return PerkResolver.applyDiscount(cfg().upgradeCostGold(), getFactionDiscountPercent(player));
    }

    // ------------------------------------------------------------------ NPC Faction Master GUI

    public void openNpcGui(Player player, boolean playOpenSound) {
        FactionConfig fc = cfg();
        if (!fc.enabled()) {
            plugin.messages().send(player, "fraksi-disabled");
            return;
        }
        if (playOpenSound) {
            playSound(player, fc.npcOpenSound());
        }

        FraksiNpcGuiHolder holder = new FraksiNpcGuiHolder(player.getUniqueId());
        Inventory inv = Bukkit.createInventory(holder, 27, fc.title("npc", "<gold><bold>Faction Master</bold></gold>"));
        holder.setInventory(inv);
        fillBorder27(inv);

        Fraksi existing = getFraksiByPlayer(player.getUniqueId());
        if (existing != null) {
            boolean isLeader = existing.isLeader(player.getUniqueId());
            boolean canUpgrade = fc.upgradeEnabled()
                    && (isLeader || existing.hasPermission(player.getUniqueId(), FactionPermission.UPGRADE_SLOTS));
            int invGold = countInventoryGold(player);
            int upgradeCost = getEffectiveUpgradeCost(player);
            double discountPct = getFactionDiscountPercent(player);
            int nextMax = Math.min(fc.maxMembersCap(), existing.maxMembers() + fc.slotsPerUpgrade());
            boolean maxed = existing.maxMembers() >= fc.maxMembersCap();

            TagResolver res = TagResolver.resolver(
                    Placeholder.unparsed("faction", existing.name()),
                    Placeholder.component("faction_colored", coloredName(existing)),
                    Placeholder.unparsed("leader", existing.leaderName()),
                    Placeholder.unparsed("members", String.valueOf(existing.size())),
                    Placeholder.unparsed("max_members", String.valueOf(existing.maxMembers())),
                    Placeholder.unparsed("allies", String.valueOf(existing.allies().size())),
                    Placeholder.unparsed("total_bounty", String.valueOf(getTotalBounty(existing))),
                    Placeholder.unparsed("next_max", String.valueOf(nextMax)),
                    Placeholder.unparsed("cap", String.valueOf(fc.maxMembersCap())),
                    Placeholder.unparsed("add_slots", String.valueOf(fc.slotsPerUpgrade())),
                    Placeholder.unparsed("cost_gold", String.valueOf(upgradeCost)),
                    Placeholder.unparsed("discount", PerkResolver.formatPercent(discountPct)),
                    Placeholder.unparsed("inv_gold", String.valueOf(invGold))
            );

            inv.setItem(4, fc.item(Material.NETHER_STAR, "npc.existing-info",
                    "<faction_colored>",
                    List.of(
                            "<gray>Leader: <white><leader></white></gray>",
                            "<gray>Members: <yellow><members>/<max_members></yellow></gray>",
                            "<gray>Allies: <aqua><allies></aqua></gray>",
                            "<gray>Total Bounty: <gold><total_bounty></gold></gray>"
                    ), res));

            ItemStack openMenu = fc.item(Material.COMPASS, "npc.open-menu",
                    "<green><bold>Open Faction Menu</bold></green>",
                    List.of(
                            "<gray>View members, allies, and settings.</gray>",
                            "<green>Click to open /faction.</green>"
                    ), res);

            ItemStack upgradeItem = maxed
                    ? fc.item(Material.GRAY_DYE, "npc.upgrade-maxed",
                            "<gray><bold>Max Capacity Reached</bold></gray>",
                            List.of("<gray>Member cap is at maximum (<yellow><cap></yellow>).</gray>"), res)
                    : fc.item(Material.ANVIL, "npc.upgrade-slots",
                            "<aqua><bold>Upgrade Member Slots</bold></aqua>",
                            List.of(
                                    "<gray>Current Cap: <yellow><max_members></yellow> -> <green><next_max></green></gray>",
                                    "<gray>Max Possible: <white><cap></white></gray>",
                                    "<gray>Cost: <gold><cost_gold> Gold</gold> <dark_gray>(You: <inv_gold>)</dark_gray></gray>",
                                    "<green>Click to upgrade (+<add_slots>).</green>"
                            ), res);

            if (isLeader) {
                inv.setItem(NPC_LEFT_SLOT, openMenu);
                inv.setItem(NPC_CENTER_SLOT, upgradeItem);
                inv.setItem(NPC_RIGHT_SLOT, fc.item(Material.TNT, "npc.disband",
                        "<red><bold>Disband Faction</bold></red>",
                        List.of(
                                "<gray>Permanently delete <white><faction></white>.</gray>",
                                "<red>Shift-Click to confirm.</red>"
                        ), res));
            } else if (canUpgrade) {
                inv.setItem(NPC_DUAL_LEFT, openMenu);
                inv.setItem(NPC_DUAL_RIGHT, upgradeItem);
            } else {
                inv.setItem(NPC_CENTER_SLOT, openMenu);
            }
        } else {
            int bounty = bountyManager.getBounty(player.getUniqueId());
            int gold = countInventoryGold(player);
            int createCost = getEffectiveCreateCost(player);
            double discountPct = getFactionDiscountPercent(player);
            boolean hasBounty = bounty >= fc.minBounty();
            boolean hasGold = gold >= createCost;
            boolean eligible = hasBounty && hasGold;

            Component bountyStatus = Component.text(bounty + "/" + fc.minBounty())
                    .color(hasBounty ? net.kyori.adventure.text.format.NamedTextColor.GREEN
                            : net.kyori.adventure.text.format.NamedTextColor.RED);
            Component goldStatus = Component.text(gold + "/" + createCost)
                    .color(hasGold ? net.kyori.adventure.text.format.NamedTextColor.GREEN
                            : net.kyori.adventure.text.format.NamedTextColor.RED);

            TagResolver reqRes = TagResolver.resolver(
                    Placeholder.unparsed("bounty", String.valueOf(bounty)),
                    Placeholder.unparsed("min_bounty", String.valueOf(fc.minBounty())),
                    Placeholder.component("bounty_status", bountyStatus),
                    Placeholder.unparsed("gold_amount", String.valueOf(gold)),
                    Placeholder.unparsed("cost_gold", String.valueOf(createCost)),
                    Placeholder.unparsed("discount", PerkResolver.formatPercent(discountPct)),
                    Placeholder.component("gold_status", goldStatus),
                    Placeholder.unparsed("max_members", String.valueOf(fc.initialMaxMembers()))
            );

            inv.setItem(4, fc.item(Material.BOOK, "npc.requirements",
                    "<gold><bold>Faction Requirements</bold></gold>",
                    List.of(
                            "<gray>Min Bounty: <bounty_status></gray>",
                            "<gray>Cost: <gold_status> <gray>Gold</gray></gray>",
                            "<gray>Starting Slots: <yellow><max_members></yellow></gray>"
                    ), reqRes));

            inv.setItem(NPC_CENTER_SLOT, fc.item(
                    eligible ? Material.EMERALD_BLOCK : Material.BARRIER,
                    eligible ? "npc.create-eligible" : "npc.create-locked",
                    eligible ? "<green><bold>Create Faction</bold></green>" : "<red><bold>Requirements Not Met</bold></red>",
                    eligible
                            ? List.of(
                                    "<gray>Start a new faction as Leader.</gray>",
                                    "<gray>Type the name in chat after clicking.</gray>",
                                    "<green>Click to create.</green>"
                            )
                            : List.of(
                                    "<gray>Bounty: <bounty_status></gray>",
                                    "<gray>Gold: <gold_status></gray>",
                                    "<gray>Meet both requirements to create.</gray>"
                            ),
                    reqRes));
        }

        player.openInventory(inv);
    }

    // ------------------------------------------------------------------ Main /faction GUI

    public void openMainGui(Player player) {
        openMainGui(player, false);
    }

    public void openMainGui(Player player, boolean playOpenSound) {
        FactionConfig fc = cfg();
        if (!fc.enabled()) {
            plugin.messages().send(player, "fraksi-disabled");
            return;
        }
        UUID uuid = player.getUniqueId();
        Fraksi f = getFraksiByPlayer(uuid);
        if (f == null) {
            if (hasPendingInvite(uuid)) {
                plugin.messages().send(player, "fraksi-pending-invite-info",
                        Placeholder.unparsed("faction", getPendingInviteName(uuid)));
            } else {
                plugin.messages().send(player, "fraksi-no-faction");
            }
            return;
        }
        if (playOpenSound) {
            playSound(player, fc.openSound());
        }

        boolean isLeader = f.isLeader(uuid);
        boolean canInvite = f.hasPermission(uuid, FactionPermission.INVITE);
        boolean canKick = f.hasPermission(uuid, FactionPermission.KICK);
        boolean canColor = f.hasPermission(uuid, FactionPermission.CHANGE_COLOR);

        FactionColor fColor = getColor(f);
        TagResolver fRes = factionResolvers(f, uuid, fc, fColor);

        Map<Integer, UUID> memberSlots = new HashMap<>();
        Map<Integer, String> actionSlots = new HashMap<>();
        FraksiGuiHolder holder = new FraksiGuiHolder(uuid, f.id(), memberSlots, actionSlots);
        Inventory inv = Bukkit.createInventory(holder, 45,
                fc.title("main", "<gold><bold>Faction: <faction></bold></gold>", fRes));
        holder.setInventory(inv);
        fillBorder45(inv);

        inv.setItem(4, fc.item(Material.NETHER_STAR, "main.info",
                "<faction_colored>",
                List.of(
                        "<gray>Leader: <yellow><leader></yellow></gray>",
                        "<gray>Members: <white><members>/<max_members></white></gray>",
                        "<gray>Allies: <aqua><allies></aqua></gray>",
                        "<gray>Color: <color_name></gray>",
                        "<gray>Total Bounty: <gold><total_bounty></gold></gray>",
                        "<gray>Your Role: <role></gray>"
                ), fRes));

        List<Map.Entry<UUID, String>> sorted = new ArrayList<>(f.members().entrySet());
        sorted.sort(Comparator.<Map.Entry<UUID, String>, Boolean>comparing(e -> !f.isLeader(e.getKey()))
                .thenComparingInt(e -> f.customRoleOf(e.getKey()) != null ? 0 : 1)
                .thenComparingInt(e -> -bountyManager.getBounty(e.getKey()))
                .thenComparing(e -> e.getValue().toLowerCase(Locale.ROOT)));

        int limit = Math.min(GRID_SLOTS.length, sorted.size());
        for (int i = 0; i < limit; i++) {
            Map.Entry<UUID, String> entry = sorted.get(i);
            UUID memberUuid = entry.getKey();
            String memberName = GuiConfig.safe(entry.getValue(), "Unknown");
            boolean memberIsLeader = f.isLeader(memberUuid);
            boolean online = Bukkit.getPlayer(memberUuid) != null;
            int memberBounty = bountyManager.getBounty(memberUuid);
            String roleLabel = f.roleNameOf(memberUuid);

            net.kyori.adventure.text.format.NamedTextColor roleColor = memberIsLeader
                    ? net.kyori.adventure.text.format.NamedTextColor.RED
                    : (f.customRoleOf(memberUuid) != null
                    ? net.kyori.adventure.text.format.NamedTextColor.YELLOW
                    : net.kyori.adventure.text.format.NamedTextColor.AQUA);
            Component roleComp = Component.text(roleLabel).color(roleColor);
            Component roleTagComp = Component.text("[" + roleLabel + "]").color(roleColor);
            Component statusComp = Component.text(online ? "Online" : "Offline")
                    .color(online ? net.kyori.adventure.text.format.NamedTextColor.GREEN
                            : net.kyori.adventure.text.format.NamedTextColor.GRAY);

            boolean canManageThis = isLeader && !memberIsLeader;
            boolean canKickThis = !memberIsLeader && !canManageThis && canKick
                    && f.customRoleOf(memberUuid) == null;

            String itemPath = canManageThis ? "main.member-head-manage"
                    : (canKickThis ? "main.member-head-kickable" : "main.member-head");
            List<String> fallbackLore = canManageThis
                    ? List.of("<gray>Role: <role></gray>", "<gray>Bounty: <gold><bounty></gold></gray>",
                            "<gray>Status: <status></gray>", "",
                            "<yellow>Left-Click to cycle role.</yellow>", "<red>Right-Click to kick.</red>")
                    : (canKickThis
                    ? List.of("<gray>Role: <role></gray>", "<gray>Bounty: <gold><bounty></gold></gray>",
                            "<gray>Status: <status></gray>", "", "<red>Right-Click to kick.</red>")
                    : List.of("<gray>Role: <role></gray>", "<gray>Bounty: <gold><bounty></gold></gray>",
                            "<gray>Status: <status></gray>"));

            int slot = GRID_SLOTS[i];
            memberSlots.put(slot, memberUuid);
            inv.setItem(slot, fc.head(memberUuid, itemPath,
                    "<role_tag> <white><bold><player></bold></white>", fallbackLore,
                    Placeholder.unparsed("player", memberName),
                    Placeholder.component("role", roleComp),
                    Placeholder.component("role_tag", roleTagComp),
                    Placeholder.unparsed("bounty", String.valueOf(memberBounty)),
                    Placeholder.component("status", statusComp)));
        }

        // Build symmetrical bottom action bar (no Disband, no Close).
        List<Map.Entry<String, ItemStack>> buttons = new ArrayList<>();
        if (canInvite) {
            buttons.add(Map.entry("invite", fc.item(Material.LIME_DYE, "main.invite",
                    "<green><bold>Invite</bold></green>",
                    List.of("<gray>Invite an online player.</gray>"), fRes)));
        }
        if (fc.allyEnabled()) {
            buttons.add(Map.entry("allies", fc.item(Material.SHIELD, "main.allies",
                    "<aqua><bold>Allies</bold></aqua>",
                    List.of("<gray>Manage allied factions and requests.</gray>",
                            "<gray>Current: <aqua><allies>/<max_allies></aqua></gray>"), fRes)));
        }
        buttons.add(Map.entry("top", fc.item(Material.GOLD_INGOT, "main.top",
                "<gold><bold>Top Factions</bold></gold>",
                List.of("<gray>View highest total bounty factions.</gray>"), fRes)));
        if (canColor) {
            buttons.add(Map.entry("color", fc.item(fColor.icon(), "main.color",
                    "<light_purple><bold>Faction Color</bold></light_purple>",
                    List.of("<gray>Current: <color_name></gray>",
                            "<gray>Changes nametag & scoreboard color.</gray>"), fRes)));
        }
        if (isLeader) {
            buttons.add(Map.entry("roles", fc.item(Material.BOOK, "main.roles",
                    "<yellow><bold>Custom Roles</bold></yellow>",
                    List.of("<gray>Create roles and toggle permissions.</gray>",
                            "<gray>Roles: <yellow><role_count>/<max_roles></yellow></gray>"), fRes)));
        } else {
            buttons.add(Map.entry("leave", fc.item(Material.DARK_OAK_DOOR, "main.leave",
                    "<red><bold>Leave Faction</bold></red>",
                    List.of("<gray>Leave this faction.</gray>", "<yellow>Click to leave.</yellow>"), fRes)));
        }

        int[] layout = bottomSlotsFor(buttons.size());
        for (int i = 0; i < buttons.size() && i < layout.length; i++) {
            int slot = layout[i];
            actionSlots.put(slot, buttons.get(i).getKey());
            inv.setItem(slot, buttons.get(i).getValue());
        }

        player.openInventory(inv);
    }

    // ------------------------------------------------------------------ Invite Picker GUI

    public void openInviteGui(Player leader) {
        FactionConfig fc = cfg();
        Fraksi f = getFraksiByPlayer(leader.getUniqueId());
        if (f == null) {
            plugin.messages().send(leader, "fraksi-no-faction");
            return;
        }
        if (!f.hasPermission(leader.getUniqueId(), FactionPermission.INVITE)) {
            plugin.messages().send(leader, "fraksi-no-permission");
            playSound(leader, fc.errorSound());
            return;
        }
        if (f.size() >= f.maxMembers()) {
            plugin.messages().send(leader, "fraksi-full",
                    Placeholder.unparsed("max", String.valueOf(f.maxMembers())));
            playSound(leader, fc.errorSound());
            return;
        }

        TagResolver fRes = factionResolvers(f, leader.getUniqueId(), fc, getColor(f));
        Map<Integer, UUID> targetSlots = new HashMap<>();
        FraksiInviteGuiHolder holder = new FraksiInviteGuiHolder(leader.getUniqueId(), f.id(), targetSlots);
        Inventory inv = Bukkit.createInventory(holder, 45,
                fc.title("invite", "<gold><bold>Invite Member</bold></gold>", fRes));
        holder.setInventory(inv);
        fillBorder45(inv);

        inv.setItem(4, fc.item(Material.PAPER, "invite.header",
                "<gold><bold>Invite Member</bold></gold>",
                List.of("<gray>Click a player to send an invite.</gray>"), fRes));

        int idx = 0;
        for (Player candidate : Bukkit.getOnlinePlayers()) {
            if (candidate.equals(leader) || getFraksiByPlayer(candidate.getUniqueId()) != null) {
                continue;
            }
            if (idx >= GRID_SLOTS.length) {
                break;
            }
            int slot = GRID_SLOTS[idx++];
            targetSlots.put(slot, candidate.getUniqueId());
            inv.setItem(slot, fc.head(candidate.getUniqueId(), "invite.candidate-head",
                    "<white><bold><player></bold></white>",
                    List.of("<gray>Bounty: <gold><bounty></gold></gray>", "<green>Click to invite.</green>"),
                    Placeholder.unparsed("player", candidate.getName()),
                    Placeholder.unparsed("bounty", String.valueOf(bountyManager.getBounty(candidate.getUniqueId())))));
        }

        if (idx == 0) {
            inv.setItem(22, fc.item(Material.PAPER, "invite.empty",
                    "<yellow><bold>No Players Available</bold></yellow>",
                    List.of("<gray>No online players without a faction.</gray>"), fRes));
        }

        inv.setItem(BACK_CENTER_SLOT, fc.item(Material.DARK_OAK_DOOR, "invite.back",
                "<yellow><bold>Back</bold></yellow>",
                List.of("<gray>Return to faction menu.</gray>"), fRes));
        leader.openInventory(inv);
    }

    // ------------------------------------------------------------------ Allies GUIs

    public void openAllyGui(Player player) {
        FactionConfig fc = cfg();
        if (!fc.allyEnabled()) {
            plugin.messages().send(player, "fraksi-ally-disabled");
            return;
        }
        Fraksi f = getFraksiByPlayer(player.getUniqueId());
        if (f == null) {
            plugin.messages().send(player, "fraksi-no-faction");
            return;
        }
        cleanExpiredAllyRequests(f.id());
        Map<Integer, Long> requests = pendingAllyRequests.getOrDefault(f.id(), Map.of());

        Map<Integer, Integer> allySlots = new HashMap<>();
        Map<Integer, Integer> requestSlots = new HashMap<>();
        FraksiAllyGuiHolder holder = new FraksiAllyGuiHolder(
                player.getUniqueId(), f.id(), FraksiAllyGuiHolder.Mode.MAIN,
                allySlots, requestSlots, Map.of());
        Inventory inv = Bukkit.createInventory(holder, 45,
                fc.title("ally", "<gold><bold>Faction Allies</bold></gold>"));
        holder.setInventory(inv);
        fillBorder45(inv);

        inv.setItem(4, fc.item(Material.SHIELD, "ally.header",
                "<aqua><bold>Faction Allies</bold></aqua>",
                List.of("<gray>Allies: <aqua><allies>/<max_allies></aqua></gray>",
                        "<gray>Pending Requests: <yellow><requests></yellow></gray>"),
                Placeholder.unparsed("allies", String.valueOf(f.allies().size())),
                Placeholder.unparsed("max_allies", String.valueOf(fc.maxAllies())),
                Placeholder.unparsed("requests", String.valueOf(requests.size()))));

        int idx = 0;
        for (Integer allyId : f.allies()) {
            if (idx >= GRID_SLOTS.length) {
                break;
            }
            Fraksi ally = byId.get(allyId);
            if (ally == null) {
                continue;
            }
            int slot = GRID_SLOTS[idx++];
            allySlots.put(slot, ally.id());
            inv.setItem(slot, fc.head(ally.leaderUuid(), "ally.ally-item",
                    "<faction_colored>",
                    List.of("<gray>Leader: <white><leader></white></gray>",
                            "<gray>Members: <yellow><members>/<max_members></yellow></gray>",
                            "<gray>Total Bounty: <gold><total_bounty></gold></gray>",
                            "<red>Right-Click to remove ally.</red>"),
                    simpleFactionResolvers(ally)));
        }
        for (Integer senderId : requests.keySet()) {
            if (idx >= GRID_SLOTS.length) {
                break;
            }
            Fraksi sender = byId.get(senderId);
            if (sender == null || f.isAlly(senderId)) {
                continue;
            }
            int slot = GRID_SLOTS[idx++];
            requestSlots.put(slot, sender.id());
            inv.setItem(slot, fc.head(sender.leaderUuid(), "ally.request-item",
                    "<yellow>[Request]</yellow> <faction_colored>",
                    List.of("<gray>Leader: <white><leader></white></gray>",
                            "<gray>Total Bounty: <gold><total_bounty></gold></gray>",
                            "<green>Left-Click to accept.</green>",
                            "<red>Right-Click to decline.</red>"),
                    simpleFactionResolvers(sender)));
        }

        if (idx == 0) {
            inv.setItem(22, fc.item(Material.PAPER, "ally.empty",
                    "<gray><bold>No Allies or Requests</bold></gray>",
                    List.of("<gray>Send an ally request to team up.</gray>")));
        }

        boolean canManage = f.hasPermission(player.getUniqueId(), FactionPermission.MANAGE_ALLY);
        if (canManage) {
            inv.setItem(ALLY_SEND_SLOT, fc.item(Material.LIME_DYE, "ally.send-button",
                    "<green><bold>Send Ally Request</bold></green>",
                    List.of("<gray>Request an alliance with another faction.</gray>")));
            inv.setItem(ALLY_BACK_SLOT, fc.item(Material.DARK_OAK_DOOR, "ally.back",
                    "<yellow><bold>Back</bold></yellow>",
                    List.of("<gray>Return to previous menu.</gray>")));
        } else {
            inv.setItem(BACK_CENTER_SLOT, fc.item(Material.DARK_OAK_DOOR, "ally.back",
                    "<yellow><bold>Back</bold></yellow>",
                    List.of("<gray>Return to previous menu.</gray>")));
        }
        player.openInventory(inv);
    }

    public void openAllySendGui(Player player) {
        FactionConfig fc = cfg();
        Fraksi f = getFraksiByPlayer(player.getUniqueId());
        if (f == null) {
            plugin.messages().send(player, "fraksi-no-faction");
            return;
        }
        if (!f.hasPermission(player.getUniqueId(), FactionPermission.MANAGE_ALLY)) {
            plugin.messages().send(player, "fraksi-no-permission");
            playSound(player, fc.errorSound());
            return;
        }

        Map<Integer, Integer> targetSlots = new HashMap<>();
        FraksiAllyGuiHolder holder = new FraksiAllyGuiHolder(
                player.getUniqueId(), f.id(), FraksiAllyGuiHolder.Mode.SEND,
                Map.of(), Map.of(), targetSlots);
        Inventory inv = Bukkit.createInventory(holder, 45,
                fc.title("ally-send", "<gold><bold>Request Ally</bold></gold>"));
        holder.setInventory(inv);
        fillBorder45(inv);

        inv.setItem(4, fc.item(Material.SHIELD, "ally.send-button",
                "<green><bold>Send Ally Request</bold></green>",
                List.of("<gray>Request an alliance with another faction.</gray>")));

        int idx = 0;
        for (Fraksi other : getSortedByBounty()) {
            if (other.id() == f.id() || f.isAlly(other.id())) {
                continue;
            }
            if (idx >= GRID_SLOTS.length) {
                break;
            }
            int slot = GRID_SLOTS[idx++];
            targetSlots.put(slot, other.id());
            inv.setItem(slot, fc.head(other.leaderUuid(), "ally.target-item",
                    "<faction_colored>",
                    List.of("<gray>Leader: <white><leader></white></gray>",
                            "<gray>Members: <yellow><members>/<max_members></yellow></gray>",
                            "<gray>Total Bounty: <gold><total_bounty></gold></gray>",
                            "<green>Click to send ally request.</green>"),
                    simpleFactionResolvers(other)));
        }

        if (idx == 0) {
            inv.setItem(22, fc.item(Material.PAPER, "ally.target-empty",
                    "<gray><bold>No Factions Available</bold></gray>",
                    List.of("<gray>No other eligible factions found.</gray>")));
        }

        inv.setItem(BACK_CENTER_SLOT, fc.item(Material.DARK_OAK_DOOR, "ally.back",
                "<yellow><bold>Back</bold></yellow>",
                List.of("<gray>Return to previous menu.</gray>")));
        player.openInventory(inv);
    }

    // ------------------------------------------------------------------ Custom Roles GUIs

    public void openRolesGui(Player leader) {
        FactionConfig fc = cfg();
        Fraksi f = getFraksiByPlayer(leader.getUniqueId());
        if (f == null) {
            plugin.messages().send(leader, "fraksi-no-faction");
            return;
        }
        if (!f.isLeader(leader.getUniqueId())) {
            plugin.messages().send(leader, "fraksi-leader-only");
            playSound(leader, fc.errorSound());
            return;
        }

        Map<Integer, Integer> roleSlots = new HashMap<>();
        FraksiRolesGuiHolder holder = new FraksiRolesGuiHolder(leader.getUniqueId(), f.id(), roleSlots);
        Inventory inv = Bukkit.createInventory(holder, 45,
                fc.title("roles", "<gold><bold>Custom Roles</bold></gold>"));
        holder.setInventory(inv);
        fillBorder45(inv);

        inv.setItem(4, fc.item(Material.BOOK, "roles.header",
                "<yellow><bold>Custom Roles</bold></yellow>",
                List.of("<gray>Roles: <yellow><role_count>/<max_roles></yellow></gray>",
                        "<gray>Click a role to edit permissions.</gray>"),
                Placeholder.unparsed("role_count", String.valueOf(f.roles().size())),
                Placeholder.unparsed("max_roles", String.valueOf(fc.maxCustomRoles()))));

        List<FactionRole> sorted = new ArrayList<>(f.roles().values());
        sorted.sort(Comparator.comparing(r -> r.name().toLowerCase(Locale.ROOT)));

        int idx = 0;
        for (FactionRole role : sorted) {
            if (idx >= GRID_SLOTS.length) {
                break;
            }
            int slot = GRID_SLOTS[idx++];
            roleSlots.put(slot, role.id());
            inv.setItem(slot, fc.item(Material.NAME_TAG, "roles.role-item",
                    "<gold><bold><role></bold></gold>",
                    List.of("<gray>Members: <white><assigned></white></gray>",
                            "<gray>Permissions: <aqua><perm_count></aqua></gray>",
                            "<green>Left-Click to edit permissions.</green>",
                            "<red>Shift-Right-Click to delete.</red>"),
                    Placeholder.unparsed("role", role.name()),
                    Placeholder.unparsed("assigned", String.valueOf(f.countMembersWithRole(role.id()))),
                    Placeholder.unparsed("perm_count", String.valueOf(role.permissions().size()))));
        }

        if (idx == 0) {
            inv.setItem(22, fc.item(Material.PAPER, "roles.empty",
                    "<gray><bold>No Custom Roles</bold></gray>",
                    List.of("<gray>Click Create Role to add one.</gray>")));
        }

        inv.setItem(ROLE_CREATE_SLOT, fc.item(Material.LIME_DYE, "roles.create-button",
                "<green><bold>Create Role</bold></green>",
                List.of("<gray>Type the new role name in chat.</gray>")));
        inv.setItem(ROLE_BACK_SLOT, fc.item(Material.DARK_OAK_DOOR, "roles.back",
                "<yellow><bold>Back</bold></yellow>",
                List.of("<gray>Return to previous menu.</gray>")));
        leader.openInventory(inv);
    }

    public void openRoleEditGui(Player leader, int roleId) {
        FactionConfig fc = cfg();
        Fraksi f = getFraksiByPlayer(leader.getUniqueId());
        if (f == null || !f.isLeader(leader.getUniqueId())) {
            plugin.messages().send(leader, "fraksi-leader-only");
            return;
        }
        FactionRole role = f.roles().get(roleId);
        if (role == null) {
            openRolesGui(leader);
            return;
        }

        Map<Integer, FactionPermission> permSlots = new HashMap<>();
        FraksiRoleEditGuiHolder holder = new FraksiRoleEditGuiHolder(leader.getUniqueId(), f.id(), roleId, permSlots);
        Inventory inv = Bukkit.createInventory(holder, 27,
                fc.title("role-edit", "<gold><bold>Role: <role></bold></gold>",
                        Placeholder.unparsed("role", role.name())));
        holder.setInventory(inv);
        fillBorder27(inv);

        inv.setItem(4, fc.item(Material.NAME_TAG, "roles.edit-header",
                "<gold><bold>Edit Role: <role></bold></gold>",
                List.of("<gray>Click permissions below to toggle.</gray>"),
                Placeholder.unparsed("role", role.name())));

        FactionPermission[] perms = FactionPermission.values();
        for (int i = 0; i < perms.length && i < ROLE_PERM_SLOTS.length; i++) {
            FactionPermission perm = perms[i];
            boolean on = role.has(perm);
            int slot = ROLE_PERM_SLOTS[i];
            permSlots.put(slot, perm);
            inv.setItem(slot, fc.item(
                    on ? Material.LIME_CONCRETE : Material.RED_CONCRETE,
                    on ? "roles.perm-on" : "roles.perm-off",
                    on ? "<green><bold><permission></bold></green>" : "<red><bold><permission></bold></red>",
                    List.of(on ? "<gray>Status: <green>Enabled</green></gray>" : "<gray>Status: <red>Disabled</red></gray>",
                            on ? "<yellow>Click to disable.</yellow>" : "<yellow>Click to enable.</yellow>"),
                    Placeholder.unparsed("permission", perm.label())));
        }

        inv.setItem(ROLE_EDIT_BACK_SLOT, fc.item(Material.DARK_OAK_DOOR, "roles.back",
                "<yellow><bold>Back</bold></yellow>",
                List.of("<gray>Return to previous menu.</gray>")));
        inv.setItem(ROLE_EDIT_DELETE_SLOT, fc.item(Material.BARRIER, "roles.delete-role",
                "<red><bold>Delete Role</bold></red>",
                List.of("<gray>Members using it revert to Member.</gray>",
                        "<red>Shift-Click to delete.</red>")));
        leader.openInventory(inv);
    }

    // ------------------------------------------------------------------ Color Picker GUI

    public void openColorGui(Player player) {
        FactionConfig fc = cfg();
        Fraksi f = getFraksiByPlayer(player.getUniqueId());
        if (f == null) {
            plugin.messages().send(player, "fraksi-no-faction");
            return;
        }
        if (!f.hasPermission(player.getUniqueId(), FactionPermission.CHANGE_COLOR)) {
            plugin.messages().send(player, "fraksi-no-permission");
            playSound(player, fc.errorSound());
            return;
        }

        FactionColor current = getColor(f);
        Map<Integer, String> colorSlots = new HashMap<>();
        FraksiColorGuiHolder holder = new FraksiColorGuiHolder(player.getUniqueId(), f.id(), colorSlots);
        Inventory inv = Bukkit.createInventory(holder, 45,
                fc.title("color", "<gold><bold>Faction Color</bold></gold>"));
        holder.setInventory(inv);
        fillBorder45(inv);

        Component currentComp = Component.text(current.displayName()).color(current.textColor());
        inv.setItem(4, fc.item(current.icon(), "color.header",
                "<light_purple><bold>Faction Color</bold></light_purple>",
                List.of("<gray>Current: <color_name></gray>", "<gray>Click a color to apply it.</gray>"),
                Placeholder.component("color_name", currentComp)));

        int idx = 0;
        for (FactionColor option : fc.colors().values()) {
            if (idx >= GRID_SLOTS.length) {
                break;
            }
            int slot = GRID_SLOTS[idx++];
            boolean selected = option.id().equalsIgnoreCase(current.id());
            colorSlots.put(slot, option.id());
            Component preview = Component.text(option.displayName()).color(option.textColor())
                    .decoration(TextDecoration.BOLD, true);
            Component state = selected
                    ? Component.text("Selected").color(net.kyori.adventure.text.format.NamedTextColor.GREEN)
                    : Component.text("Click to select.").color(net.kyori.adventure.text.format.NamedTextColor.YELLOW);

            inv.setItem(slot, fc.item(option.icon(), "color.option",
                    "<color_preview>",
                    List.of("<gray>Applies to nametags & scoreboard.</gray>", "<color_state>"),
                    Placeholder.component("color_preview", preview),
                    Placeholder.component("color_state", state)));
        }

        inv.setItem(BACK_CENTER_SLOT, fc.item(Material.DARK_OAK_DOOR, "color.back",
                "<yellow><bold>Back</bold></yellow>",
                List.of("<gray>Return to faction menu.</gray>")));
        player.openInventory(inv);
    }

    // ------------------------------------------------------------------ Top Bounty Factions GUI

    public void openTopGui(Player player, boolean hasBack) {
        FactionConfig fc = cfg();
        List<Fraksi> ranked = getSortedByBounty();

        FraksiTopGuiHolder holder = new FraksiTopGuiHolder(player.getUniqueId(), hasBack);
        Inventory inv = Bukkit.createInventory(holder, 45,
                fc.title("top", "<gold><bold>Top Factions</bold></gold>"));
        holder.setInventory(inv);
        fillBorder45(inv);

        inv.setItem(4, fc.item(Material.GOLD_INGOT, "top.header",
                "<gold><bold>Top Bounty Factions</bold></gold>",
                List.of("<gray>Total Factions: <yellow><total></yellow></gray>",
                        "<gray>Ranked by combined member bounty.</gray>"),
                Placeholder.unparsed("total", String.valueOf(ranked.size()))));

        if (ranked.isEmpty()) {
            inv.setItem(22, fc.item(Material.PAPER, "top.empty",
                    "<gray><bold>No Factions Yet</bold></gray>",
                    List.of("<gray>Create one at the Faction Master NPC.</gray>")));
        } else {
            int limit = Math.min(GRID_SLOTS.length, ranked.size());
            for (int i = 0; i < limit; i++) {
                Fraksi f = ranked.get(i);
                inv.setItem(GRID_SLOTS[i], fc.head(f.leaderUuid(), "top.entry",
                        "<yellow>#<rank></yellow> <faction_colored>",
                        List.of("<gray>Leader: <white><leader></white></gray>",
                                "<gray>Members: <yellow><members>/<max_members></yellow></gray>",
                                "<gray>Allies: <aqua><allies></aqua></gray>",
                                "<gray>Total Bounty: <gold><total_bounty></gold></gray>"),
                        Placeholder.unparsed("rank", String.valueOf(i + 1)),
                        Placeholder.unparsed("faction", f.name()),
                        Placeholder.component("faction_colored", coloredName(f)),
                        Placeholder.unparsed("leader", f.leaderName()),
                        Placeholder.unparsed("members", String.valueOf(f.size())),
                        Placeholder.unparsed("max_members", String.valueOf(f.maxMembers())),
                        Placeholder.unparsed("allies", String.valueOf(f.allies().size())),
                        Placeholder.unparsed("total_bounty", String.valueOf(getTotalBounty(f)))));
            }
        }

        if (hasBack && getFraksiByPlayer(player.getUniqueId()) != null) {
            inv.setItem(BACK_CENTER_SLOT, fc.item(Material.DARK_OAK_DOOR, "top.back",
                    "<yellow><bold>Back</bold></yellow>",
                    List.of("<gray>Return to faction menu.</gray>")));
        }
        player.openInventory(inv);
    }

    public void sendTopList(CommandSender sender) {
        List<Fraksi> ranked = getSortedByBounty();
        if (ranked.isEmpty()) {
            plugin.messages().send(sender, "fraksi-top-empty");
            return;
        }
        plugin.messages().send(sender, "fraksi-top-header");
        int limit = Math.min(10, ranked.size());
        for (int i = 0; i < limit; i++) {
            Fraksi f = ranked.get(i);
            plugin.messages().sendRaw(sender, "fraksi-top-entry",
                    Placeholder.unparsed("rank", String.valueOf(i + 1)),
                    Placeholder.component("faction_colored", coloredName(f)),
                    Placeholder.unparsed("total_bounty", String.valueOf(getTotalBounty(f))),
                    Placeholder.unparsed("members", String.valueOf(f.size())),
                    Placeholder.unparsed("max_members", String.valueOf(f.maxMembers())));
        }
    }

    // ------------------------------------------------------------------ Actions

    public void upgradeMemberSlots(Player player) {
        FactionConfig fc = cfg();
        if (!fc.upgradeEnabled()) {
            plugin.messages().send(player, "fraksi-upgrade-disabled");
            playSound(player, fc.errorSound());
            return;
        }
        Fraksi f = getFraksiByPlayer(player.getUniqueId());
        if (f == null) {
            plugin.messages().send(player, "fraksi-no-faction");
            return;
        }
        if (!f.hasPermission(player.getUniqueId(), FactionPermission.UPGRADE_SLOTS)) {
            plugin.messages().send(player, "fraksi-no-permission");
            playSound(player, fc.errorSound());
            return;
        }
        if (f.maxMembers() >= fc.maxMembersCap()) {
            plugin.messages().send(player, "fraksi-upgrade-max",
                    Placeholder.unparsed("cap", String.valueOf(fc.maxMembersCap())));
            playSound(player, fc.errorSound());
            return;
        }
        int cost = getEffectiveUpgradeCost(player);
        if (countInventoryGold(player) < cost || !deductInventoryGold(player, cost)) {
            plugin.messages().send(player, "fraksi-upgrade-no-gold",
                    Placeholder.unparsed("cost", String.valueOf(cost)));
            playSound(player, fc.errorSound());
            return;
        }
        int nextMax = Math.min(fc.maxMembersCap(), f.maxMembers() + fc.slotsPerUpgrade());
        f.setMaxMembers(nextMax);
        storage.updateMaxMembers(f.id(), nextMax);

        playSound(player, fc.upgradeSound());
        plugin.messages().send(player, "fraksi-upgrade-success",
                Placeholder.unparsed("max_members", String.valueOf(nextMax)),
                Placeholder.unparsed("cost", String.valueOf(cost)));
        broadcast(f, player.getUniqueId(), "fraksi-upgrade-broadcast",
                Placeholder.unparsed("player", player.getName()),
                Placeholder.unparsed("max_members", String.valueOf(nextMax)));
    }

    public void invitePlayer(Player leader, Player target) {
        FactionConfig fc = cfg();
        if (!fc.enabled()) {
            plugin.messages().send(leader, "fraksi-disabled");
            return;
        }
        Fraksi f = getFraksiByPlayer(leader.getUniqueId());
        if (f == null) {
            plugin.messages().send(leader, "fraksi-no-faction");
            return;
        }
        if (!f.hasPermission(leader.getUniqueId(), FactionPermission.INVITE)) {
            plugin.messages().send(leader, "fraksi-no-permission");
            playSound(leader, fc.errorSound());
            return;
        }
        if (f.size() >= f.maxMembers()) {
            plugin.messages().send(leader, "fraksi-full",
                    Placeholder.unparsed("max", String.valueOf(f.maxMembers())));
            playSound(leader, fc.errorSound());
            return;
        }
        if (getFraksiByPlayer(target.getUniqueId()) != null) {
            plugin.messages().send(leader, "fraksi-target-in-faction",
                    Placeholder.unparsed("player", target.getName()));
            playSound(leader, fc.errorSound());
            return;
        }

        long expiresAt = System.currentTimeMillis() + fc.inviteExpireSeconds() * 1000L;
        pendingInvites.put(target.getUniqueId(), new PendingInvite(f.id(), leader.getName(), expiresAt));

        plugin.messages().send(leader, "fraksi-invite-sent",
                Placeholder.unparsed("player", target.getName()),
                Placeholder.unparsed("faction", f.name()));
        playSound(leader, fc.inviteSound());
        plugin.messages().send(target, "fraksi-invite-received",
                Placeholder.unparsed("inviter", leader.getName()),
                Placeholder.unparsed("faction", f.name()));
        playSound(target, fc.inviteSound());
    }

    public void acceptInvite(Player player) {
        FactionConfig fc = cfg();
        if (!fc.enabled()) {
            plugin.messages().send(player, "fraksi-disabled");
            return;
        }
        UUID uuid = player.getUniqueId();
        if (getFraksiByPlayer(uuid) != null) {
            pendingInvites.remove(uuid);
            plugin.messages().send(player, "fraksi-already-in");
            return;
        }
        PendingInvite inv = pendingInvites.remove(uuid);
        if (inv == null || System.currentTimeMillis() > inv.expiresAt()) {
            plugin.messages().send(player, "fraksi-no-invite");
            return;
        }
        Fraksi f = byId.get(inv.fraksiId());
        if (f == null) {
            plugin.messages().send(player, "fraksi-no-invite");
            return;
        }
        if (f.size() >= f.maxMembers()) {
            plugin.messages().send(player, "fraksi-full",
                    Placeholder.unparsed("max", String.valueOf(f.maxMembers())));
            return;
        }

        if (!storage.addMember(f.id(), uuid, player.getName(), System.currentTimeMillis())) {
            return;
        }
        f.members().put(uuid, player.getName());
        playerToFraksi.put(uuid, f.id());

        plugin.messages().send(player, "fraksi-joined", Placeholder.unparsed("faction", f.name()));
        broadcast(f, uuid, "fraksi-member-joined", Placeholder.unparsed("player", player.getName()));
        playSound(player, fc.joinSound());
        notifyDisplayRefreshAll();
    }

    public void denyInvite(Player player) {
        PendingInvite inv = pendingInvites.remove(player.getUniqueId());
        if (inv == null || System.currentTimeMillis() > inv.expiresAt()) {
            plugin.messages().send(player, "fraksi-no-invite");
            return;
        }
        plugin.messages().send(player, "fraksi-invite-denied");
    }

    public void kickMember(Player actor, UUID targetUuid, String fallbackName) {
        FactionConfig fc = cfg();
        Fraksi f = getFraksiByPlayer(actor.getUniqueId());
        if (f == null) {
            plugin.messages().send(actor, "fraksi-no-faction");
            return;
        }
        boolean isLeader = f.isLeader(actor.getUniqueId());
        if (!isLeader && !f.hasPermission(actor.getUniqueId(), FactionPermission.KICK)) {
            plugin.messages().send(actor, "fraksi-no-permission");
            playSound(actor, fc.errorSound());
            return;
        }
        if (f.isLeader(targetUuid) || !f.isMember(targetUuid)) {
            return;
        }
        // Custom role holders with KICK can only kick regular members (not other custom roles).
        if (!isLeader && f.customRoleOf(targetUuid) != null) {
            plugin.messages().send(actor, "fraksi-no-permission");
            playSound(actor, fc.errorSound());
            return;
        }

        String name = f.members().remove(targetUuid);
        if (name == null) {
            name = fallbackName;
        }
        f.memberRoles().remove(targetUuid);
        playerToFraksi.remove(targetUuid);
        storage.removeMember(targetUuid);

        plugin.messages().send(actor, "fraksi-kicked-sender", Placeholder.unparsed("player", name));
        playSound(actor, fc.kickSound());
        Player onlineTarget = Bukkit.getPlayer(targetUuid);
        if (onlineTarget != null && onlineTarget.isOnline()) {
            plugin.messages().send(onlineTarget, "fraksi-kicked-target",
                    Placeholder.unparsed("faction", f.name()));
            playSound(onlineTarget, fc.kickSound());
        }
        notifyDisplayRefreshAll();
    }

    public void leaveFraksi(Player player) {
        FactionConfig fc = cfg();
        UUID uuid = player.getUniqueId();
        Fraksi f = getFraksiByPlayer(uuid);
        if (f == null) {
            plugin.messages().send(player, "fraksi-no-faction");
            return;
        }
        if (f.isLeader(uuid)) {
            plugin.messages().send(player, "fraksi-leader-cannot-leave");
            return;
        }

        f.members().remove(uuid);
        f.memberRoles().remove(uuid);
        playerToFraksi.remove(uuid);
        storage.removeMember(uuid);

        plugin.messages().send(player, "fraksi-left", Placeholder.unparsed("faction", f.name()));
        playSound(player, fc.leaveSound());
        broadcast(f, uuid, "fraksi-member-left", Placeholder.unparsed("player", player.getName()));
        notifyDisplayRefreshAll();
    }

    public void disbandFraksi(Player leader) {
        FactionConfig fc = cfg();
        Fraksi f = getFraksiByPlayer(leader.getUniqueId());
        if (f == null) {
            plugin.messages().send(leader, "fraksi-no-faction");
            return;
        }
        if (!f.isLeader(leader.getUniqueId())) {
            plugin.messages().send(leader, "fraksi-leader-only");
            return;
        }

        String name = f.name();
        byId.remove(f.id());
        nameToId.remove(name.toLowerCase(Locale.ROOT));
        pendingAllyRequests.remove(f.id());
        for (Integer allyId : new ArrayList<>(f.allies())) {
            Fraksi ally = byId.get(allyId);
            if (ally != null) {
                ally.allies().remove(f.id());
            }
        }
        for (UUID memberUuid : f.members().keySet()) {
            playerToFraksi.remove(memberUuid);
            if (!memberUuid.equals(leader.getUniqueId())) {
                Player online = Bukkit.getPlayer(memberUuid);
                if (online != null && online.isOnline()) {
                    plugin.messages().send(online, "fraksi-disbanded-broadcast",
                            Placeholder.unparsed("faction", name));
                    playSound(online, fc.disbandSound());
                }
            }
        }
        storage.deleteFraksi(f.id());
        plugin.messages().send(leader, "fraksi-disbanded", Placeholder.unparsed("faction", name));
        playSound(leader, fc.disbandSound());
        notifyDisplayRefreshAll();
    }

    // ------------------------------------------------------------------ Ally Actions

    public void sendAllyRequest(Player actor, Fraksi target) {
        FactionConfig fc = cfg();
        if (!fc.allyEnabled()) {
            plugin.messages().send(actor, "fraksi-ally-disabled");
            return;
        }
        Fraksi self = getFraksiByPlayer(actor.getUniqueId());
        if (self == null) {
            plugin.messages().send(actor, "fraksi-no-faction");
            return;
        }
        if (!self.hasPermission(actor.getUniqueId(), FactionPermission.MANAGE_ALLY)) {
            plugin.messages().send(actor, "fraksi-no-permission");
            playSound(actor, fc.errorSound());
            return;
        }
        if (target == null) {
            plugin.messages().send(actor, "fraksi-ally-not-found", Placeholder.unparsed("faction", "?"));
            return;
        }
        if (target.id() == self.id()) {
            plugin.messages().send(actor, "fraksi-ally-self");
            playSound(actor, fc.errorSound());
            return;
        }
        if (self.isAlly(target.id())) {
            plugin.messages().send(actor, "fraksi-ally-already", Placeholder.unparsed("faction", target.name()));
            playSound(actor, fc.errorSound());
            return;
        }
        if (self.allies().size() >= fc.maxAllies()) {
            plugin.messages().send(actor, "fraksi-ally-max-self", Placeholder.unparsed("max", String.valueOf(fc.maxAllies())));
            playSound(actor, fc.errorSound());
            return;
        }
        if (target.allies().size() >= fc.maxAllies()) {
            plugin.messages().send(actor, "fraksi-ally-max-other",
                    Placeholder.unparsed("faction", target.name()),
                    Placeholder.unparsed("max", String.valueOf(fc.maxAllies())));
            playSound(actor, fc.errorSound());
            return;
        }

        // If target already sent us a request, accept immediately!
        cleanExpiredAllyRequests(self.id());
        Map<Integer, Long> incoming = pendingAllyRequests.get(self.id());
        if (incoming != null && incoming.containsKey(target.id())) {
            acceptAllyRequest(actor, target);
            return;
        }

        long expiresAt = System.currentTimeMillis() + fc.allyRequestExpireSeconds() * 1000L;
        pendingAllyRequests.computeIfAbsent(target.id(), k -> new ConcurrentHashMap<>())
                .put(self.id(), expiresAt);

        playSound(actor, fc.allySound());
        plugin.messages().send(actor, "fraksi-ally-sent", Placeholder.unparsed("faction", target.name()));
        broadcast(target, null, "fraksi-ally-received", Placeholder.unparsed("faction", self.name()));
    }

    public void acceptAllyRequest(Player actor, Fraksi sender) {
        FactionConfig fc = cfg();
        Fraksi self = getFraksiByPlayer(actor.getUniqueId());
        if (self == null) {
            plugin.messages().send(actor, "fraksi-no-faction");
            return;
        }
        if (!self.hasPermission(actor.getUniqueId(), FactionPermission.MANAGE_ALLY)) {
            plugin.messages().send(actor, "fraksi-no-permission");
            playSound(actor, fc.errorSound());
            return;
        }
        cleanExpiredAllyRequests(self.id());
        Map<Integer, Long> incoming = pendingAllyRequests.get(self.id());
        if (sender == null || incoming == null || incoming.remove(sender.id()) == null) {
            plugin.messages().send(actor, "fraksi-ally-no-request",
                    Placeholder.unparsed("faction", sender != null ? sender.name() : "?"));
            playSound(actor, fc.errorSound());
            return;
        }
        if (self.allies().size() >= fc.maxAllies()) {
            plugin.messages().send(actor, "fraksi-ally-max-self", Placeholder.unparsed("max", String.valueOf(fc.maxAllies())));
            playSound(actor, fc.errorSound());
            return;
        }
        if (sender.allies().size() >= fc.maxAllies()) {
            plugin.messages().send(actor, "fraksi-ally-max-other",
                    Placeholder.unparsed("faction", sender.name()),
                    Placeholder.unparsed("max", String.valueOf(fc.maxAllies())));
            playSound(actor, fc.errorSound());
            return;
        }

        storage.addAlly(self.id(), sender.id(), System.currentTimeMillis());
        self.allies().add(sender.id());
        sender.allies().add(self.id());

        playSound(actor, fc.allySound());
        broadcast(self, null, "fraksi-ally-accepted", Placeholder.unparsed("faction", sender.name()));
        broadcast(sender, null, "fraksi-ally-accepted", Placeholder.unparsed("faction", self.name()));
    }

    public void denyAllyRequest(Player actor, Fraksi sender) {
        FactionConfig fc = cfg();
        Fraksi self = getFraksiByPlayer(actor.getUniqueId());
        if (self == null) {
            plugin.messages().send(actor, "fraksi-no-faction");
            return;
        }
        if (!self.hasPermission(actor.getUniqueId(), FactionPermission.MANAGE_ALLY)) {
            plugin.messages().send(actor, "fraksi-no-permission");
            playSound(actor, fc.errorSound());
            return;
        }
        Map<Integer, Long> incoming = pendingAllyRequests.get(self.id());
        if (sender == null || incoming == null || incoming.remove(sender.id()) == null) {
            plugin.messages().send(actor, "fraksi-ally-no-request",
                    Placeholder.unparsed("faction", sender != null ? sender.name() : "?"));
            return;
        }
        playSound(actor, fc.clickSound());
        plugin.messages().send(actor, "fraksi-ally-denied", Placeholder.unparsed("faction", sender.name()));
    }

    public void removeAlly(Player actor, Fraksi other) {
        FactionConfig fc = cfg();
        Fraksi self = getFraksiByPlayer(actor.getUniqueId());
        if (self == null) {
            plugin.messages().send(actor, "fraksi-no-faction");
            return;
        }
        if (!self.hasPermission(actor.getUniqueId(), FactionPermission.MANAGE_ALLY)) {
            plugin.messages().send(actor, "fraksi-no-permission");
            playSound(actor, fc.errorSound());
            return;
        }
        if (other == null || !self.isAlly(other.id())) {
            plugin.messages().send(actor, "fraksi-ally-not-allied",
                    Placeholder.unparsed("faction", other != null ? other.name() : "?"));
            return;
        }
        storage.removeAlly(self.id(), other.id());
        self.allies().remove(other.id());
        other.allies().remove(self.id());

        playSound(actor, fc.clickSound());
        broadcast(self, null, "fraksi-ally-removed", Placeholder.unparsed("faction", other.name()));
        broadcast(other, null, "fraksi-ally-removed", Placeholder.unparsed("faction", self.name()));
    }

    // ------------------------------------------------------------------ Role & Color Actions

    public void startCreateRolePrompt(Player leader) {
        FactionConfig fc = cfg();
        Fraksi f = getFraksiByPlayer(leader.getUniqueId());
        if (f == null || !f.isLeader(leader.getUniqueId())) {
            plugin.messages().send(leader, "fraksi-leader-only");
            return;
        }
        if (f.roles().size() >= fc.maxCustomRoles()) {
            plugin.messages().send(leader, "fraksi-role-max",
                    Placeholder.unparsed("max", String.valueOf(fc.maxCustomRoles())));
            playSound(leader, fc.errorSound());
            return;
        }
        pendingRolePrompts.put(leader.getUniqueId(),
                new PendingRolePrompt(f.id(), System.currentTimeMillis() + fc.rolePromptSeconds() * 1000L));
        leader.closeInventory();
        plugin.messages().send(leader, "fraksi-role-prompt",
                Placeholder.unparsed("min", String.valueOf(fc.roleMinNameLength())),
                Placeholder.unparsed("max", String.valueOf(fc.roleMaxNameLength())));
    }

    public void createRole(Player leader, String rawName) {
        FactionConfig fc = cfg();
        Fraksi f = getFraksiByPlayer(leader.getUniqueId());
        if (f == null || !f.isLeader(leader.getUniqueId())) {
            plugin.messages().send(leader, "fraksi-leader-only");
            return;
        }
        String name = rawName == null ? "" : rawName.trim();
        if (name.equalsIgnoreCase("cancel")) {
            plugin.messages().send(leader, "fraksi-role-cancelled");
            playSound(leader, fc.clickSound());
            return;
        }
        if (name.length() < fc.roleMinNameLength()
                || name.length() > fc.roleMaxNameLength()
                || !NAME_PATTERN.matcher(name).matches()
                || name.equalsIgnoreCase("leader")
                || name.equalsIgnoreCase("member")) {
            plugin.messages().send(leader, "fraksi-role-invalid",
                    Placeholder.unparsed("min", String.valueOf(fc.roleMinNameLength())),
                    Placeholder.unparsed("max", String.valueOf(fc.roleMaxNameLength())));
            playSound(leader, fc.errorSound());
            return;
        }
        if (f.roles().size() >= fc.maxCustomRoles()) {
            plugin.messages().send(leader, "fraksi-role-max",
                    Placeholder.unparsed("max", String.valueOf(fc.maxCustomRoles())));
            playSound(leader, fc.errorSound());
            return;
        }
        for (FactionRole existing : f.roles().values()) {
            if (existing.name().equalsIgnoreCase(name)) {
                plugin.messages().send(leader, "fraksi-role-exists", Placeholder.unparsed("role", name));
                playSound(leader, fc.errorSound());
                return;
            }
        }
        long now = System.currentTimeMillis();
        int id = storage.createRole(f.id(), name, EnumSet.noneOf(FactionPermission.class), now);
        if (id < 0) {
            plugin.messages().send(leader, "fraksi-role-exists", Placeholder.unparsed("role", name));
            playSound(leader, fc.errorSound());
            return;
        }
        f.roles().put(id, new FactionRole(id, f.id(), name, EnumSet.noneOf(FactionPermission.class), now));
        playSound(leader, fc.roleSound());
        plugin.messages().send(leader, "fraksi-role-created", Placeholder.unparsed("role", name));
        openRoleEditGui(leader, id);
    }

    public void deleteRole(Player leader, int roleId) {
        FactionConfig fc = cfg();
        Fraksi f = getFraksiByPlayer(leader.getUniqueId());
        if (f == null || !f.isLeader(leader.getUniqueId())) {
            plugin.messages().send(leader, "fraksi-leader-only");
            return;
        }
        FactionRole removed = f.roles().remove(roleId);
        if (removed == null) {
            return;
        }
        f.memberRoles().entrySet().removeIf(e -> e.getValue() == roleId);
        storage.deleteRole(roleId);
        playSound(leader, fc.clickSound());
        plugin.messages().send(leader, "fraksi-role-deleted", Placeholder.unparsed("role", removed.name()));
    }

    public void assignMemberRole(Player leader, UUID targetUuid, String roleName) {
        FactionConfig fc = cfg();
        Fraksi f = getFraksiByPlayer(leader.getUniqueId());
        if (f == null || !f.isLeader(leader.getUniqueId())) {
            plugin.messages().send(leader, "fraksi-leader-only");
            return;
        }
        if (f.isLeader(targetUuid)) {
            plugin.messages().send(leader, "fraksi-role-leader-unchanged");
            return;
        }
        if (!f.isMember(targetUuid)) {
            return;
        }
        String targetName = f.members().getOrDefault(targetUuid, "Unknown");
        if (roleName == null || roleName.equalsIgnoreCase("member") || roleName.equalsIgnoreCase("none")) {
            f.memberRoles().remove(targetUuid);
            storage.setMemberRole(targetUuid, null);
            playSound(leader, fc.roleSound());
            plugin.messages().send(leader, "fraksi-role-assigned",
                    Placeholder.unparsed("player", targetName),
                    Placeholder.unparsed("role", "Member"));
            notifyRoleChange(targetUuid, "Member");
            return;
        }
        FactionRole match = findRoleByName(f, roleName);
        if (match == null) {
            plugin.messages().send(leader, "fraksi-role-not-found", Placeholder.unparsed("role", roleName));
            playSound(leader, fc.errorSound());
            return;
        }
        f.memberRoles().put(targetUuid, match.id());
        storage.setMemberRole(targetUuid, match.id());
        playSound(leader, fc.roleSound());
        plugin.messages().send(leader, "fraksi-role-assigned",
                Placeholder.unparsed("player", targetName),
                Placeholder.unparsed("role", match.name()));
        notifyRoleChange(targetUuid, match.name());
    }

    private void cycleMemberRole(Player leader, Fraksi f, UUID targetUuid) {
        List<FactionRole> sorted = new ArrayList<>(f.roles().values());
        sorted.sort(Comparator.comparing(r -> r.name().toLowerCase(Locale.ROOT)));
        if (sorted.isEmpty()) {
            plugin.messages().send(leader, "fraksi-role-not-found", Placeholder.unparsed("role", "custom"));
            return;
        }
        Integer currentId = f.memberRoles().get(targetUuid);
        Integer nextId = null;
        String nextName = "Member";
        if (currentId == null) {
            nextId = sorted.get(0).id();
            nextName = sorted.get(0).name();
        } else {
            int pos = -1;
            for (int i = 0; i < sorted.size(); i++) {
                if (sorted.get(i).id() == currentId) {
                    pos = i;
                    break;
                }
            }
            if (pos >= 0 && pos + 1 < sorted.size()) {
                nextId = sorted.get(pos + 1).id();
                nextName = sorted.get(pos + 1).name();
            }
        }
        if (nextId == null) {
            f.memberRoles().remove(targetUuid);
        } else {
            f.memberRoles().put(targetUuid, nextId);
        }
        storage.setMemberRole(targetUuid, nextId);
        playSound(leader, cfg().roleSound());
        String targetName = f.members().getOrDefault(targetUuid, "Unknown");
        plugin.messages().send(leader, "fraksi-role-assigned",
                Placeholder.unparsed("player", targetName),
                Placeholder.unparsed("role", nextName));
        notifyRoleChange(targetUuid, nextName);
    }

    public FactionRole findRoleByName(Fraksi f, String rawName) {
        if (f == null || rawName == null) {
            return null;
        }
        for (FactionRole r : f.roles().values()) {
            if (r.name().equalsIgnoreCase(rawName.trim())) {
                return r;
            }
        }
        return null;
    }

    private void notifyRoleChange(UUID targetUuid, String roleName) {
        Player online = Bukkit.getPlayer(targetUuid);
        if (online != null && online.isOnline()) {
            plugin.messages().send(online, "fraksi-role-assigned-target",
                    Placeholder.unparsed("role", roleName));
            notifyDisplayRefresh(online);
        }
    }

    public void setFactionColor(Player player, String colorId) {
        FactionConfig fc = cfg();
        Fraksi f = getFraksiByPlayer(player.getUniqueId());
        if (f == null) {
            plugin.messages().send(player, "fraksi-no-faction");
            return;
        }
        if (!f.hasPermission(player.getUniqueId(), FactionPermission.CHANGE_COLOR)) {
            plugin.messages().send(player, "fraksi-no-permission");
            playSound(player, fc.errorSound());
            return;
        }
        FactionColor color = fc.findColor(colorId);
        if (color == null) {
            plugin.messages().send(player, "fraksi-color-invalid",
                    Placeholder.unparsed("color", GuiConfig.safe(colorId, "?")));
            playSound(player, fc.errorSound());
            return;
        }
        f.setColorId(color.id());
        storage.updateColor(f.id(), color.id());
        playSound(player, fc.colorSound());
        plugin.messages().send(player, "fraksi-color-updated",
                Placeholder.unparsed("color", color.displayName()));
        notifyDisplayRefreshAll();
    }

    // ------------------------------------------------------------------ Creation Prompt

    private void startCreatePrompt(Player player) {
        FactionConfig fc = cfg();
        UUID uuid = player.getUniqueId();
        if (getFraksiByPlayer(uuid) != null) {
            plugin.messages().send(player, "fraksi-already-in");
            player.closeInventory();
            return;
        }
        int bounty = bountyManager.getBounty(uuid);
        if (bounty < fc.minBounty()) {
            plugin.messages().send(player, "fraksi-create-low-bounty",
                    Placeholder.unparsed("min", String.valueOf(fc.minBounty())),
                    Placeholder.unparsed("bounty", String.valueOf(bounty)));
            playSound(player, fc.errorSound());
            return;
        }
        int createCost = getEffectiveCreateCost(player);
        if (countInventoryGold(player) < createCost) {
            plugin.messages().send(player, "fraksi-create-no-gold",
                    Placeholder.unparsed("cost", String.valueOf(createCost)));
            playSound(player, fc.errorSound());
            return;
        }
        pendingNamePrompts.put(uuid, System.currentTimeMillis() + fc.namePromptSeconds() * 1000L);
        player.closeInventory();
        plugin.messages().send(player, "fraksi-name-prompt",
                Placeholder.unparsed("min", String.valueOf(fc.minNameLength())),
                Placeholder.unparsed("max", String.valueOf(fc.maxNameLength())));
    }

    private void finishCreateFraksi(Player player, String rawName) {
        FactionConfig fc = cfg();
        UUID uuid = player.getUniqueId();
        if (rawName.equalsIgnoreCase("cancel")) {
            plugin.messages().send(player, "fraksi-create-cancelled");
            playSound(player, fc.clickSound());
            return;
        }
        String name = rawName.trim();
        if (name.length() < fc.minNameLength()
                || name.length() > fc.maxNameLength()
                || !NAME_PATTERN.matcher(name).matches()) {
            plugin.messages().send(player, "fraksi-name-invalid",
                    Placeholder.unparsed("min", String.valueOf(fc.minNameLength())),
                    Placeholder.unparsed("max", String.valueOf(fc.maxNameLength())));
            playSound(player, fc.errorSound());
            return;
        }
        if (getFraksiByPlayer(uuid) != null) {
            plugin.messages().send(player, "fraksi-already-in");
            playSound(player, fc.errorSound());
            return;
        }
        if (nameToId.containsKey(name.toLowerCase(Locale.ROOT))) {
            plugin.messages().send(player, "fraksi-name-taken", Placeholder.unparsed("faction", name));
            playSound(player, fc.errorSound());
            return;
        }
        int bounty = bountyManager.getBounty(uuid);
        if (bounty < fc.minBounty()) {
            plugin.messages().send(player, "fraksi-create-low-bounty",
                    Placeholder.unparsed("min", String.valueOf(fc.minBounty())),
                    Placeholder.unparsed("bounty", String.valueOf(bounty)));
            playSound(player, fc.errorSound());
            return;
        }
        int cost = getEffectiveCreateCost(player);
        if (countInventoryGold(player) < cost) {
            plugin.messages().send(player, "fraksi-create-no-gold",
                    Placeholder.unparsed("cost", String.valueOf(cost)));
            playSound(player, fc.errorSound());
            return;
        }

        long now = System.currentTimeMillis();
        int id = storage.createFraksi(name, uuid, player.getName(),
                fc.initialMaxMembers(), fc.defaultColorId(), now);
        if (id < 0) {
            plugin.messages().send(player, "fraksi-name-taken", Placeholder.unparsed("faction", name));
            playSound(player, fc.errorSound());
            return;
        }
        if (!deductInventoryGold(player, cost)) {
            storage.deleteFraksi(id);
            plugin.messages().send(player, "fraksi-create-no-gold",
                    Placeholder.unparsed("cost", String.valueOf(cost)));
            playSound(player, fc.errorSound());
            return;
        }

        Fraksi f = new Fraksi(id, name, uuid, now, fc.initialMaxMembers(), fc.defaultColorId());
        f.members().put(uuid, player.getName());
        byId.put(id, f);
        nameToId.put(name.toLowerCase(Locale.ROOT), id);
        playerToFraksi.put(uuid, id);

        playSound(player, fc.createdSound());
        plugin.messages().send(player, "fraksi-created",
                Placeholder.unparsed("faction", name),
                Placeholder.unparsed("cost", String.valueOf(cost)));
        notifyDisplayRefreshAll();
        openMainGui(player, false);
    }

    // ------------------------------------------------------------------ Events

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        Long nameExpiry = pendingNamePrompts.remove(uuid);
        if (nameExpiry != null && System.currentTimeMillis() <= nameExpiry) {
            event.setCancelled(true);
            String text = PLAIN.serialize(event.message()).trim();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    finishCreateFraksi(player, text);
                }
            });
            return;
        }
        PendingRolePrompt rolePrompt = pendingRolePrompts.remove(uuid);
        if (rolePrompt != null && System.currentTimeMillis() <= rolePrompt.expiresAt()) {
            event.setCancelled(true);
            String text = PLAIN.serialize(event.message()).trim();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    createRole(player, text);
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        var holder = event.getView().getTopInventory().getHolder();
        if (holder instanceof FraksiNpcGuiHolder
                || holder instanceof FraksiGuiHolder
                || holder instanceof FraksiInviteGuiHolder
                || holder instanceof FraksiAllyGuiHolder
                || holder instanceof FraksiRolesGuiHolder
                || holder instanceof FraksiRoleEditGuiHolder
                || holder instanceof FraksiColorGuiHolder
                || holder instanceof FraksiTopGuiHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        var holder = event.getView().getTopInventory().getHolder();
        if (!(event.getWhoClicked() instanceof Player player)) {
            if (holder instanceof FraksiNpcGuiHolder
                    || holder instanceof FraksiGuiHolder
                    || holder instanceof FraksiInviteGuiHolder
                    || holder instanceof FraksiAllyGuiHolder
                    || holder instanceof FraksiRolesGuiHolder
                    || holder instanceof FraksiRoleEditGuiHolder
                    || holder instanceof FraksiColorGuiHolder
                    || holder instanceof FraksiTopGuiHolder) {
                event.setCancelled(true);
            }
            return;
        }

        if (holder instanceof FraksiNpcGuiHolder npc) {
            handleNpcClick(event, player, npc);
        } else if (holder instanceof FraksiGuiHolder main) {
            handleMainClick(event, player, main);
        } else if (holder instanceof FraksiInviteGuiHolder invite) {
            handleInviteClick(event, player, invite);
        } else if (holder instanceof FraksiAllyGuiHolder ally) {
            handleAllyClick(event, player, ally);
        } else if (holder instanceof FraksiRolesGuiHolder roles) {
            handleRolesClick(event, player, roles);
        } else if (holder instanceof FraksiRoleEditGuiHolder edit) {
            handleRoleEditClick(event, player, edit);
        } else if (holder instanceof FraksiColorGuiHolder color) {
            handleColorClick(event, player, color);
        } else if (holder instanceof FraksiTopGuiHolder top) {
            handleTopClick(event, player, top);
        }
    }

    private void handleNpcClick(InventoryClickEvent event, Player player, FraksiNpcGuiHolder holder) {
        event.setCancelled(true);
        if (!validViewer(player, holder.owner())) {
            player.closeInventory();
            return;
        }
        int slot = event.getRawSlot();
        Fraksi existing = getFraksiByPlayer(player.getUniqueId());
        FactionConfig fc = cfg();
        if (existing == null) {
            if (slot == NPC_CENTER_SLOT) {
                playSound(player, fc.clickSound());
                startCreatePrompt(player);
            }
            return;
        }
        boolean isLeader = existing.isLeader(player.getUniqueId());
        boolean canUpgrade = fc.upgradeEnabled()
                && (isLeader || existing.hasPermission(player.getUniqueId(), FactionPermission.UPGRADE_SLOTS));
        if (isLeader) {
            if (slot == NPC_LEFT_SLOT) {
                playSound(player, fc.clickSound());
                openMainGui(player, false);
            } else if (slot == NPC_CENTER_SLOT) {
                upgradeMemberSlots(player);
                openNpcGui(player, false);
            } else if (slot == NPC_RIGHT_SLOT) {
                if (event.isShiftClick()) {
                    disbandFraksi(player);
                    player.closeInventory();
                } else {
                    playSound(player, fc.errorSound());
                }
            }
        } else if (canUpgrade) {
            if (slot == NPC_DUAL_LEFT) {
                playSound(player, fc.clickSound());
                openMainGui(player, false);
            } else if (slot == NPC_DUAL_RIGHT) {
                upgradeMemberSlots(player);
                openNpcGui(player, false);
            }
        } else if (slot == NPC_CENTER_SLOT) {
            playSound(player, fc.clickSound());
            openMainGui(player, false);
        }
    }

    private void handleMainClick(InventoryClickEvent event, Player player, FraksiGuiHolder holder) {
        event.setCancelled(true);
        if (!validViewer(player, holder.owner())) {
            player.closeInventory();
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= holder.getInventory().getSize()) {
            return;
        }
        Fraksi f = byId.get(holder.fraksiId());
        if (f == null) {
            player.closeInventory();
            return;
        }
        FactionConfig fc = cfg();
        String action = holder.actionAt(slot);
        if (action != null) {
            playSound(player, fc.clickSound());
            switch (action) {
                case "invite" -> openInviteGui(player);
                case "allies" -> openAllyGui(player);
                case "top" -> openTopGui(player, true);
                case "color" -> openColorGui(player);
                case "roles" -> openRolesGui(player);
                case "leave" -> {
                    leaveFraksi(player);
                    player.closeInventory();
                }
            }
            return;
        }
        UUID targetUuid = holder.memberAt(slot);
        if (targetUuid != null && !f.isLeader(targetUuid)) {
            if (f.isLeader(player.getUniqueId())) {
                if (event.getClick() == ClickType.LEFT) {
                    cycleMemberRole(player, f, targetUuid);
                    openMainGui(player, false);
                } else if (event.getClick() == ClickType.RIGHT) {
                    kickMember(player, targetUuid, f.members().getOrDefault(targetUuid, "Unknown"));
                    openMainGui(player, false);
                }
            } else if (event.getClick() == ClickType.RIGHT
                    && f.hasPermission(player.getUniqueId(), FactionPermission.KICK)
                    && f.customRoleOf(targetUuid) == null) {
                kickMember(player, targetUuid, f.members().getOrDefault(targetUuid, "Unknown"));
                openMainGui(player, false);
            }
        }
    }

    private void handleInviteClick(InventoryClickEvent event, Player leader, FraksiInviteGuiHolder holder) {
        event.setCancelled(true);
        if (!validViewer(leader, holder.owner())) {
            leader.closeInventory();
            return;
        }
        int slot = event.getRawSlot();
        if (slot == BACK_CENTER_SLOT) {
            playSound(leader, cfg().clickSound());
            openMainGui(leader, false);
            return;
        }
        UUID targetUuid = holder.targetAt(slot);
        if (targetUuid != null) {
            Player target = Bukkit.getPlayer(targetUuid);
            if (target != null && target.isOnline()) {
                invitePlayer(leader, target);
            }
            leader.closeInventory();
        }
    }

    private void handleAllyClick(InventoryClickEvent event, Player player, FraksiAllyGuiHolder holder) {
        event.setCancelled(true);
        if (!validViewer(player, holder.owner())) {
            player.closeInventory();
            return;
        }
        int slot = event.getRawSlot();
        Fraksi f = byId.get(holder.fraksiId());
        if (f == null) {
            player.closeInventory();
            return;
        }
        FactionConfig fc = cfg();
        if (holder.mode() == FraksiAllyGuiHolder.Mode.SEND) {
            if (slot == BACK_CENTER_SLOT) {
                playSound(player, fc.clickSound());
                openAllyGui(player);
                return;
            }
            Integer targetId = holder.targetAt(slot);
            if (targetId != null) {
                sendAllyRequest(player, byId.get(targetId));
                openAllyGui(player);
            }
            return;
        }
        boolean canManage = f.hasPermission(player.getUniqueId(), FactionPermission.MANAGE_ALLY);
        if (canManage && slot == ALLY_SEND_SLOT) {
            playSound(player, fc.clickSound());
            openAllySendGui(player);
            return;
        }
        if ((canManage && slot == ALLY_BACK_SLOT) || (!canManage && slot == BACK_CENTER_SLOT)) {
            playSound(player, fc.clickSound());
            openMainGui(player, false);
            return;
        }
        Integer allyId = holder.allyAt(slot);
        if (allyId != null && event.getClick() == ClickType.RIGHT && canManage) {
            removeAlly(player, byId.get(allyId));
            openAllyGui(player);
            return;
        }
        Integer reqId = holder.requestAt(slot);
        if (reqId != null && canManage) {
            if (event.getClick() == ClickType.LEFT) {
                acceptAllyRequest(player, byId.get(reqId));
                openAllyGui(player);
            } else if (event.getClick() == ClickType.RIGHT) {
                denyAllyRequest(player, byId.get(reqId));
                openAllyGui(player);
            }
        }
    }

    private void handleRolesClick(InventoryClickEvent event, Player leader, FraksiRolesGuiHolder holder) {
        event.setCancelled(true);
        if (!validViewer(leader, holder.owner())) {
            leader.closeInventory();
            return;
        }
        int slot = event.getRawSlot();
        if (slot == ROLE_CREATE_SLOT) {
            playSound(leader, cfg().clickSound());
            startCreateRolePrompt(leader);
            return;
        }
        if (slot == ROLE_BACK_SLOT) {
            playSound(leader, cfg().clickSound());
            openMainGui(leader, false);
            return;
        }
        Integer roleId = holder.roleAt(slot);
        if (roleId != null) {
            if (event.getClick() == ClickType.SHIFT_RIGHT) {
                deleteRole(leader, roleId);
                openRolesGui(leader);
            } else if (event.getClick() == ClickType.LEFT) {
                playSound(leader, cfg().clickSound());
                openRoleEditGui(leader, roleId);
            }
        }
    }

    private void handleRoleEditClick(InventoryClickEvent event, Player leader, FraksiRoleEditGuiHolder holder) {
        event.setCancelled(true);
        if (!validViewer(leader, holder.owner())) {
            leader.closeInventory();
            return;
        }
        Fraksi f = byId.get(holder.fraksiId());
        if (f == null || !f.isLeader(leader.getUniqueId())) {
            leader.closeInventory();
            return;
        }
        FactionRole role = f.roles().get(holder.roleId());
        if (role == null) {
            openRolesGui(leader);
            return;
        }
        int slot = event.getRawSlot();
        if (slot == ROLE_EDIT_BACK_SLOT) {
            playSound(leader, cfg().clickSound());
            openRolesGui(leader);
            return;
        }
        if (slot == ROLE_EDIT_DELETE_SLOT) {
            if (event.isShiftClick()) {
                deleteRole(leader, role.id());
                openRolesGui(leader);
            } else {
                playSound(leader, cfg().errorSound());
            }
            return;
        }
        FactionPermission perm = holder.permAt(slot);
        if (perm != null) {
            role.toggle(perm);
            storage.updateRolePermissions(role.id(), role.permissions());
            playSound(leader, cfg().roleSound());
            openRoleEditGui(leader, role.id());
        }
    }

    private void handleColorClick(InventoryClickEvent event, Player player, FraksiColorGuiHolder holder) {
        event.setCancelled(true);
        if (!validViewer(player, holder.owner())) {
            player.closeInventory();
            return;
        }
        int slot = event.getRawSlot();
        if (slot == BACK_CENTER_SLOT) {
            playSound(player, cfg().clickSound());
            openMainGui(player, false);
            return;
        }
        String colorId = holder.colorAt(slot);
        if (colorId != null) {
            setFactionColor(player, colorId);
            openColorGui(player);
        }
    }

    private void handleTopClick(InventoryClickEvent event, Player player, FraksiTopGuiHolder holder) {
        event.setCancelled(true);
        if (!validViewer(player, holder.owner())) {
            player.closeInventory();
            return;
        }
        if (holder.hasBack() && event.getRawSlot() == BACK_CENTER_SLOT) {
            playSound(player, cfg().clickSound());
            openMainGui(player, false);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Fraksi f = getFraksiByPlayer(player.getUniqueId());
        if (f != null) {
            String prev = f.members().get(player.getUniqueId());
            if (!player.getName().equals(prev)) {
                f.members().put(player.getUniqueId(), player.getName());
                storage.updateMemberName(player.getUniqueId(), player.getName());
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        pendingNamePrompts.remove(uuid);
        pendingRolePrompts.remove(uuid);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        UUID uuid = event.getEntity().getUniqueId();
        pendingNamePrompts.remove(uuid);
        pendingRolePrompts.remove(uuid);
    }

    // ------------------------------------------------------------------ Helpers

    private TagResolver factionResolvers(Fraksi f, UUID viewer, FactionConfig fc, FactionColor color) {
        String roleName = f.roleNameOf(viewer);
        Component roleComp = Component.text(roleName)
                .color(f.isLeader(viewer)
                        ? net.kyori.adventure.text.format.NamedTextColor.RED
                        : (f.customRoleOf(viewer) != null
                        ? net.kyori.adventure.text.format.NamedTextColor.YELLOW
                        : net.kyori.adventure.text.format.NamedTextColor.AQUA));
        Component colorComp = Component.text(color.displayName()).color(color.textColor());
        return TagResolver.resolver(
                Placeholder.unparsed("faction", f.name()),
                Placeholder.component("faction_colored", coloredName(f)),
                Placeholder.unparsed("leader", f.leaderName()),
                Placeholder.unparsed("members", String.valueOf(f.size())),
                Placeholder.unparsed("max_members", String.valueOf(f.maxMembers())),
                Placeholder.unparsed("allies", String.valueOf(f.allies().size())),
                Placeholder.unparsed("max_allies", String.valueOf(fc.maxAllies())),
                Placeholder.unparsed("total_bounty", String.valueOf(getTotalBounty(f))),
                Placeholder.component("role", roleComp),
                Placeholder.component("color_name", colorComp),
                Placeholder.unparsed("role_count", String.valueOf(f.roles().size())),
                Placeholder.unparsed("max_roles", String.valueOf(fc.maxCustomRoles()))
        );
    }

    private TagResolver simpleFactionResolvers(Fraksi f) {
        return TagResolver.resolver(
                Placeholder.unparsed("faction", f.name()),
                Placeholder.component("faction_colored", coloredName(f)),
                Placeholder.unparsed("leader", f.leaderName()),
                Placeholder.unparsed("members", String.valueOf(f.size())),
                Placeholder.unparsed("max_members", String.valueOf(f.maxMembers())),
                Placeholder.unparsed("total_bounty", String.valueOf(getTotalBounty(f)))
        );
    }

    private void cleanExpiredAllyRequests(int targetFraksiId) {
        Map<Integer, Long> map = pendingAllyRequests.get(targetFraksiId);
        if (map == null) {
            return;
        }
        long now = System.currentTimeMillis();
        map.entrySet().removeIf(e -> e.getValue() <= now || !byId.containsKey(e.getKey()));
        if (map.isEmpty()) {
            pendingAllyRequests.remove(targetFraksiId);
        }
    }

    private static int[] bottomSlotsFor(int count) {
        return switch (count) {
            case 1 -> new int[]{40};
            case 2 -> new int[]{39, 41};
            case 3 -> new int[]{38, 40, 42};
            case 4 -> new int[]{37, 39, 41, 43};
            default -> new int[]{38, 39, 40, 41, 42};
        };
    }

    private static boolean validViewer(Player player, UUID owner) {
        return player.isOnline() && !player.isDead() && owner.equals(player.getUniqueId());
    }

    private void notifyDisplayRefresh(Player player) {
        if (displayRefreshCallback != null && player != null && player.isOnline()) {
            displayRefreshCallback.accept(player);
        }
    }

    private void notifyDisplayRefreshAll() {
        if (displayRefreshAllCallback != null) {
            displayRefreshAllCallback.run();
        }
    }

    private static void playSound(Player player, Settings.SoundSetting sound) {
        if (sound != null) {
            sound.play(player);
        }
    }

    private void broadcast(Fraksi f, UUID exclude, String messageKey, TagResolver... resolvers) {
        for (UUID memberUuid : f.members().keySet()) {
            if (memberUuid.equals(exclude)) {
                continue;
            }
            Player online = Bukkit.getPlayer(memberUuid);
            if (online != null && online.isOnline()) {
                plugin.messages().send(online, messageKey, resolvers);
            }
        }
    }

    private static int countInventoryGold(Player player) {
        int total = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() == Material.GOLD_INGOT) {
                total += item.getAmount();
            }
        }
        return total;
    }

    private static boolean deductInventoryGold(Player player, int amount) {
        if (countInventoryGold(player) < amount) {
            return false;
        }
        int remaining = amount;
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (item == null || item.getType() != Material.GOLD_INGOT) {
                continue;
            }
            int take = Math.min(remaining, item.getAmount());
            int left = item.getAmount() - take;
            contents[i] = left <= 0 ? null : new ItemStack(Material.GOLD_INGOT, left);
            remaining -= take;
        }
        if (remaining > 0) {
            return false;
        }
        player.getInventory().setContents(contents);
        return true;
    }

    private static void fillBorder27(Inventory inv) {
        ItemStack black = glassPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack gray = glassPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, (i / 9 == 1) ? gray.clone() : black.clone());
        }
    }

    private static void fillBorder45(Inventory inv) {
        ItemStack black = glassPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack gray = glassPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < 45; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == 4 || col == 0 || col == 8) {
                inv.setItem(i, (row == 0 || row == 4) ? black.clone() : gray.clone());
            }
        }
    }

    private static ItemStack glassPane(Material mat) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            item.setItemMeta(meta);
        }
        return item;
    }
}
