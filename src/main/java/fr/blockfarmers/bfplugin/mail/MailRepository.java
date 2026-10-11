package fr.blockfarmers.bfplugin.mail;

import fr.blockfarmers.bfplugin.database.Database;
import org.bukkit.inventory.ItemStack;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

public final class MailRepository {

    public record PendingItem(byte[] data, String sender, String reason) {
    }

    private final Database database;
    private final Logger logger;

    public MailRepository(Database database, Logger logger) {
        this.database = database;
        this.logger = logger;
    }

    private String mailTable() {
        return database.table("mail");
    }

    private String templateTable() {
        return database.table("mail_templates");
    }

    public void createTables() throws SQLException {
        try (Connection connection = database.getConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + mailTable() + " ("
                    + "id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,"
                    + "player_uuid CHAR(36) NOT NULL,"
                    + "item MEDIUMBLOB NOT NULL,"
                    + "sender VARCHAR(64) NULL,"
                    + "reason VARCHAR(255) NULL,"
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                    + "INDEX idx_player (player_uuid)"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + templateTable() + " ("
                    + "name VARCHAR(64) NOT NULL PRIMARY KEY,"
                    + "item MEDIUMBLOB NOT NULL,"
                    + "created_by VARCHAR(64) NULL,"
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP"
                    + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        }
    }

    public void insert(UUID player, List<PendingItem> items) throws SQLException {
        if (items.isEmpty()) {
            return;
        }
        String sql = "INSERT INTO " + mailTable() + " (player_uuid, item, sender, reason) VALUES (?, ?, ?, ?)";
        try (Connection connection = database.getConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                for (PendingItem item : items) {
                    ps.setString(1, player.toString());
                    ps.setBytes(2, item.data());
                    ps.setString(3, truncate(item.sender(), 64));
                    ps.setString(4, truncate(item.reason(), 255));
                    ps.addBatch();
                }
                ps.executeBatch();
                connection.commit();
            } catch (SQLException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public List<MailEntry> fetch(UUID player) throws SQLException {
        List<MailEntry> entries = new ArrayList<>();
        String sql = "SELECT id, item, sender, reason, created_at FROM " + mailTable()
                + " WHERE player_uuid = ? ORDER BY id";
        try (Connection connection = database.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, player.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long id = rs.getLong("id");
                    ItemStack item;
                    try {
                        item = ItemStack.deserializeBytes(rs.getBytes("item"));
                    } catch (Exception e) {
                        logger.warning("Objet #" + id + " illisible pour " + player + " (ignoré) : " + e.getMessage());
                        continue;
                    }
                    Timestamp created = rs.getTimestamp("created_at");
                    entries.add(new MailEntry(id, player, item,
                            rs.getString("sender"), rs.getString("reason"),
                            created == null ? Instant.now() : created.toInstant()));
                }
            }
        }
        return entries;
    }

    public int count(UUID player) throws SQLException {
        String sql = "SELECT COUNT(*) FROM " + mailTable() + " WHERE player_uuid = ?";
        try (Connection connection = database.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, player.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public boolean delete(long id, UUID player) throws SQLException {
        String sql = "DELETE FROM " + mailTable() + " WHERE id = ? AND player_uuid = ?";
        try (Connection connection = database.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, id);
            ps.setString(2, player.toString());
            return ps.executeUpdate() == 1;
        }
    }

    public Set<Long> deleteMany(List<Long> ids, UUID player) throws SQLException {
        Set<Long> deleted = new HashSet<>();
        String sql = "DELETE FROM " + mailTable() + " WHERE id = ? AND player_uuid = ?";
        try (Connection connection = database.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            for (long id : ids) {
                ps.setLong(1, id);
                ps.setString(2, player.toString());
                if (ps.executeUpdate() == 1) {
                    deleted.add(id);
                }
            }
        }
        return deleted;
    }

    public Map<String, ItemStack> loadTemplates() throws SQLException {
        Map<String, ItemStack> templates = new HashMap<>();
        try (Connection connection = database.getConnection();
             PreparedStatement ps = connection.prepareStatement("SELECT name, item FROM " + templateTable());
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String name = rs.getString("name");
                try {
                    templates.put(name, ItemStack.deserializeBytes(rs.getBytes("item")));
                } catch (Exception e) {
                    logger.warning("Modèle '" + name + "' illisible (ignoré) : " + e.getMessage());
                }
            }
        }
        return templates;
    }

    public void saveTemplate(String name, byte[] data, String createdBy) throws SQLException {
        String sql = "INSERT INTO " + templateTable() + " (name, item, created_by) VALUES (?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE item = VALUES(item), created_by = VALUES(created_by)";
        try (Connection connection = database.getConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, name);
            ps.setBytes(2, data);
            ps.setString(3, truncate(createdBy, 64));
            ps.executeUpdate();
        }
    }

    public boolean deleteTemplate(String name) throws SQLException {
        try (Connection connection = database.getConnection();
             PreparedStatement ps = connection.prepareStatement("DELETE FROM " + templateTable() + " WHERE name = ?")) {
            ps.setString(1, name);
            return ps.executeUpdate() > 0;
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
