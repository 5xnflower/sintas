package id.sintas.core.report;

import id.sintas.core.SintasCore;
import id.sintas.core.bounty.BountyManager;
import id.sintas.core.config.Settings;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mengelola /report dengan cooldown anti-spam, penyimpanan SQLite (reports.db),
 * notifikasi real-time &amp; sound effect ke staff online (sintascore.staff.report).
 */
public final class ReportManager implements Listener {

    public static final String STAFF_PERMISSION = "sintascore.staff.report";
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private final SintasCore plugin;
    private final ReportStorage storage;
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    public ReportManager(SintasCore plugin, ReportStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
    }

    public void init() {
        storage.init();
    }

    public void shutdown() {
        cooldowns.clear();
        storage.close();
    }

    public void submitReport(Player reporter, String rawMessage) {
        Settings s = plugin.settings();
        if (!s.reportEnabled()) {
            plugin.messages().send(reporter, "report-disabled");
            return;
        }
        String message = rawMessage == null ? "" : rawMessage.trim().replaceAll("\\s+", " ");
        if (message.length() < s.reportMinLength()) {
            plugin.messages().send(reporter, "report-too-short",
                    Placeholder.unparsed("min", String.valueOf(s.reportMinLength())));
            return;
        }
        if (message.length() > s.reportMaxLength()) {
            plugin.messages().send(reporter, "report-too-long",
                    Placeholder.unparsed("max", String.valueOf(s.reportMaxLength())));
            return;
        }

        UUID uuid = reporter.getUniqueId();
        long now = System.currentTimeMillis();
        Long expiry = cooldowns.get(uuid);
        if (expiry != null) {
            long remMs = expiry - now;
            if (remMs > 0) {
                long remSec = (long) Math.ceil(remMs / 1000.0);
                plugin.messages().send(reporter, "report-cooldown",
                        Placeholder.unparsed("time", BountyManager.formatDuration(remSec)));
                return;
            }
            cooldowns.remove(uuid);
        }

        Location loc = reporter.getLocation();
        String worldName = loc.getWorld() != null ? loc.getWorld().getName() : "unknown";
        int x = loc.getBlockX();
        int y = loc.getBlockY();
        int z = loc.getBlockZ();

        long id = storage.saveReport(uuid, reporter.getName(), message, worldName, x, y, z, now);
        String idText = id > 0 ? String.valueOf(id) : "?";

        if (s.reportCooldownSeconds() > 0) {
            cooldowns.put(uuid, now + s.reportCooldownSeconds() * 1000L);
        }

        plugin.messages().send(reporter, "report-sent", Placeholder.unparsed("id", idText));
        s.reportSubmitSound().play(reporter);

        if (s.reportLogToConsole()) {
            plugin.getLogger().info("[REPORT #" + idText + "] " + reporter.getName()
                    + " (" + worldName + " " + x + ", " + y + ", " + z + "): " + message);
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.hasPermission(STAFF_PERMISSION)) {
                continue;
            }
            plugin.messages().send(online, "report-staff-notify",
                    Placeholder.unparsed("id", idText),
                    Placeholder.unparsed("player", reporter.getName()),
                    Placeholder.unparsed("world", worldName),
                    Placeholder.unparsed("x", String.valueOf(x)),
                    Placeholder.unparsed("y", String.valueOf(y)),
                    Placeholder.unparsed("z", String.valueOf(z)),
                    Placeholder.unparsed("message", message));
            s.reportStaffSound().play(online);
        }
    }

    public void listRecentReports(CommandSender sender, int limit) {
        int clamped = Math.max(1, Math.min(30, limit));
        List<ReportEntry> entries = storage.loadRecent(clamped);
        if (entries.isEmpty()) {
            plugin.messages().send(sender, "report-list-empty");
            return;
        }
        plugin.messages().send(sender, "report-list-header",
                Placeholder.unparsed("count", String.valueOf(entries.size())));
        for (ReportEntry entry : entries) {
            plugin.messages().send(sender, "report-list-entry",
                    Placeholder.unparsed("id", String.valueOf(entry.id())),
                    Placeholder.unparsed("time", TIME_FORMAT.format(Instant.ofEpochMilli(entry.createdAt()))),
                    Placeholder.unparsed("player", entry.reporterName()),
                    Placeholder.unparsed("world", entry.world()),
                    Placeholder.unparsed("x", String.valueOf(entry.x())),
                    Placeholder.unparsed("y", String.valueOf(entry.y())),
                    Placeholder.unparsed("z", String.valueOf(entry.z())),
                    Placeholder.unparsed("message", entry.message()));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        Long expiry = cooldowns.get(uuid);
        if (expiry != null && System.currentTimeMillis() >= expiry) {
            cooldowns.remove(uuid);
        }
    }
}
