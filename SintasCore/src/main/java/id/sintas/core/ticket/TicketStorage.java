package id.sintas.core.ticket;

import id.sintas.core.SintasCore;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Penyimpanan SQLite untuk masa aktif membership &amp; riwayat klaim tiket
 * (plugins/SintasCore/membership.db).
 */
public final class TicketStorage {

    private final SintasCore plugin;
    private Connection connection;

    public TicketStorage(SintasCore plugin) {
        this.plugin = plugin;
    }

    public synchronized void init() {
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.exists() && !dataFolder.mkdirs()) {
            plugin.getLogger().warning("Failed to create data folder: " + dataFolder.getAbsolutePath());
        }
        File dbFile = new File(dataFolder, "membership.db");
        String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        try {
            connection = DriverManager.getConnection(url);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode = WAL;");
                st.execute("PRAGMA synchronous = NORMAL;");
                st.execute("PRAGMA busy_timeout = 5000;");
                st.execute("PRAGMA temp_store = MEMORY;");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS memberships (
                            player_uuid TEXT NOT NULL,
                            rank TEXT NOT NULL,
                            player_name TEXT NOT NULL DEFAULT '',
                            expires_at INTEGER NOT NULL,
                            updated_at INTEGER NOT NULL,
                            PRIMARY KEY (player_uuid, rank)
                        )
                        """);
                st.execute("CREATE INDEX IF NOT EXISTS idx_memberships_expires ON memberships(expires_at)");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS redeemed_tickets (
                            ticket_uuid TEXT PRIMARY KEY,
                            rank TEXT NOT NULL,
                            player_uuid TEXT NOT NULL,
                            player_name TEXT NOT NULL,
                            redeemed_at INTEGER NOT NULL
                        )
                        """);
            }
            plugin.getLogger().info("Database membership SQLite ready: " + dbFile.getName());
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to open membership SQLite database: " + ex.getMessage());
        }
    }

    public synchronized MembershipRecord getMembership(UUID playerUuid, RankTier rank) {
        if (connection == null) {
            return null;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT player_name, expires_at, updated_at FROM memberships WHERE player_uuid = ? AND rank = ?")) {
            ps.setString(1, playerUuid.toString());
            ps.setString(2, rank.id());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new MembershipRecord(
                            playerUuid,
                            rs.getString("player_name"),
                            rank,
                            rs.getLong("expires_at"),
                            rs.getLong("updated_at")
                    );
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to load membership for " + playerUuid + ": " + ex.getMessage());
        }
        return null;
    }

    public synchronized List<MembershipRecord> loadExpired(long now) {
        List<MembershipRecord> list = new ArrayList<>();
        if (connection == null) {
            return list;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT player_uuid, player_name, rank, expires_at, updated_at FROM memberships WHERE expires_at <= ?")) {
            ps.setLong(1, now);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    RankTier tier = RankTier.fromString(rs.getString("rank"));
                    if (tier == null) {
                        continue;
                    }
                    list.add(new MembershipRecord(
                            UUID.fromString(rs.getString("player_uuid")),
                            rs.getString("player_name"),
                            tier,
                            rs.getLong("expires_at"),
                            rs.getLong("updated_at")
                    ));
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to load expired memberships: " + ex.getMessage());
        }
        return list;
    }

    public synchronized boolean deleteMembership(UUID playerUuid, RankTier rank) {
        if (connection == null) {
            return false;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM memberships WHERE player_uuid = ? AND rank = ?")) {
            ps.setString(1, playerUuid.toString());
            ps.setString(2, rank.id());
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to delete expired membership for " + playerUuid + ": " + ex.getMessage());
            return false;
        }
    }

    public synchronized boolean isTicketRedeemed(String ticketUuid) {
        if (connection == null || ticketUuid == null || ticketUuid.isBlank()) {
            return true; // fail-closed untuk anti-dupe
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT 1 FROM redeemed_tickets WHERE ticket_uuid = ? LIMIT 1")) {
            ps.setString(1, ticketUuid);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to check ticket UUID " + ticketUuid + ": " + ex.getMessage());
            return true;
        }
    }

    /**
     * Klaim tiket secara atomik dalam satu transaksi SQLite:
     * 1) Catat ticket_uuid ke redeemed_tickets (UNIQUE PRIMARY KEY) — gagal jika sudah pernah dipakai.
     * 2) Simpan/perpanjang masa aktif di memberships.
     */
    public synchronized boolean redeemTicketAtomic(String ticketUuid, UUID playerUuid, String playerName,
                                                   RankTier rank, long newExpiresAt, long now) {
        if (connection == null || ticketUuid == null || ticketUuid.isBlank()) {
            return false;
        }
        try {
            connection.setAutoCommit(false);
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT OR IGNORE INTO redeemed_tickets(ticket_uuid, rank, player_uuid, player_name, redeemed_at)
                    VALUES (?, ?, ?, ?, ?)
                    """)) {
                ps.setString(1, ticketUuid);
                ps.setString(2, rank.id());
                ps.setString(3, playerUuid.toString());
                ps.setString(4, playerName != null ? playerName : "");
                ps.setLong(5, now);
                if (ps.executeUpdate() != 1) {
                    connection.rollback();
                    return false;
                }
            }
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO memberships(player_uuid, rank, player_name, expires_at, updated_at)
                    VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT(player_uuid, rank) DO UPDATE SET
                        player_name = excluded.player_name,
                        expires_at = excluded.expires_at,
                        updated_at = excluded.updated_at
                    """)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, rank.id());
                ps.setString(3, playerName != null ? playerName : "");
                ps.setLong(4, newExpiresAt);
                ps.setLong(5, now);
                ps.executeUpdate();
            }
            connection.commit();
            return true;
        } catch (SQLException ex) {
            try {
                connection.rollback();
            } catch (SQLException ignored) {
            }
            plugin.getLogger().severe("Failed atomic ticket redeem " + ticketUuid + ": " + ex.getMessage());
            return false;
        } finally {
            try {
                connection.setAutoCommit(true);
            } catch (SQLException ignored) {
            }
        }
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ex) {
                plugin.getLogger().warning("Failed to close membership SQLite database: " + ex.getMessage());
            } finally {
                connection = null;
            }
        }
    }
}
