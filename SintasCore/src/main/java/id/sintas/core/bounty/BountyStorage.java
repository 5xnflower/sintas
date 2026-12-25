package id.sintas.core.bounty;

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
 * Penyimpanan SQLite untuk sistem Bounty, status PvP, antrean reward, dan cooldown kill
 * (plugins/SintasCore/bounty.db).
 */
public final class BountyStorage {

    public record PlayerBountyData(String name, int bounty, boolean pvpEnabled) {
    }

    private final SintasCore plugin;
    private Connection connection;

    public BountyStorage(SintasCore plugin) {
        this.plugin = plugin;
    }

    public synchronized void init() {
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.exists() && !dataFolder.mkdirs()) {
            plugin.getLogger().warning("Gagal membuat folder data plugin: " + dataFolder.getAbsolutePath());
        }
        File dbFile = new File(dataFolder, "bounty.db");
        String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        try {
            connection = DriverManager.getConnection(url);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL;");
                st.execute("PRAGMA synchronous=NORMAL;");
                st.execute("PRAGMA busy_timeout=5000;");
                st.execute("PRAGMA temp_store=MEMORY;");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS bounty_players (
                            uuid TEXT PRIMARY KEY,
                            name TEXT NOT NULL DEFAULT '',
                            bounty INTEGER NOT NULL DEFAULT 0,
                            pvp_enabled INTEGER NOT NULL DEFAULT 0,
                            updated_at INTEGER NOT NULL DEFAULT 0
                        )
                        """);
                st.execute("""
                        CREATE TABLE IF NOT EXISTS bounty_rewards (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            killer_uuid TEXT NOT NULL,
                            victim_uuid TEXT NOT NULL,
                            victim_name TEXT NOT NULL,
                            victim_bounty INTEGER NOT NULL,
                            gold_reward INTEGER NOT NULL,
                            created_at INTEGER NOT NULL
                        )
                        """);
                st.execute("CREATE INDEX IF NOT EXISTS idx_bounty_rewards_killer ON bounty_rewards(killer_uuid, created_at)");
                st.execute("CREATE INDEX IF NOT EXISTS idx_bounty_players_top ON bounty_players(bounty DESC, updated_at ASC)");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS bounty_kill_cooldowns (
                            killer_uuid TEXT NOT NULL,
                            victim_uuid TEXT NOT NULL,
                            expires_at INTEGER NOT NULL,
                            PRIMARY KEY (killer_uuid, victim_uuid)
                        )
                        """);
            }
            purgeExpiredCooldowns(System.currentTimeMillis());
            plugin.getLogger().info("Database bounty SQLite siap: " + dbFile.getName());
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal membuka database bounty SQLite: " + ex.getMessage());
        }
    }

    public synchronized PlayerBountyData loadPlayer(UUID uuid) {
        if (connection == null) {
            return new PlayerBountyData("", 0, false);
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT name, bounty, pvp_enabled FROM bounty_players WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String name = rs.getString("name");
                    int bounty = Math.max(0, rs.getInt("bounty"));
                    boolean pvp = rs.getInt("pvp_enabled") != 0 || bounty > 0;
                    return new PlayerBountyData(name != null ? name : "", bounty, pvp);
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal memuat data bounty " + uuid + ": " + ex.getMessage());
        }
        return new PlayerBountyData("", 0, false);
    }

    public synchronized void savePlayer(UUID uuid, String name, int bounty, boolean pvpEnabled) {
        if (connection == null) {
            return;
        }
        int safeBounty = Math.max(0, bounty);
        int pvpFlag = (pvpEnabled || safeBounty > 0) ? 1 : 0;
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO bounty_players(uuid, name, bounty, pvp_enabled, updated_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(uuid) DO UPDATE SET
                    name = excluded.name,
                    bounty = excluded.bounty,
                    pvp_enabled = excluded.pvp_enabled,
                    updated_at = excluded.updated_at
                """)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name != null ? name : "");
            ps.setInt(3, safeBounty);
            ps.setInt(4, pvpFlag);
            ps.setLong(5, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal menyimpan data bounty " + uuid + ": " + ex.getMessage());
        }
    }

    public synchronized List<BountyTopEntry> loadTopBounties(int limit) {
        List<BountyTopEntry> list = new ArrayList<>();
        if (connection == null || limit <= 0) {
            return list;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT uuid, name, bounty FROM bounty_players WHERE bounty > 0 ORDER BY bounty DESC, updated_at ASC LIMIT ?")) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("uuid"));
                    String name = rs.getString("name");
                    int bounty = rs.getInt("bounty");
                    list.add(new BountyTopEntry(uuid, name != null && !name.isBlank() ? name : uuid.toString(), bounty));
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal memuat top bounty: " + ex.getMessage());
        }
        return list;
    }

    public synchronized List<BountyReward> loadRewards(UUID killerUuid) {
        List<BountyReward> list = new ArrayList<>();
        if (connection == null) {
            return list;
        }
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT id, killer_uuid, victim_uuid, victim_name, victim_bounty, gold_reward, created_at
                FROM bounty_rewards
                WHERE killer_uuid = ?
                ORDER BY created_at ASC, id ASC
                """)) {
            ps.setString(1, killerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new BountyReward(
                            rs.getLong("id"),
                            UUID.fromString(rs.getString("killer_uuid")),
                            UUID.fromString(rs.getString("victim_uuid")),
                            rs.getString("victim_name"),
                            rs.getInt("victim_bounty"),
                            rs.getInt("gold_reward"),
                            rs.getLong("created_at")
                    ));
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal memuat reward bounty " + killerUuid + ": " + ex.getMessage());
        }
        return list;
    }

    public synchronized int countRewards(UUID killerUuid) {
        if (connection == null) {
            return 0;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT COUNT(*) FROM bounty_rewards WHERE killer_uuid = ?")) {
            ps.setString(1, killerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal menghitung reward bounty " + killerUuid + ": " + ex.getMessage());
        }
        return 0;
    }

    public synchronized int sumRewardGold(UUID killerUuid) {
        if (connection == null) {
            return 0;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT COALESCE(SUM(gold_reward), 0) FROM bounty_rewards WHERE killer_uuid = ?")) {
            ps.setString(1, killerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal menjumlah reward gold " + killerUuid + ": " + ex.getMessage());
        }
        return 0;
    }

    public synchronized void addReward(UUID killerUuid, UUID victimUuid, String victimName,
                                       int victimBounty, int goldReward, long createdAt) {
        if (connection == null) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO bounty_rewards(killer_uuid, victim_uuid, victim_name, victim_bounty, gold_reward, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            ps.setString(1, killerUuid.toString());
            ps.setString(2, victimUuid.toString());
            ps.setString(3, victimName != null ? victimName : "Unknown");
            ps.setInt(4, Math.max(0, victimBounty));
            ps.setInt(5, Math.max(0, goldReward));
            ps.setLong(6, createdAt);
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal menambah reward bounty " + killerUuid + ": " + ex.getMessage());
        }
    }

    public synchronized boolean deleteReward(long rewardId, UUID killerUuid) {
        if (connection == null) {
            return false;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM bounty_rewards WHERE id = ? AND killer_uuid = ?")) {
            ps.setLong(1, rewardId);
            ps.setString(2, killerUuid.toString());
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal menghapus reward bounty #" + rewardId + ": " + ex.getMessage());
            return false;
        }
    }

    public synchronized long getKillCooldownExpiry(UUID killerUuid, UUID victimUuid) {
        if (connection == null) {
            return 0L;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT expires_at FROM bounty_kill_cooldowns WHERE killer_uuid = ? AND victim_uuid = ?")) {
            ps.setString(1, killerUuid.toString());
            ps.setString(2, victimUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getLong("expires_at");
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal memuat cooldown kill: " + ex.getMessage());
        }
        return 0L;
    }

    public synchronized void setKillCooldown(UUID killerUuid, UUID victimUuid, long expiresAt) {
        if (connection == null) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO bounty_kill_cooldowns(killer_uuid, victim_uuid, expires_at)
                VALUES (?, ?, ?)
                ON CONFLICT(killer_uuid, victim_uuid) DO UPDATE SET
                    expires_at = excluded.expires_at
                """)) {
            ps.setString(1, killerUuid.toString());
            ps.setString(2, victimUuid.toString());
            ps.setLong(3, expiresAt);
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal menyimpan cooldown kill: " + ex.getMessage());
        }
    }

    public synchronized void purgeExpiredCooldowns(long now) {
        if (connection == null) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "DELETE FROM bounty_kill_cooldowns WHERE expires_at <= ?")) {
            ps.setLong(1, now);
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().warning("Gagal membersihkan cooldown kill kadaluarsa: " + ex.getMessage());
        }
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ex) {
                plugin.getLogger().warning("Gagal menutup database bounty SQLite: " + ex.getMessage());
            } finally {
                connection = null;
            }
        }
    }
}
