package id.sintas.core.display;

import id.sintas.core.SintasCore;
import id.sintas.core.bounty.BountyManager;
import id.sintas.core.config.Settings;
import id.sintas.core.fraksi.FactionColor;
import id.sintas.core.fraksi.FactionConfig;
import id.sintas.core.fraksi.Fraksi;
import id.sintas.core.fraksi.FraksiManager;
import id.sintas.core.wallet.WalletManager;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mengelola sidebar Scoreboard (anti-kedip, terstruktur per bagian) dan Tab List
 * (header, footer info server/pemain, badge rank, serta urutan rank native) secara ringan.
 */
public final class DisplayManager implements Listener {

    private static final String OBJECTIVE_NAME = "sintas_sb";
    private static final String FACTION_TEAM_PREFIX = "sf_";
    private static final int MAX_LINES = 15;

    private static final class PlayerBoard {
        final Scoreboard scoreboard;
        final Objective objective;
        Component lastTitle;
        List<Component> lastLines = List.of();

        PlayerBoard(Scoreboard scoreboard, Objective objective) {
            this.scoreboard = scoreboard;
            this.objective = objective;
        }
    }

    private static final class TabCache {
        Component lastHeader;
        Component lastFooter;
        Component lastListName;
        int lastOrder = -1;
    }

    private final SintasCore plugin;
    private final BountyManager bountyManager;
    private final WalletManager walletManager;
    private final FraksiManager fraksiManager;
    private final PrefixResolver prefixResolver;

    private final Set<UUID> hiddenScoreboards = ConcurrentHashMap.newKeySet();
    private final Map<UUID, PlayerBoard> boards = new ConcurrentHashMap<>();
    private final Map<UUID, TabCache> tabCaches = new ConcurrentHashMap<>();

    private BukkitTask scoreboardTask;
    private BukkitTask tabListTask;

    public DisplayManager(SintasCore plugin,
                          BountyManager bountyManager,
                          WalletManager walletManager,
                          FraksiManager fraksiManager) {
        this.plugin = plugin;
        this.bountyManager = bountyManager;
        this.walletManager = walletManager;
        this.fraksiManager = fraksiManager;
        this.prefixResolver = new PrefixResolver(plugin);
    }

    // ------------------------------------------------------------------ Lifecycle

    public void start() {
        cancelTasks();
        Settings s = plugin.settings();

        if (s.scoreboardEnabled()) {
            long interval = s.scoreboardUpdateTicks();
            scoreboardTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    updateScoreboard(player);
                }
            }, 20L, interval);
            for (Player player : Bukkit.getOnlinePlayers()) {
                updateScoreboard(player);
            }
        } else {
            detachAllScoreboards();
        }

        if (s.tabListEnabled()) {
            long interval = s.tabListUpdateTicks();
            tabListTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    updateTabList(player);
                }
            }, 20L, interval);
            for (Player player : Bukkit.getOnlinePlayers()) {
                updateTabList(player);
            }
        } else {
            resetAllTabLists();
        }
        syncFactionNametags();
    }

    public void reload() {
        boards.values().forEach(pb -> {
            pb.lastTitle = null;
            pb.lastLines = List.of();
        });
        tabCaches.clear();
        start();
        syncFactionNametags();
    }

    public void shutdown() {
        cancelTasks();
        clearFactionTeams(Bukkit.getScoreboardManager().getMainScoreboard());
        detachAllScoreboards();
        boards.clear();
        tabCaches.clear();
    }

    private void cancelTasks() {
        if (scoreboardTask != null) {
            scoreboardTask.cancel();
            scoreboardTask = null;
        }
        if (tabListTask != null) {
            tabListTask.cancel();
            tabListTask = null;
        }
    }

    private void detachAllScoreboards() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            detachScoreboard(player);
        }
    }

    private void resetAllTabLists() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
            player.playerListName(null);
            player.setPlayerListOrder(0);
        }
        tabCaches.clear();
    }

    // ------------------------------------------------------------------ Public Controls

    public boolean toggleScoreboard(Player player, Boolean explicitShow) {
        if (!plugin.settings().scoreboardEnabled()) {
            plugin.messages().send(player, "scoreboard-disabled");
            return false;
        }
        UUID uuid = player.getUniqueId();
        boolean currentlyHidden = hiddenScoreboards.contains(uuid);
        boolean show = explicitShow != null ? explicitShow : currentlyHidden;

        if (show) {
            hiddenScoreboards.remove(uuid);
            updateScoreboard(player);
            plugin.messages().send(player, "scoreboard-shown");
        } else {
            hiddenScoreboards.add(uuid);
            detachScoreboard(player);
            plugin.messages().send(player, "scoreboard-hidden");
        }
        return true;
    }

    public void refreshPlayer(Player player) {
        if (!player.isOnline()) {
            return;
        }
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    updateScoreboard(player);
                    updateTabList(player);
                }
            });
            return;
        }
        updateScoreboard(player);
        updateTabList(player);
    }

    public void refreshAllDisplays() {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, this::refreshAllDisplays);
            return;
        }
        syncFactionNametags();
        for (Player player : Bukkit.getOnlinePlayers()) {
            updateScoreboard(player);
            updateTabList(player);
        }
    }

    private void refreshAllOnlineSoon() {
        Bukkit.getScheduler().runTask(plugin, () -> {
            syncFactionNametags();
            for (Player player : Bukkit.getOnlinePlayers()) {
                updateScoreboard(player);
                updateTabList(player);
            }
        });
    }

    /**
     * Applies faction color (and optional faction prefix) to player nametags
     * across both the main scoreboard and every player's private sidebar scoreboard.
     */
    private void syncFactionNametags() {
        FactionConfig fc = plugin.factionConfig();
        Scoreboard main = Bukkit.getScoreboardManager().getMainScoreboard();
        if (fc == null || !fc.enabled() || !fc.nametagEnabled()) {
            clearFactionTeams(main);
            for (PlayerBoard pb : boards.values()) {
                clearFactionTeams(pb.scoreboard);
            }
            return;
        }
        applyFactionTeams(main, fc);
        for (PlayerBoard pb : boards.values()) {
            applyFactionTeams(pb.scoreboard, fc);
        }
    }

    private void applyFactionTeams(Scoreboard board, FactionConfig fc) {
        Set<String> activeTeamNames = new java.util.HashSet<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            Fraksi f = fraksiManager.getFraksiByPlayer(online.getUniqueId());
            if (f == null) {
                Team existing = board.getEntryTeam(online.getName());
                if (existing != null && existing.getName().startsWith(FACTION_TEAM_PREFIX)) {
                    existing.removeEntry(online.getName());
                }
                continue;
            }
            String teamName = FACTION_TEAM_PREFIX + f.id();
            activeTeamNames.add(teamName);
            Team team = board.getTeam(teamName);
            if (team == null) {
                team = board.registerNewTeam(teamName);
            }
            FactionColor color = fc.resolveColor(f.colorId());
            team.color(color.namedColor());
            if (fc.nametagShowPrefix()) {
                Component prefix = TextFormatter.parse(fc.nametagPrefixFormat(),
                        Placeholder.unparsed("faction", f.name())).color(color.textColor());
                team.prefix(prefix);
            } else {
                team.prefix(Component.empty());
            }
            if (!team.hasEntry(online.getName())) {
                team.addEntry(online.getName());
            }
        }
        for (Team team : new ArrayList<>(board.getTeams())) {
            if (team.getName().startsWith(FACTION_TEAM_PREFIX) && !activeTeamNames.contains(team.getName())) {
                team.unregister();
            }
        }
    }

    private static void clearFactionTeams(Scoreboard board) {
        for (Team team : new ArrayList<>(board.getTeams())) {
            if (team.getName().startsWith(FACTION_TEAM_PREFIX)) {
                team.unregister();
            }
        }
    }

    // ------------------------------------------------------------------ Scoreboard Rendering

    private void detachScoreboard(Player player) {
        PlayerBoard pb = boards.remove(player.getUniqueId());
        if (pb == null) {
            return;
        }
        ScoreboardManager mgr = Bukkit.getScoreboardManager();
        if (player.isOnline() && player.getScoreboard().equals(pb.scoreboard)) {
            player.setScoreboard(mgr.getMainScoreboard());
        }
    }

    private void updateScoreboard(Player player) {
        Settings s = plugin.settings();
        UUID uuid = player.getUniqueId();
        if (!s.scoreboardEnabled() || hiddenScoreboards.contains(uuid)) {
            detachScoreboard(player);
            return;
        }

        PlayerBoard pb = boards.computeIfAbsent(uuid, id -> {
            ScoreboardManager mgr = Bukkit.getScoreboardManager();
            Scoreboard sb = mgr.getNewScoreboard();
            Objective obj = sb.registerNewObjective(OBJECTIVE_NAME, Criteria.DUMMY, Component.empty());
            obj.setDisplaySlot(DisplaySlot.SIDEBAR);
            obj.numberFormat(NumberFormat.blank());
            FactionConfig fc = plugin.factionConfig();
            if (fc != null && fc.enabled() && fc.nametagEnabled()) {
                applyFactionTeams(sb, fc);
            }
            return new PlayerBoard(sb, obj);
        });

        if (!player.getScoreboard().equals(pb.scoreboard)) {
            player.setScoreboard(pb.scoreboard);
        }

        PrefixResolver.RankInfo rankInfo = prefixResolver.resolve(player, s);
        TagResolver resolver = buildResolver(player, s, rankInfo);
        Component title = s.scoreboardTitle() == null || s.scoreboardTitle().isEmpty()
                ? Component.empty()
                : TextFormatter.parse(s.scoreboardTitle(), resolver);
        if (!title.equals(pb.lastTitle)) {
            pb.objective.displayName(title);
            pb.lastTitle = title;
        }

        List<String> rawLines = s.scoreboardLines();
        int count = Math.min(MAX_LINES, rawLines.size());
        List<Component> rendered = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String raw = rawLines.get(i);
            rendered.add(raw.isEmpty() ? Component.empty() : TextFormatter.parse(raw, resolver));
        }

        List<Component> prev = pb.lastLines;
        int prevSize = prev.size();

        for (int i = 0; i < count; i++) {
            Component line = rendered.get(i);
            int scoreValue = count - i;
            if (i >= prevSize || !line.equals(prev.get(i)) || prevSize != count) {
                Score score = pb.objective.getScore("line_" + i);
                score.setScore(scoreValue);
                score.customName(line);
                score.numberFormat(NumberFormat.blank());
            }
        }

        for (int i = count; i < prevSize; i++) {
            pb.scoreboard.resetScores("line_" + i);
        }

        pb.lastLines = rendered;
    }

    // ------------------------------------------------------------------ Tab List Rendering

    private void updateTabList(Player player) {
        Settings s = plugin.settings();
        if (!s.tabListEnabled()) {
            return;
        }

        UUID uuid = player.getUniqueId();
        TabCache cache = tabCaches.computeIfAbsent(uuid, id -> new TabCache());
        PrefixResolver.RankInfo rankInfo = prefixResolver.resolve(player, s);
        TagResolver resolver = buildResolver(player, s, rankInfo);

        Component header = joinLines(s.tabListHeader(), resolver);
        Component footer = joinLines(s.tabListFooter(), resolver);
        if (!header.equals(cache.lastHeader) || !footer.equals(cache.lastFooter)) {
            player.sendPlayerListHeaderAndFooter(header, footer);
            cache.lastHeader = header;
            cache.lastFooter = footer;
        }

        if (s.tabListFormatNames()) {
            Component listName = TextFormatter.parse(s.tabListNameFormat(), resolver);
            if (!listName.equals(cache.lastListName)) {
                player.playerListName(listName);
                cache.lastListName = listName;
            }
        }

        if (s.tabListSortByRank()) {
            int order = Math.max(0, rankInfo.weight());
            if (order != cache.lastOrder) {
                player.setPlayerListOrder(order);
                cache.lastOrder = order;
            }
        }
    }

    private static Component joinLines(List<String> lines, TagResolver resolver) {
        if (lines.isEmpty()) {
            return Component.empty();
        }
        Component result = Component.empty();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                result = result.append(Component.newline());
            }
            String line = lines.get(i);
            if (!line.isEmpty()) {
                result = result.append(TextFormatter.parse(line, resolver));
            }
        }
        return result;
    }

    private TagResolver buildResolver(Player player, Settings s, PrefixResolver.RankInfo rankInfo) {
        UUID uuid = player.getUniqueId();
        int bounty = bountyManager.getBounty(uuid);
        int wallet = walletManager.getBalance(uuid);
        int online = Bukkit.getOnlinePlayers().size();
        int maxPlayers = Bukkit.getMaxPlayers();
        int ping = Math.max(0, player.getPing());

        String pingText = ping + "ms";
        String pingColor = ping < 80 ? "<green>" : (ping < 160 ? "<yellow>" : "<red>");
        Component pingColored = TextFormatter.parse(pingColor + pingText + "</" + pingColor.substring(1));

        double rawTps = Math.min(20.0, Bukkit.getTPS()[0]);
        String tpsText = String.format(Locale.US, "%.1f", rawTps);
        String tpsColor = rawTps >= 19.0 ? "<green>" : (rawTps >= 17.0 ? "<yellow>" : "<red>");
        Component tpsColored = TextFormatter.parse(tpsColor + tpsText + "</" + tpsColor.substring(1));

        Component pvpComponent;
        if (bountyManager.isPvpLocked(uuid)) {
            pvpComponent = TextFormatter.parse(s.scoreboardPvpLocked());
        } else if (bountyManager.isPvpEnabled(uuid)) {
            pvpComponent = TextFormatter.parse(s.scoreboardPvpOn());
        } else {
            pvpComponent = TextFormatter.parse(s.scoreboardPvpOff());
        }

        Fraksi fraksi = fraksiManager.getFraksiByPlayer(uuid);
        Component factionComponent = fraksi != null
                ? fraksiManager.coloredName(fraksi)
                : TextFormatter.parse(s.scoreboardNoFaction());

        return TagResolver.resolver(
                Placeholder.unparsed("bounty", String.valueOf(bounty)),
                Placeholder.unparsed("wallet", String.valueOf(wallet)),
                Placeholder.unparsed("online", String.valueOf(online)),
                Placeholder.unparsed("max_players", String.valueOf(maxPlayers)),
                Placeholder.unparsed("player", player.getName()),
                Placeholder.unparsed("rank", rankInfo.rankName()),
                Placeholder.component("prefix", rankInfo.prefix()),
                Placeholder.unparsed("ping", pingText),
                Placeholder.component("ping_colored", pingColored),
                Placeholder.unparsed("tps", tpsText),
                Placeholder.component("tps_colored", tpsColored),
                Placeholder.component("pvp", pvpComponent),
                Placeholder.component("faction", factionComponent),
                Placeholder.component("fraksi", factionComponent)
        );
    }

    // ------------------------------------------------------------------ Events

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        refreshAllOnlineSoon();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        boards.remove(uuid);
        tabCaches.remove(uuid);
        hiddenScoreboards.remove(uuid);
        refreshAllOnlineSoon();
    }
}
