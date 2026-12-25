package id.sintas.core.fraksi;

import id.sintas.core.SintasCore;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * SQLite storage for factions, allies, custom roles, colors, and member capacity
 * (plugins/SintasCore/fraksi.db). Includes automatic migration for existing databases.
 */
public final class FraksiStorage {

    private final SintasCore plugin;
    private Connection connection;

    public FraksiStorage(SintasCore plugin) {
        this.plugin = plugin;
    }

    public synchronized void init(int defaultMaxMembers, String defaultColor) {
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.exists() && !dataFolder.mkdirs()) {
            plugin.getLogger().warning("Failed to create plugin data folder: " + dataFolder.getAbsolutePath());
        }
        File dbFile = new File(dataFolder, "fraksi.db");
        String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        try {
            connection = DriverManager.getConnection(url);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON;");
                st.execute("PRAGMA journal_mode = WAL;");
                st.execute("PRAGMA synchronous = NORMAL;");
                st.execute("PRAGMA busy_timeout = 5000;");
                st.execute("PRAGMA temp_store = MEMORY;");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS fraksi (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            name TEXT NOT NULL UNIQUE COLLATE NOCASE,
                            leader_uuid TEXT NOT NULL UNIQUE,
                            created_at INTEGER NOT NULL,
                            max_members INTEGER NOT NULL DEFAULT 10,
                            color TEXT NOT NULL DEFAULT 'gold'
                        )
                        """);
                st.execute("""
                        CREATE TABLE IF NOT EXISTS fraksi_members (
                            player_uuid TEXT PRIMARY KEY,
                            player_name TEXT NOT NULL,
                            fraksi_id INTEGER NOT NULL,
                            joined_at INTEGER NOT NULL,
                            role_id INTEGER,
                            FOREIGN KEY (fraksi_id) REFERENCES fraksi(id) ON DELETE CASCADE
                        )
                        """);
                st.execute("CREATE INDEX IF NOT EXISTS idx_fraksi_members_fraksi ON fraksi_members(fraksi_id)");

                st.execute("""
                        CREATE TABLE IF NOT EXISTS fraksi_roles (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            fraksi_id INTEGER NOT NULL,
                            name TEXT NOT NULL,
                            permissions TEXT NOT NULL DEFAULT '',
                            created_at INTEGER NOT NULL,
                            UNIQUE (fraksi_id, name COLLATE NOCASE),
                            FOREIGN KEY (fraksi_id) REFERENCES fraksi(id) ON DELETE CASCADE
                        )
                        """);
                st.execute("CREATE INDEX IF NOT EXISTS idx_fraksi_roles_fraksi ON fraksi_roles(fraksi_id)");

                st.execute("""
                        CREATE TABLE IF NOT EXISTS fraksi_allies (
                            fraksi_a INTEGER NOT NULL,
                            fraksi_b INTEGER NOT NULL,
                            created_at INTEGER NOT NULL,
                            PRIMARY KEY (fraksi_a, fraksi_b),
                            FOREIGN KEY (fraksi_a) REFERENCES fraksi(id) ON DELETE CASCADE,
                            FOREIGN KEY (fraksi_b) REFERENCES fraksi(id) ON DELETE CASCADE
                        )
                        """);
            }

            // Backwards-compatible column migrations for pre-existing fraksi.db files.
            ensureColumn("fraksi", "max_members", "INTEGER NOT NULL DEFAULT " + Math.max(1, defaultMaxMembers));
            ensureColumn("fraksi", "color", "TEXT NOT NULL DEFAULT '" + sanitizeSqlLiteral(defaultColor) + "'");
            ensureColumn("fraksi_members", "role_id", "INTEGER");

            plugin.getLogger().info("Faction SQLite database ready: " + dbFile.getName());
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to open faction SQLite database: " + ex.getMessage());
        }
    }

    private void ensureColumn(String table, String column, String definition) throws SQLException {
        boolean exists = false;
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (rs.next()) {
                if (column.equalsIgnoreCase(rs.getString("name"))) {
                    exists = true;
                    break;
                }
            }
        }
        if (!exists) {
            try (Statement st = connection.createStatement()) {
                st.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
            }
            plugin.getLogger().info("Migrated fraksi.db: added column " + table + "." + column);
        }
    }

    public synchronized List<Fraksi> loadAll(int defaultMaxMembers, String defaultColor) {
        Map<Integer, Fraksi> byId = new HashMap<>();
        List<Fraksi> result = new ArrayList<>();
        if (connection == null) {
            return result;
        }
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, name, leader_uuid, created_at, max_members, color FROM fraksi")) {
            while (rs.next()) {
                int maxMembers = rs.getInt("max_members");
                if (maxMembers <= 0) {
                    maxMembers = defaultMaxMembers;
                }
                String color = rs.getString("color");
                if (color == null || color.isBlank()) {
                    color = defaultColor;
                }
                Fraksi f = new Fraksi(
                        rs.getInt("id"),
                        rs.getString("name"),
                        UUID.fromString(rs.getString("leader_uuid")),
                        rs.getLong("created_at"),
                        maxMembers,
                        color
                );
                byId.put(f.id(), f);
                result.add(f);
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to load fraksi table: " + ex.getMessage());
            return result;
        }

        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, fraksi_id, name, permissions, created_at FROM fraksi_roles")) {
            while (rs.next()) {
                Fraksi f = byId.get(rs.getInt("fraksi_id"));
                if (f != null) {
                    FactionRole role = new FactionRole(
                            rs.getInt("id"),
                            f.id(),
                            rs.getString("name"),
                            FactionPermission.deserialize(rs.getString("permissions")),
                            rs.getLong("created_at")
                    );
                    f.roles().put(role.id(), role);
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to load fraksi_roles table: " + ex.getMessage());
        }

        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT player_uuid, player_name, fraksi_id, role_id FROM fraksi_members")) {
            while (rs.next()) {
                Fraksi f = byId.get(rs.getInt("fraksi_id"));
                if (f != null) {
                    UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                    f.members().put(uuid, rs.getString("player_name"));
                    int roleId = rs.getInt("role_id");
                    if (!rs.wasNull() && f.roles().containsKey(roleId) && !f.isLeader(uuid)) {
                        f.memberRoles().put(uuid, roleId);
                    }
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to load fraksi_members table: " + ex.getMessage());
        }

        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT fraksi_a, fraksi_b FROM fraksi_allies")) {
            while (rs.next()) {
                Fraksi a = byId.get(rs.getInt("fraksi_a"));
                Fraksi b = byId.get(rs.getInt("fraksi_b"));
                if (a != null && b != null) {
                    a.allies().add(b.id());
                    b.allies().add(a.id());
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to load fraksi_allies table: " + ex.getMessage());
        }

        return result;
    }

    public synchronized int createFraksi(String name, UUID leaderUuid, String leaderName,
                                         int maxMembers, String colorId, long createdAt) {
        if (connection == null) {
            return -1;
        }
        try {
            connection.setAutoCommit(false);
            int id;
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO fraksi(name, leader_uuid, created_at, max_members, color) VALUES (?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, name);
                ps.setString(2, leaderUuid.toString());
                ps.setLong(3, createdAt);
                ps.setInt(4, maxMembers);
                ps.setString(5, colorId);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        connection.rollback();
                        return -1;
                    }
                    id = keys.getInt(1);
                }
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO fraksi_members(player_uuid, player_name, fraksi_id, joined_at, role_id) VALUES (?, ?, ?, ?, NULL)")) {
                ps.setString(1, leaderUuid.toString());
                ps.setString(2, leaderName);
                ps.setInt(3, id);
                ps.setLong(4, createdAt);
                ps.executeUpdate();
            }
            connection.commit();
            return id;
        } catch (SQLException ex) {
            rollbackQuietly();
            plugin.getLogger().severe("Failed to create faction '" + name + "': " + ex.getMessage());
            return -1;
        } finally {
            restoreAutoCommit();
        }
    }

    public synchronized void updateMaxMembers(int fraksiId, int maxMembers) {
        if (connection == null) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE fraksi SET max_members = ? WHERE id = ?")) {
            ps.setInt(1, maxMembers);
            ps.setInt(2, fraksiId);
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to update max_members for faction #" + fraksiId + ": " + ex.getMessage());
        }
    }

    public synchronized void updateColor(int fraksiId, String colorId) {
        if (connection == null) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE fraksi SET color = ? WHERE id = ?")) {
            ps.setString(1, colorId);
            ps.setInt(2, fraksiId);
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to update color for faction #" + fraksiId + ": " + ex.getMessage());
        }
    }

    public synchronized boolean addMember(int fraksiId, UUID playerUuid, String playerName, long joinedAt) {
        if (connection == null) {
            return false;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO fraksi_members(player_uuid, player_name, fraksi_id, joined_at, role_id) VALUES (?, ?, ?, ?, NULL)")) {
            ps.setString(1, playerUuid.toString());
            ps.setString(2, playerName);
            ps.setInt(3, fraksiId);
            ps.setLong(4, joinedAt);
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to add faction member: " + ex.getMessage());
            return false;
        }
    }

    public synchronized void removeMember(UUID playerUuid) {
        if (connection == null) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM fraksi_members WHERE player_uuid = ?")) {
            ps.setString(1, playerUuid.toString());
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to remove faction member: " + ex.getMessage());
        }
    }

    public synchronized void updateMemberName(UUID playerUuid, String playerName) {
        if (connection == null) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE fraksi_members SET player_name = ? WHERE player_uuid = ?")) {
            ps.setString(1, playerName);
            ps.setString(2, playerUuid.toString());
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().warning("Failed to update faction member name: " + ex.getMessage());
        }
    }

    public synchronized void setMemberRole(UUID playerUuid, Integer roleId) {
        if (connection == null) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE fraksi_members SET role_id = ? WHERE player_uuid = ?")) {
            if (roleId == null) {
                ps.setNull(1, Types.INTEGER);
            } else {
                ps.setInt(1, roleId);
            }
            ps.setString(2, playerUuid.toString());
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to update member role: " + ex.getMessage());
        }
    }

    public synchronized int createRole(int fraksiId, String name, Set<FactionPermission> perms, long createdAt) {
        if (connection == null) {
            return -1;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO fraksi_roles(fraksi_id, name, permissions, created_at) VALUES (?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, fraksiId);
            ps.setString(2, name);
            ps.setString(3, FactionPermission.serialize(perms));
            ps.setLong(4, createdAt);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to create faction role '" + name + "': " + ex.getMessage());
        }
        return -1;
    }

    public synchronized void updateRolePermissions(int roleId, Set<FactionPermission> perms) {
        if (connection == null) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE fraksi_roles SET permissions = ? WHERE id = ?")) {
            ps.setString(1, FactionPermission.serialize(perms));
            ps.setInt(2, roleId);
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to update role permissions #" + roleId + ": " + ex.getMessage());
        }
    }

    public synchronized void deleteRole(int roleId) {
        if (connection == null) {
            return;
        }
        try {
            connection.setAutoCommit(false);
            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE fraksi_members SET role_id = NULL WHERE role_id = ?")) {
                ps.setInt(1, roleId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM fraksi_roles WHERE id = ?")) {
                ps.setInt(1, roleId);
                ps.executeUpdate();
            }
            connection.commit();
        } catch (SQLException ex) {
            rollbackQuietly();
            plugin.getLogger().severe("Failed to delete role #" + roleId + ": " + ex.getMessage());
        } finally {
            restoreAutoCommit();
        }
    }

    public synchronized boolean addAlly(int idA, int idB, long createdAt) {
        if (connection == null || idA == idB) {
            return false;
        }
        int lo = Math.min(idA, idB);
        int hi = Math.max(idA, idB);
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR IGNORE INTO fraksi_allies(fraksi_a, fraksi_b, created_at) VALUES (?, ?, ?)")) {
            ps.setInt(1, lo);
            ps.setInt(2, hi);
            ps.setLong(3, createdAt);
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to add ally (" + lo + ", " + hi + "): " + ex.getMessage());
            return false;
        }
    }

    public synchronized void removeAlly(int idA, int idB) {
        if (connection == null) {
            return;
        }
        int lo = Math.min(idA, idB);
        int hi = Math.max(idA, idB);
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM fraksi_allies WHERE fraksi_a = ? AND fraksi_b = ?")) {
            ps.setInt(1, lo);
            ps.setInt(2, hi);
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to remove ally (" + lo + ", " + hi + "): " + ex.getMessage());
        }
    }

    public synchronized void deleteFraksi(int fraksiId) {
        if (connection == null) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement("DELETE FROM fraksi WHERE id = ?")) {
            ps.setInt(1, fraksiId);
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to delete faction #" + fraksiId + ": " + ex.getMessage());
        }
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ex) {
                plugin.getLogger().warning("Failed to close faction SQLite database: " + ex.getMessage());
            } finally {
                connection = null;
            }
        }
    }

    private void rollbackQuietly() {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private void restoreAutoCommit() {
        try {
            connection.setAutoCommit(true);
        } catch (SQLException ignored) {
        }
    }

    private static String sanitizeSqlLiteral(String value) {
        if (value == null || value.isBlank()) {
            return "gold";
        }
        return value.replace("'", "");
    }
}
