package id.sintas.core.perk;

import id.sintas.core.SintasCore;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Base64;
import java.util.UUID;

/**
 * SQLite storage for per-player extra Enderchest slots (plugins/SintasCore/enderchest.db).
 */
public final class ExtraEnderchestStorage {

    private final SintasCore plugin;
    private Connection connection;

    public ExtraEnderchestStorage(SintasCore plugin) {
        this.plugin = plugin;
    }

    public synchronized void init() {
        File folder = plugin.getDataFolder();
        if (!folder.exists() && !folder.mkdirs()) {
            plugin.getLogger().warning("Could not create plugin data folder for enderchest.db.");
        }
        File dbFile = new File(folder, "enderchest.db");
        try {
            Class.forName("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL;");
                st.execute("PRAGMA synchronous=NORMAL;");
                st.execute("PRAGMA busy_timeout=5000;");
                st.execute("PRAGMA temp_store=MEMORY;");
                st.execute("""
                        CREATE TABLE IF NOT EXISTS extra_enderchest (
                            player_uuid TEXT PRIMARY KEY,
                            items_base64 TEXT NOT NULL DEFAULT '',
                            updated_at INTEGER NOT NULL
                        );
                        """);
            }
        } catch (ClassNotFoundException | SQLException ex) {
            plugin.getLogger().severe("Failed to initialize enderchest.db: " + ex.getMessage());
        }
    }

    public synchronized ItemStack[] loadExtraItems(UUID uuid, int maxSize) {
        ItemStack[] out = new ItemStack[maxSize];
        if (connection == null) {
            return out;
        }
        String sql = "SELECT items_base64 FROM extra_enderchest WHERE player_uuid = ?;";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String base64 = rs.getString("items_base64");
                    if (base64 != null && !base64.isBlank()) {
                        byte[] bytes = Base64.getDecoder().decode(base64);
                        ItemStack[] decoded = ItemStack.deserializeItemsFromBytes(bytes);
                        int copyLen = Math.min(decoded.length, maxSize);
                        for (int i = 0; i < copyLen; i++) {
                            ItemStack item = decoded[i];
                            out[i] = (item != null && !item.getType().isAir()) ? item : null;
                        }
                    }
                }
            }
        } catch (SQLException | IllegalArgumentException ex) {
            plugin.getLogger().severe("Failed to load extra enderchest for " + uuid + ": " + ex.getMessage());
        }
        return out;
    }

    public synchronized boolean hasStoredItems(UUID uuid) {
        ItemStack[] items = loadExtraItems(uuid, 27);
        for (ItemStack item : items) {
            if (item != null && !item.getType().isAir()) {
                return true;
            }
        }
        return false;
    }

    public synchronized void saveExtraItems(UUID uuid, ItemStack[] items) {
        if (connection == null) {
            return;
        }
        int lastNonEmpty = -1;
        if (items != null) {
            for (int i = 0; i < items.length; i++) {
                if (items[i] != null && !items[i].getType().isAir()) {
                    lastNonEmpty = i;
                }
            }
        }
        String encoded = "";
        if (lastNonEmpty >= 0) {
            ItemStack[] trimmed = new ItemStack[lastNonEmpty + 1];
            for (int i = 0; i <= lastNonEmpty; i++) {
                ItemStack item = items[i];
                trimmed[i] = (item != null && !item.getType().isAir()) ? item.clone() : ItemStack.empty();
            }
            encoded = Base64.getEncoder().encodeToString(ItemStack.serializeItemsAsBytes(trimmed));
        }

        String sql = """
                INSERT INTO extra_enderchest (player_uuid, items_base64, updated_at)
                VALUES (?, ?, ?)
                ON CONFLICT(player_uuid) DO UPDATE SET
                    items_base64 = excluded.items_base64,
                    updated_at = excluded.updated_at;
                """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, encoded);
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException ex) {
            plugin.getLogger().severe("Failed to save extra enderchest for " + uuid + ": " + ex.getMessage());
        }
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ex) {
                plugin.getLogger().warning("Failed to close enderchest.db: " + ex.getMessage());
            }
            connection = null;
        }
    }
}
