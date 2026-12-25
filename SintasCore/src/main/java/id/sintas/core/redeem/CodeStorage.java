package id.sintas.core.redeem;

import id.sintas.core.SintasCore;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Penyimpanan SQLite untuk sistem /redeem Code (plugins/SintasCore/codes.db).
 * Semua klaim dijalankan dalam satu transaksi atomik agar bebas dupe &amp; race condition.
 */
public final class CodeStorage {

    public enum ClaimResult {
        SUCCESS,
        NOT_FOUND,
        EXPIRED,
        MAX_USES,
        ALREADY_CLAIMED,
        ERROR
    }

    private final SintasCore plugin;
    private Connection connection;

    public CodeStorage(SintasCore plugin) {
        this.plugin = plugin;
    }

    public synchronized void init() {
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.exists() && !dataFolder.mkdirs()) {
            plugin.getLogger().warning("Failed to create data folder: " + dataFolder.getAbsolutePath());
        }
        File dbFile = new File(dataFolder, "codes.db");
        String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        try {
            connection = DriverManager.getConnection(url);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode = WAL;");
                st.execute("PRAGMA synchronous = NORMAL;");
                st.execute("PRAGMA busy_timeout = 5000;");
                st.execute("PRAGMA temp_store = MEMORY;");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS redeem_codes (
                            code TEXT PRIMARY KEY COLLATE NOCASE,
                            gold_amount INTEGER NOT NULL DEFAULT 0,
                            items_base64 TEXT NOT NULL DEFAULT '',
                            max_uses INTEGER NOT NULL DEFAULT 0,
                            uses INTEGER NOT NULL DEFAULT 0,
                            expires_at INTEGER NOT NULL DEFAULT 0,
                            enabled INTEGER NOT NULL DEFAULT 1,
                            created_at INTEGER NOT NULL,
                            source TEXT NOT NULL DEFAULT 'ADMIN'
                        )
                        """);
                st.execute("""
                        CREATE TABLE IF NOT EXISTS code_claims (
                            code TEXT NOT NULL COLLATE NOCASE,
                            player_uuid TEXT NOT NULL,
                            player_name TEXT NOT NULL,
                            claimed_at INTEGER NOT NULL,
                            PRIMARY KEY (code, player_uuid)
                        )
                        """);
                st.execute("CREATE INDEX IF NOT EXISTS idx_code_claims_player ON code_claims(player_uuid)");
            }
            plugin.getLogger().info("Database codes SQLite ready: " + dbFile.getName());
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to open codes SQLite database: " + ex.getMessage());
        }
    }

    public synchronized void upsertConfigCode(String rawCode, int goldAmount, List<ItemStack> items,
                                              int maxUses, long expiresAt) {
        if (connection == null) {
            return;
        }
        String code = normalize(rawCode);
        String encoded = encodeItems(items);
        long now = System.currentTimeMillis();
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO redeem_codes(code, gold_amount, items_base64, max_uses, uses, expires_at, enabled, created_at, source)
                VALUES (?, ?, ?, ?, 0, ?, 1, ?, 'CONFIG')
                ON CONFLICT(code) DO UPDATE SET
                    gold_amount = excluded.gold_amount,
                    items_base64 = excluded.items_base64,
                    max_uses = excluded.max_uses,
                    expires_at = excluded.expires_at,
                    enabled = 1,
                    source = 'CONFIG'
                """)) {
            ps.setString(1, code);
            ps.setInt(2, Math.max(0, goldAmount));
            ps.setString(3, encoded);
            ps.setInt(4, Math.max(0, maxUses));
            ps.setLong(5, Math.max(0L, expiresAt));
            ps.setLong(6, now);
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to upsert config code '" + code + "': " + ex.getMessage());
        }
    }

    public synchronized boolean createAdminCode(String rawCode, int goldAmount, List<ItemStack> items,
                                                  int maxUses, long expiresAt) {
        if (connection == null) {
            return false;
        }
        String code = normalize(rawCode);
        String encoded = encodeItems(items);
        long now = System.currentTimeMillis();
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT OR IGNORE INTO redeem_codes(code, gold_amount, items_base64, max_uses, uses, expires_at, enabled, created_at, source)
                VALUES (?, ?, ?, ?, 0, ?, 1, ?, 'ADMIN')
                """)) {
            ps.setString(1, code);
            ps.setInt(2, Math.max(0, goldAmount));
            ps.setString(3, encoded);
            ps.setInt(4, Math.max(0, maxUses));
            ps.setLong(5, Math.max(0L, expiresAt));
            ps.setLong(6, now);
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to create admin code '" + code + "': " + ex.getMessage());
            return false;
        }
    }

    public synchronized boolean updateItems(String rawCode, List<ItemStack> items) {
        if (connection == null) {
            return false;
        }
        String code = normalize(rawCode);
        String encoded = encodeItems(items);
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE redeem_codes SET items_base64 = ? WHERE code = ?")) {
            ps.setString(1, encoded);
            ps.setString(2, code);
            return ps.executeUpdate() > 0;
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to update items for code '" + code + "': " + ex.getMessage());
            return false;
        }
    }

    public synchronized boolean deleteCode(String rawCode) {
        if (connection == null) {
            return false;
        }
        String code = normalize(rawCode);
        try {
            connection.setAutoCommit(false);
            int deleted;
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM redeem_codes WHERE code = ?")) {
                ps.setString(1, code);
                deleted = ps.executeUpdate();
            }
            if (deleted > 0) {
                try (PreparedStatement ps = connection.prepareStatement(
                        "DELETE FROM code_claims WHERE code = ?")) {
                    ps.setString(1, code);
                    ps.executeUpdate();
                }
            }
            connection.commit();
            return deleted > 0;
        } catch (SQLException ex) {
            rollbackQuietly();
            plugin.getLogger().severe("Failed to delete code '" + code + "': " + ex.getMessage());
            return false;
        } finally {
            restoreAutoCommit();
        }
    }

    public synchronized RedeemCode getCode(String rawCode) {
        if (connection == null || rawCode == null || rawCode.isBlank()) {
            return null;
        }
        String code = normalize(rawCode);
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT code, gold_amount, items_base64, max_uses, uses, expires_at, enabled, created_at, source
                FROM redeem_codes
                WHERE code = ?
                """)) {
            ps.setString(1, code);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to load code '" + code + "': " + ex.getMessage());
        }
        return null;
    }

    public synchronized List<RedeemCode> listCodes() {
        List<RedeemCode> list = new ArrayList<>();
        if (connection == null) {
            return list;
        }
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("""
                     SELECT code, gold_amount, items_base64, max_uses, uses, expires_at, enabled, created_at, source
                     FROM redeem_codes
                     ORDER BY created_at DESC, code ASC
                     """)) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to list redeem codes: " + ex.getMessage());
        }
        return list;
    }

    public synchronized boolean hasClaimed(String rawCode, UUID playerUuid) {
        if (connection == null) {
            return false;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT 1 FROM code_claims WHERE code = ? AND player_uuid = ? LIMIT 1")) {
            ps.setString(1, normalize(rawCode));
            ps.setString(2, playerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to check code claim: " + ex.getMessage());
            return true; // fail-closed untuk anti-dupe
        }
    }

    public synchronized int countPlayerClaims(UUID playerUuid) {
        if (connection == null) {
            return 0;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT COUNT(*) FROM code_claims WHERE player_uuid = ?")) {
            ps.setString(1, playerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().warning("Failed to count player claims: " + ex.getMessage());
        }
        return 0;
    }

    /**
     * Klaim kode secara atomik dalam satu transaksi SQLite.
     * Menjamin 1x klaim per pemain dan tidak pernah melebihi max_uses.
     */
    public synchronized ClaimResult tryClaimCode(String rawCode, UUID playerUuid, String playerName, long now) {
        if (connection == null) {
            return ClaimResult.ERROR;
        }
        String code = normalize(rawCode);
        try {
            connection.setAutoCommit(false);

            boolean enabled;
            int maxUses;
            int uses;
            long expiresAt;
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT enabled, max_uses, uses, expires_at FROM redeem_codes WHERE code = ?")) {
                ps.setString(1, code);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        connection.rollback();
                        return ClaimResult.NOT_FOUND;
                    }
                    enabled = rs.getInt("enabled") != 0;
                    maxUses = rs.getInt("max_uses");
                    uses = rs.getInt("uses");
                    expiresAt = rs.getLong("expires_at");
                }
            }

            if (!enabled) {
                connection.rollback();
                return ClaimResult.NOT_FOUND;
            }
            if (expiresAt > 0L && now >= expiresAt) {
                connection.rollback();
                return ClaimResult.EXPIRED;
            }
            if (maxUses > 0 && uses >= maxUses) {
                connection.rollback();
                return ClaimResult.MAX_USES;
            }

            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT 1 FROM code_claims WHERE code = ? AND player_uuid = ? LIMIT 1")) {
                ps.setString(1, code);
                ps.setString(2, playerUuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        connection.rollback();
                        return ClaimResult.ALREADY_CLAIMED;
                    }
                }
            }

            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO code_claims(code, player_uuid, player_name, claimed_at) VALUES (?, ?, ?, ?)")) {
                ps.setString(1, code);
                ps.setString(2, playerUuid.toString());
                ps.setString(3, playerName);
                ps.setLong(4, now);
                ps.executeUpdate();
            }

            try (PreparedStatement ps = connection.prepareStatement("""
                    UPDATE redeem_codes
                    SET uses = uses + 1
                    WHERE code = ? AND enabled = 1 AND (max_uses <= 0 OR uses < max_uses)
                    """)) {
                ps.setString(1, code);
                if (ps.executeUpdate() != 1) {
                    connection.rollback();
                    return ClaimResult.MAX_USES;
                }
            }

            connection.commit();
            return ClaimResult.SUCCESS;
        } catch (SQLException ex) {
            rollbackQuietly();
            plugin.getLogger().severe("Failed atomic claim for code '" + code + "': " + ex.getMessage());
            return ClaimResult.ERROR;
        } finally {
            restoreAutoCommit();
        }
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ex) {
                plugin.getLogger().warning("Failed to close codes SQLite database: " + ex.getMessage());
            } finally {
                connection = null;
            }
        }
    }

    private RedeemCode mapRow(ResultSet rs) throws SQLException {
        return new RedeemCode(
                rs.getString("code"),
                Math.max(0, rs.getInt("gold_amount")),
                decodeItems(rs.getString("items_base64")),
                Math.max(0, rs.getInt("max_uses")),
                Math.max(0, rs.getInt("uses")),
                Math.max(0L, rs.getLong("expires_at")),
                rs.getInt("enabled") != 0,
                rs.getLong("created_at"),
                rs.getString("source")
        );
    }

    private static String encodeItems(List<ItemStack> items) {
        if (items == null || items.isEmpty()) {
            return "";
        }
        ItemStack[] arr = items.stream()
                .filter(item -> item != null && !item.getType().isAir())
                .map(ItemStack::clone)
                .toArray(ItemStack[]::new);
        if (arr.length == 0) {
            return "";
        }
        return Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(arr));
    }

    private List<ItemStack> decodeItems(String base64) {
        if (base64 == null || base64.isBlank()) {
            return List.of();
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(base64);
            ItemStack[] decoded = ItemStack.deserializeItemsFromBytes(bytes);
            List<ItemStack> list = new ArrayList<>(decoded.length);
            for (ItemStack item : decoded) {
                if (item != null && !item.getType().isAir()) {
                    list.add(item);
                }
            }
            return list;
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Failed to decode redeem code items: " + ex.getMessage());
            return List.of();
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

    public static String normalize(String raw) {
        return raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
    }
}
