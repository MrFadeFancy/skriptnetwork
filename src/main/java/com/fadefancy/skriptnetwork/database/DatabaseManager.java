package com.fadefancy.skriptnetwork.database;

import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.configuration.file.FileConfiguration;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

/**
 * Manages the SQLite or MySQL database interactions for the plugin.
 * Uses HikariCP for connection pooling to ensure efficient database queries.
 */
public class DatabaseManager {

    private final SkriptNetworkAddon plugin;
    private HikariDataSource dataSource;

    /**
     * Constructs the DatabaseManager, initializes the connection pool,
     * and sets up the required tables.
     *
     * @param plugin The main SkriptNetworkAddon instance.
     */
    public DatabaseManager(SkriptNetworkAddon plugin) {
        this.plugin = plugin;
        connect();
        createTable();
    }

    /**
     * Establishes the database connection based on the plugin's configuration.
     * Supports both remote MySQL databases and local SQLite files.
     */
    private void connect() {
        FileConfiguration config = plugin.getConfig();
        String type = config.getString("database.type", "SQLITE");

        HikariConfig hikariConfig = new HikariConfig();

        if (type.toUpperCase().contains("MYSQL")) {
            // Configure connection for MySQL
            String host = config.getString("database.mysql.host");
            int port = config.getInt("database.mysql.port");
            String database = config.getString("database.mysql.database");
            String username = config.getString("database.mysql.username");
            String password = config.getString("database.mysql.password");

            hikariConfig.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + database
                    + "?useSSL=false&allowPublicKeyRetrieval=true");
            hikariConfig.setUsername(username);
            hikariConfig.setPassword(password);

            // Performance optimizations for MySQL
            hikariConfig.addDataSourceProperty("cachePrepStmts", "true");
            hikariConfig.addDataSourceProperty("prepStmtCacheSize", "250");
            hikariConfig.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        } else {
            // Configure connection for Local SQLite
            String filePath = config.getString("database.sqlite.file", "");

            if (filePath.isEmpty()) {
                if (!plugin.getDataFolder().exists()) {
                    plugin.getDataFolder().mkdirs();
                }
                filePath = plugin.getDataFolder().getAbsolutePath() + "/database.db";
            }

            hikariConfig.setJdbcUrl("jdbc:sqlite:" + filePath);
            hikariConfig.setDriverClassName("org.sqlite.JDBC");

            // SQLite does not support highly concurrent pool sizes well
            hikariConfig.setMaximumPoolSize(1);
        }

        dataSource = new HikariDataSource(hikariConfig);
    }

    /**
     * Creates the necessary database tables if they do not already exist.
     * This ensures schema integrity before executing any queries.
     */
    private void createTable() {
        try (Connection conn = getConnection();
                PreparedStatement stmt = conn.prepareStatement(
                        "CREATE TABLE IF NOT EXISTS network_variables (" +
                                "name VARCHAR(255) PRIMARY KEY, " +
                                "value TEXT, " +
                                "type VARCHAR(50)" +
                                ")")) {
            stmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to create network_variables table.");
            e.printStackTrace();
        }
    }

    /**
     * Retrieves a database connection from the HikariCP pool.
     *
     * @return A valid {@link Connection} object.
     * @throws SQLException If a database access error occurs.
     */
    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    /**
     * Stores or updates a network variable in the database.
     *
     * @param name  The name/key of the variable.
     * @param value The serialized string value of the variable.
     * @param type  The data type identifier for the variable.
     */
    public void setVariable(String name, String value, String type) {
        try (Connection conn = getConnection();
                PreparedStatement stmt = conn.prepareStatement(
                        "REPLACE INTO network_variables (name, value, type) VALUES (?, ?, ?)")) {
            stmt.setString(1, name);
            stmt.setString(2, value);
            stmt.setString(3, type);
            stmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    /**
     * Deletes a specific network variable from the database.
     *
     * @param name The name/key of the variable to delete.
     */
    public void deleteVariable(String name) {
        try (Connection conn = getConnection();
                PreparedStatement stmt = conn.prepareStatement(
                        "DELETE FROM network_variables WHERE name = ?")) {
            stmt.setString(1, name);
            stmt.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    /**
     * Increments the numeric value of an existing network variable by a given
     * delta.
     *
     * @param name  The name/key of the variable.
     * @param delta The amount to add to the existing value.
     */
    public void incrementVariable(String name, double delta) {
        try (Connection conn = getConnection();
                PreparedStatement stmt = conn.prepareStatement(
                        "UPDATE network_variables SET value = CAST(value AS DOUBLE) + ? WHERE name = ?")) {
            stmt.setDouble(1, delta);
            stmt.setString(2, name);
            stmt.executeUpdate();

            // Note: For SQL, an instant publish mechanism via a return value requires
            // another query.
            // Typically, this method runs standalone or in fallback environments where
            // Redis is disabled.
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    /**
     * Retrieves the value of a single variable by its name.
     *
     * @param name The name/key of the variable.
     * @return The string value of the variable, or null if it doesn't exist.
     */
    public String getVariable(String name) {
        try (Connection conn = getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT value FROM network_variables WHERE name = ?")) {
            stmt.setString(1, name);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("value");
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

    /**
     * Retrieves the raw type definition of a single variable by its name.
     *
     * @param name The name/key of the variable.
     * @return The type string, or null if it doesn't exist.
     */
    public String getVariableType(String name) {
        try (Connection conn = getConnection();
                PreparedStatement stmt = conn.prepareStatement("SELECT type FROM network_variables WHERE name = ?")) {
            stmt.setString(1, name);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("type");
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

    /**
     * Retrieves all network variables that begin with a specific prefix.
     *
     * @param prefix The string prefix to match variable names against.
     * @return A map where the key is the variable name, and the value is an array
     *         containing the variable's value and type at indexes 0 and 1,
     *         respectively.
     */
    public Map<String, String[]> getVariablesStartingWith(String prefix) {
        Map<String, String[]> results = new HashMap<>();
        try (Connection conn = getConnection();
                PreparedStatement stmt = conn
                        .prepareStatement("SELECT name, value, type FROM network_variables WHERE name LIKE ?")) {
            stmt.setString(1, prefix + "%");
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    String name = rs.getString("name");
                    String value = rs.getString("value");
                    String type = rs.getString("type");
                    results.put(name, new String[] { value, type });
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return results;
    }

    /**
     * Executes a basic read/write test to verify database connectivity and
     * permissions.
     */
    public void testConnection() {
        plugin.getLogger().info("Testing Database connection...");
        try (Connection conn = getConnection()) {

            // Test write operation
            try (PreparedStatement stmt = conn.prepareStatement(
                    "REPLACE INTO network_variables (name, value, type) VALUES ('handshake_test', 'success', 'TEST')")) {
                stmt.executeUpdate();
            }

            // Test read operation
            try (PreparedStatement checkStmt = conn
                    .prepareStatement("SELECT value FROM network_variables WHERE name = 'handshake_test'")) {
                try (ResultSet rs = checkStmt.executeQuery()) {
                    if (rs.next() && "success".equals(rs.getString("value"))) {
                        plugin.getLogger().info("Database connection test: SUCCESS");
                    } else {
                        plugin.getLogger().severe("Database connection test: FAILED (Read verification failed)");
                    }
                }
            }

            // Clean up the test record
            try (PreparedStatement delStmt = conn
                    .prepareStatement("DELETE FROM network_variables WHERE name = 'handshake_test'")) {
                delStmt.executeUpdate();
            }

        } catch (SQLException e) {
            plugin.getLogger().severe("Database connection test: FAILED");
            e.printStackTrace();
        }
    }

    /**
     * Shuts down the connection pool, safely closing all open database connections.
     */
    public void close() {
        if (dataSource != null) {
            dataSource.close();
        }
    }
}
