package id.sintas.core.waystone;

import id.sintas.core.SintasCore;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * SQLite storage for waystones and per-player discoveries (plugins/SintasCore/waystones.db).
 */
public final class WaystoneStorage {

    private final SintasCore plugin;
    private Connection connection;

    public WaystoneStorage(SintasCore plugin) {
        this.plugin = plugin;
    }

    public synchronized void init() {
        File folder = plugin.getDataFolder();
        if (!folder.exists() && !folder.mkdirs()) {
            plugin.getLogger().warning("Could not create plugin data folder for waystones.db.");
        }
        File dbFile = new File(folder, "waystones.db");
        try {
            Class.forName("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL;");
                st.execute("PRAGMA synchronous=NORMAL;");
                st.execute("PRAGMA busy_timeout=5000;");
                st.execute("PRAGMA temp_store=MEMORY;");
                st.execute("PRAGMA foreign_keys=ON;");

                st.execute("""
                        CREATE TABLE IF NOT EXISTS waystones (
                            id TEXT PRIMARY KEY COLLATE NOCASE,
                            display_name TEXT NOT NULL,
                            type TEXT NOT NULL,
                            world TEXT NOT NULL,
                            x INTEGER NOT NULL,
                            y INTEGER NOT NULL,
                            z INTEGER NOT NULL,
                            created_at INTEGER NOT NULL,
                            UNIQUE(world, x, y, z)
                        );
                        """);
                st.execute("""
                        CREATE TABLE IF NOT EXISTS waystone_discoveries (
                            player_uuid TEXT NOT NULL,
                            waystone_id TEXT NOT NULL COLLATE NOCASE,
                            discovered_at INTEGER NOT NULL,
                            PRIMARY KEY (player_uuid, waystone_id),
                            FOREIGN KEY (waystone_id) REFERENCES waystones(id) ON DELETE CASCADE
                        );
                        """);
                st.execute("CREATE INDEX IF NOT EXISTS idx_waystone_disc_player ON waystone_discoveries(player_uuid);");
            }
        } catch (ClassNotFoundException | SQLException ex) {
            plugin.getLogger().severe("Failed to initialize waystones.db: " + ex.getMessage());
        }
    }

    public synchronized List<Waystone> loadAllWaystones() {
        List<Waystone> list = new ArrayList<>();
        if (connection == null) {
            return list;
        }
        String sql = "SELECT id, display_name, type, world, x, y, z, created_at FROM waystones;";
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                WaystoneType type = WaystoneType.fromString(rs.getString("type"));
                if (type == null) {
                    type = WaystoneType.PUBLIC;
                }
                list.add(new Waystone(
                        rs.getString("id").toLowerCase(Locale.ROOT),
                        rs.getString("display_name"),
                        type,
                        rs.getString("world"),
                        rs.getInt("x"),
                        rs.getInt("y"),
                        rs.getInt("z"),
                        rs.getLong("created_at")
                ));
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to load waystones: " + ex.getMessage());
        }
        return list;
    }

    public synchronized boolean insertWaystone(Waystone ws) {
        if (connection == null) {
            return false;
        }
        String sql = "INSERT INTO waystones (id, display_name, type, world, x, y, z, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?);";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, ws.id());
            ps.setString(2, ws.displayName());
            ps.setString(3, ws.type().name());
            ps.setString(4, ws.world());
            ps.setInt(5, ws.x());
            ps.setInt(6, ws.y());
            ps.setInt(7, ws.z());
            ps.setLong(8, ws.createdAt());
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to insert waystone '" + ws.id() + "': " + ex.getMessage());
            return false;
        }
    }

    public synchronized boolean deleteWaystone(String id) {
        if (connection == null) {
            return false;
        }
        String sql = "DELETE FROM waystones WHERE id = ?;";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to delete waystone '" + id + "': " + ex.getMessage());
            return false;
        }
    }

    public synchronized boolean updateWaystoneType(String id, WaystoneType type) {
        if (connection == null) {
            return false;
        }
        String sql = "UPDATE waystones SET type = ? WHERE id = ?;";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, type.name());
            ps.setString(2, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to update waystone type for '" + id + "': " + ex.getMessage());
            return false;
        }
    }

    public synchronized Set<String> loadDiscoveries(UUID playerUuid) {
        Set<String> ids = new HashSet<>();
        if (connection == null) {
            return ids;
        }
        String sql = "SELECT waystone_id FROM waystone_discoveries WHERE player_uuid = ?;";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, playerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getString("waystone_id").toLowerCase(Locale.ROOT));
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to load discoveries for " + playerUuid + ": " + ex.getMessage());
        }
        return ids;
    }

    public synchronized boolean recordDiscovery(UUID playerUuid, String waystoneId, long discoveredAt) {
        if (connection == null) {
            return false;
        }
        String sql = "INSERT OR IGNORE INTO waystone_discoveries (player_uuid, waystone_id, discovered_at) VALUES (?, ?, ?);";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, playerUuid.toString());
            ps.setString(2, waystoneId.toLowerCase(Locale.ROOT));
            ps.setLong(3, discoveredAt);
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to record discovery for " + playerUuid + ": " + ex.getMessage());
            return false;
        }
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ex) {
                plugin.getLogger().warning("Failed to close waystones.db: " + ex.getMessage());
            }
            connection = null;
        }
    }
}
