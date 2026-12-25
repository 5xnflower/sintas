package id.sintas.core.report;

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
 * Penyimpanan SQLite untuk riwayat /report (plugins/SintasCore/reports.db).
 */
public final class ReportStorage {

    private final SintasCore plugin;
    private Connection connection;

    public ReportStorage(SintasCore plugin) {
        this.plugin = plugin;
    }

    public synchronized void init() {
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.exists() && !dataFolder.mkdirs()) {
            plugin.getLogger().warning("Failed to create data folder: " + dataFolder.getAbsolutePath());
        }
        File dbFile = new File(dataFolder, "reports.db");
        String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        try {
            connection = DriverManager.getConnection(url);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode = WAL;");
                st.execute("PRAGMA synchronous = NORMAL;");
                st.execute("PRAGMA busy_timeout = 5000;");
                st.execute("PRAGMA temp_store = MEMORY;");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS reports (
                            id INTEGER PRIMARY KEY AUTOINCREMENT,
                            reporter_uuid TEXT NOT NULL,
                            reporter_name TEXT NOT NULL,
                            message TEXT NOT NULL,
                            world TEXT NOT NULL,
                            x INTEGER NOT NULL,
                            y INTEGER NOT NULL,
                            z INTEGER NOT NULL,
                            created_at INTEGER NOT NULL
                        )
                        """);
                st.execute("CREATE INDEX IF NOT EXISTS idx_reports_created ON reports(created_at DESC)");
                st.execute("CREATE INDEX IF NOT EXISTS idx_reports_reporter ON reports(reporter_uuid, created_at DESC)");
            }
            plugin.getLogger().info("Database reports SQLite ready: " + dbFile.getName());
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to open reports SQLite database: " + ex.getMessage());
        }
    }

    public synchronized long saveReport(UUID reporterUuid, String reporterName, String message,
                                        String world, int x, int y, int z, long createdAt) {
        if (connection == null) {
            return -1L;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO reports(reporter_uuid, reporter_name, message, world, x, y, z, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, reporterUuid.toString());
            ps.setString(2, reporterName);
            ps.setString(3, message);
            ps.setString(4, world);
            ps.setInt(5, x);
            ps.setInt(6, y);
            ps.setInt(7, z);
            ps.setLong(8, createdAt);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to save report from " + reporterName + ": " + ex.getMessage());
        }
        return -1L;
    }

    public synchronized List<ReportEntry> loadRecent(int limit) {
        List<ReportEntry> list = new ArrayList<>();
        if (connection == null || limit <= 0) {
            return list;
        }
        try (PreparedStatement ps = connection.prepareStatement("""
                SELECT id, reporter_uuid, reporter_name, message, world, x, y, z, created_at
                FROM reports
                ORDER BY created_at DESC, id DESC
                LIMIT ?
                """)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new ReportEntry(
                            rs.getLong("id"),
                            UUID.fromString(rs.getString("reporter_uuid")),
                            rs.getString("reporter_name"),
                            rs.getString("message"),
                            rs.getString("world"),
                            rs.getInt("x"),
                            rs.getInt("y"),
                            rs.getInt("z"),
                            rs.getLong("created_at")
                    ));
                }
            }
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to load recent reports: " + ex.getMessage());
        }
        return list;
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ex) {
                plugin.getLogger().warning("Failed to close reports SQLite database: " + ex.getMessage());
            } finally {
                connection = null;
            }
        }
    }
}
