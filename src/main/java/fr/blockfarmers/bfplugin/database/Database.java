package fr.blockfarmers.bfplugin.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import fr.blockfarmers.bfplugin.BFPlugin;
import org.bukkit.configuration.ConfigurationSection;

import java.sql.Connection;
import java.sql.SQLException;

public final class Database {

    private final BFPlugin plugin;
    private HikariDataSource dataSource;
    private String tablePrefix = "bf_";

    public Database(BFPlugin plugin) {
        this.plugin = plugin;
    }

    public void connect() {
        ConfigurationSection cfg = plugin.getConfig().getConfigurationSection("database");
        if (cfg == null) {
            throw new IllegalStateException("Section 'database' manquante dans config.yml");
        }

        String prefix = cfg.getString("table-prefix", "bf_");
        if (!prefix.matches("[A-Za-z0-9_]*")) {
            throw new IllegalStateException("table-prefix invalide : lettres, chiffres et _ uniquement");
        }
        this.tablePrefix = prefix;

        String host = cfg.getString("host", "localhost");
        int port = cfg.getInt("port", 3306);
        String name = cfg.getString("name", "minecraft");

        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("BFPlugin-MariaDB");
        hikari.setDriverClassName("org.mariadb.jdbc.Driver");
        hikari.setJdbcUrl("jdbc:mariadb://" + host + ":" + port + "/" + name);
        hikari.setUsername(cfg.getString("user", "root"));
        hikari.setPassword(cfg.getString("password", ""));
        hikari.setMaximumPoolSize(Math.max(2, cfg.getInt("pool-size", 6)));
        hikari.setMinimumIdle(1);
        hikari.setConnectionTimeout(10_000);
        hikari.setMaxLifetime(1_800_000);
        hikari.setKeepaliveTime(300_000);

        ConfigurationSection props = cfg.getConfigurationSection("properties");
        if (props != null) {
            for (String key : props.getKeys(false)) {
                hikari.addDataSourceProperty(key, String.valueOf(props.get(key)));
            }
        }

        this.dataSource = new HikariDataSource(hikari);
    }

    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    public String table(String name) {
        return tablePrefix + name;
    }

    public void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }
}
