package id.sintas.core.wallet;

import id.sintas.core.SintasCore;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

/**
 * Penyimpanan SQLite untuk saldo Gold Ingot /wallet (plugins/SintasCore/wallets.db).
 */
public final class WalletStorage {

    private final SintasCore plugin;
    private Connection connection;

    public WalletStorage(SintasCore plugin) {
        this.plugin = plugin;
    }

    public synchronized void init() {
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.exists() && !dataFolder.mkdirs()) {
            plugin.getLogger().warning("Gagal membuat folder data plugin: " + dataFolder.getAbsolutePath());
        }
        File dbFile = new File(dataFolder, "wallets.db");
        String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        try {
            connection = DriverManager.getConnection(url);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL;");
                st.execute("PRAGMA synchronous=NORMAL;");
                st.execute("PRAGMA busy_timeout=5000;");
                st.execute("PRAGMA temp_store=MEMORY;");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS wallets (
                            uuid TEXT PRIMARY KEY,
                            balance INTEGER NOT NULL DEFAULT 0,
                            updated_at INTEGER NOT NULL DEFAULT 0
                        )
                        """);
            }
            plugin.getLogger().info("Database wallet SQLite siap: " + dbFile.getName());
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal membuka database wallet SQLite: " + ex.getMessage());
        }
    }

    public synchronized int loadBalance(UUID uuid) {
        if (connection == null) {
            return 0;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT balance FROM wallets WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Math.max(0, rs.getInt("balance"));
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal memuat saldo wallet " + uuid + ": " + ex.getMessage());
        }
        return 0;
    }

    public synchronized void saveBalance(UUID uuid, int balance) {
        if (connection == null) {
            return;
        }
        int safeBalance = Math.max(0, balance);
        try (PreparedStatement ps = connection.prepareStatement("""
                INSERT INTO wallets(uuid, balance, updated_at)
                VALUES (?, ?, ?)
                ON CONFLICT(uuid) DO UPDATE SET
                    balance = excluded.balance,
                    updated_at = excluded.updated_at
                """)) {
            ps.setString(1, uuid.toString());
            ps.setInt(2, safeBalance);
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Gagal menyimpan saldo wallet " + uuid + ": " + ex.getMessage());
        }
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ex) {
                plugin.getLogger().warning("Gagal menutup database wallet SQLite: " + ex.getMessage());
            } finally {
                connection = null;
            }
        }
    }
}
