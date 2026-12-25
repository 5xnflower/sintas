package id.sintas.core.kit;

import id.sintas.core.SintasCore;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * SQLite storage for per-player kit cooldowns (plugins/SintasCore/kits.db).
 */
public final class KitStorage {

    private final SintasCore plugin;
    private Connection connection;

    public KitStorage(SintasCore plugin) {
        this.plugin = plugin;
    }

    public synchronized void init() {
        File folder = plugin.getDataFolder();
        if (!folder.exists() && !folder.mkdirs()) {
            plugin.getLogger().warning("Could not create plugin data folder for kits.db.");
        }
        File dbFile = new File(folder, "kits.db");
        try {
            Class.forName("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL;");
                st.execute("PRAGMA synchronous=NORMAL;");
                st.execute("PRAGMA busy_timeout=5000;");
                st.execute("PRAGMA temp_store=MEMORY;");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS kit_cooldowns (
                            player_uuid TEXT NOT NULL,
                            kit_id TEXT NOT NULL COLLATE NOCASE,
                            next_claim_at INTEGER NOT NULL,
                            PRIMARY KEY (player_uuid, kit_id)
                        );
                        """);
            }
        } catch (ClassNotFoundException | SQLException ex) {
            plugin.getLogger().severe("Failed to initialize kits.db: " + ex.getMessage());
        }
    }

    public synchronized long getNextClaimAt(UUID uuid, String kitId) {
        if (connection == null) {
            return 0L;
        }
        String sql = "SELECT next_claim_at FROM kit_cooldowns WHERE player_uuid = ? AND kit_id = ?;";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, kitId.toLowerCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getLong("next_claim_at");
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to query kit cooldown for " + uuid + "/" + kitId + ": " + ex.getMessage());
        }
        return 0L;
    }

    public synchronized Map<String, Long> loadAllCooldowns(UUID uuid) {
        Map<String, Long> map = new HashMap<>();
        if (connection == null) {
            return map;
        }
        String sql = "SELECT kit_id, next_claim_at FROM kit_cooldowns WHERE player_uuid = ?;";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    map.put(rs.getString("kit_id").toLowerCase(Locale.ROOT), rs.getLong("next_claim_at"));
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to load kit cooldowns for " + uuid + ": " + ex.getMessage());
        }
        return map;
    }

    /**
     * Atomically verifies cooldown expired and records the new nextClaimAt timestamp.
     */
    public synchronized boolean tryClaim(UUID uuid, String kitId, long now, long nextClaimAt) {
        if (connection == null) {
            return false;
        }
        String normId = kitId.toLowerCase(Locale.ROOT);
        try {
            connection.setAutoCommit(false);
            long currentNext = 0L;
            try (PreparedStatement select = connection.prepareStatement(
                    "SELECT next_claim_at FROM kit_cooldowns WHERE player_uuid = ? AND kit_id = ?;")) {
                select.setString(1, uuid.toString());
                select.setString(2, normId);
                try (ResultSet rs = select.executeQuery()) {
                    if (rs.next()) {
                        currentNext = rs.getLong("next_claim_at");
                    }
                }
            }
            if (currentNext > now) {
                connection.rollback();
                return false;
            }
            try (PreparedStatement upsert = connection.prepareStatement("""
                    INSERT INTO kit_cooldowns (player_uuid, kit_id, next_claim_at)
                    VALUES (?, ?, ?)
                    ON CONFLICT(player_uuid, kit_id) DO UPDATE SET
                        next_claim_at = excluded.next_claim_at;
                    """)) {
                upsert.setString(1, uuid.toString());
                upsert.setString(2, normId);
                upsert.setLong(3, nextClaimAt);
                upsert.executeUpdate();
            }
            connection.commit();
            return true;
        } catch (SQLException ex) {
            try {
                connection.rollback();
            } catch (SQLException ignored) {
            }
            plugin.getLogger().severe("Failed to claim kit cooldown for " + uuid + "/" + normId + ": " + ex.getMessage());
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
                plugin.getLogger().warning("Failed to close kits.db: " + ex.getMessage());
            }
            connection = null;
        }
    }
}
