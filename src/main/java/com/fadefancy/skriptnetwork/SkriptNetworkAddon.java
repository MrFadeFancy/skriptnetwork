package com.fadefancy.skriptnetwork;

import ch.njol.skript.Skript;
import ch.njol.skript.SkriptAddon;
import com.fadefancy.skriptnetwork.managers.NetworkVariableManager;
import com.fadefancy.skriptnetwork.managers.ServerTracker;
import com.fadefancy.skriptnetwork.utils.BungeeManager;
import com.fadefancy.skriptnetwork.utils.ConfigManager;
import com.fadefancy.skriptnetwork.database.DatabaseManager;
import com.fadefancy.skriptnetwork.database.RedisManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;

/**
 * The main plugin class for SkriptNetworkAddon.
 * This class handles the initialization and lifecycle of the plugin,
 * as well as managing core managers such as database connections,
 * Redis, configurations, and network variables.
 */
public class SkriptNetworkAddon extends JavaPlugin {

    private static SkriptNetworkAddon instance;
    private SkriptAddon addon;

    private ConfigManager configManager;
    private DatabaseManager databaseManager;
    private RedisManager redisManager;
    private NetworkVariableManager networkVariableManager;
    private BungeeManager bungeeManager;

    private ServerTracker serverTracker;
    private com.fadefancy.skriptnetwork.managers.HeartbeatManager heartbeatManager;

    /**
     * Called when the plugin is enabled.
     * Initializes configurations, databases, Skript addon integration,
     * and registers necessary managers and listeners.
     */
    @Override
    public void onEnable() {
        // Suppress external library logs for a cleaner console
        System.setProperty("transform.hikaricp.log", "true");
        System.setProperty("org.slf4j.simpleLogger.defaultLogLevel", "warn");
        System.setProperty("com.fadefancy.skriptnetwork.libs.slf4j.simpleLogger.defaultLogLevel", "warn");
        System.setProperty("com.fadefancy.skriptnetwork.libs.slf4j.simpleLogger.logFile", "System.out");

        instance = this;

        // Load configuration files
        configManager = new ConfigManager(this);
        configManager.loadConfig();

        // Initialize database and cache connections
        initializeManagers();

        // Register the plugin as a Skript addon if Skript is present
        if (getServer().getPluginManager().getPlugin("Skript") != null) {
            addon = Skript.registerAddon(this);
            try {
                addon.loadClasses("com.fadefancy.skriptnetwork", "elements");
            } catch (IOException e) {
                e.printStackTrace();
            }
        } else {
            getLogger().severe("Skript not found! Disabling addon.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Initialize additional network managers
        bungeeManager = new BungeeManager(this);
        serverTracker = new ServerTracker(this);
        heartbeatManager = new com.fadefancy.skriptnetwork.managers.HeartbeatManager(this);

        // Register BungeeCord plugin channel for cross-server communication
        this.getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");

        // Register event listeners
        new com.fadefancy.skriptnetwork.managers.NetworkCommandListener(this);
        new com.fadefancy.skriptnetwork.managers.PlayerTrackerListener(this);

        getLogger().info("SkriptNetworkAddon has been enabled!");
    }

    /**
     * Called when the plugin is disabled.
     * Ensures that all managers, trackers, and database connections are safely
     * closed.
     */
    @Override
    public void onDisable() {
        if (heartbeatManager != null) {
            heartbeatManager.stop();
        }
        if (serverTracker != null) {
            serverTracker.onDisable();
        }
        if (redisManager != null) {
            redisManager.close();
        }
        if (databaseManager != null) {
            databaseManager.close();
        }
    }

    /**
     * Gets the singleton instance of the SkriptNetworkAddon.
     *
     * @return The plugin instance.
     */
    public static SkriptNetworkAddon getInstance() {
        return instance;
    }

    /**
     * Gets the SkriptAddon instance registered for this plugin.
     *
     * @return The SkriptAddon instance.
     */
    public SkriptAddon getAddon() {
        return addon;
    }

    /**
     * Gets the NetworkVariableManager responsible for cross-server variables.
     *
     * @return The NetworkVariableManager instance.
     */
    public NetworkVariableManager getNetworkVariableManager() {
        return networkVariableManager;
    }

    /**
     * Gets the BungeeManager responsible for BungeeCord messaging.
     *
     * @return The BungeeManager instance.
     */
    public BungeeManager getBungeeManager() {
        return bungeeManager;
    }

    /**
     * Gets the DatabaseManager handling SQLite/MySQL connections.
     *
     * @return The DatabaseManager instance.
     */
    public DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    /**
     * Gets the RedisManager handling Redis connections and pub/sub.
     *
     * @return The RedisManager instance.
     */
    public RedisManager getRedisManager() {
        return redisManager;
    }

    /**
     * Initializes and configures database and Redis managers.
     * This method is also used to reload configurations during runtime.
     */
    private void initializeManagers() {
        // Safely close existing connections before re-initializing
        if (redisManager != null) {
            redisManager.close();
        }
        if (databaseManager != null) {
            databaseManager.close();
        }

        reloadConfig();

        // Initialize SQL Database
        databaseManager = new DatabaseManager(this);
        databaseManager.testConnection();

        // Initialize Redis Cache
        redisManager = new RedisManager(this, true);
        redisManager.testConnection();

        // Re-initialize Network Variable Manager
        if (networkVariableManager != null) {
            networkVariableManager.shutdown();
        }
        networkVariableManager = new NetworkVariableManager(this, databaseManager, redisManager);

        // Verify the entire stack is working correctly
        runStartupSelfTest();
    }

    /**
     * Runs an automated self-test to ensure that data can flow correctly
     * from RAM to Redis, and finally to the MySQL database.
     */
    private void runStartupSelfTest() {
        getLogger().info("--- Running Startup Self-Test (RAM -> Redis -> MySQL) ---");

        String testKey = "self_test_" + System.currentTimeMillis();
        String testVal = "Check_" + System.currentTimeMillis();

        networkVariableManager.setNetworkVariable(testKey, testVal);
        getLogger().info("[Test] Set variable '" + testKey + "' = '" + testVal + "'");

        Object ramVal = networkVariableManager.getNetworkVariable(testKey);
        if (testVal.equals(ramVal)) {
            getLogger().info("[Test] RAM Read: SUCCESS (Latency: ~0ms)");
        } else {
            getLogger().severe("[Test] RAM Read: FAILED! Expected '" + testVal + "', got '" + ramVal + "'");
        }

        getServer().getScheduler().runTaskLaterAsynchronously(this, () -> {
            getLogger().info("[Test] Verifying Persistence (Wait 2s)...");

            String redisVal = redisManager.getVariable(testKey);
            if (testVal.equals(redisVal)) {
                getLogger().info("[Test] Redis Persistence: SUCCESS");
            } else {
                getLogger().severe("[Test] Redis Persistence: FAILED! Got '" + redisVal + "'");
            }

            if (databaseManager != null) {
                String sqlVal = databaseManager.getVariable(testKey);
                if (testVal.equals(sqlVal)) {
                    getLogger().info("[Test] MySQL Write-Through: SUCCESS");
                } else {
                    getLogger().severe("[Test] MySQL Write-Through: FAILED! Got '" + sqlVal + "'");
                }
            }

            // Cleanup test variable
            networkVariableManager.deleteNetworkVariable(testKey);
            getLogger().info("--- Self-Test Complete ---");
        }, 40L);
    }

    /**
     * Handles incoming commands registered to this plugin.
     *
     * @param sender  The entity that executed the command.
     * @param command The executed command.
     * @param label   The alias used for the command.
     * @param args    The arguments supplied with the command.
     * @return True if the command was handled, false otherwise.
     */
    @Override
    public boolean onCommand(org.bukkit.command.CommandSender sender, org.bukkit.command.Command command, String label,
            String[] args) {
        if (label.equalsIgnoreCase("sknetwork")) {
            if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
                if (!sender.hasPermission("skriptnetwork.admin")) {
                    sender.sendMessage(org.bukkit.ChatColor.RED + "You do not have permission.");
                    return true;
                }

                sender.sendMessage(org.bukkit.ChatColor.YELLOW + "Reloading SkriptNetworkAddon...");
                initializeManagers();
                sender.sendMessage(org.bukkit.ChatColor.GREEN + "Configuration and connections reloaded!");
                return true;
            }
        }
        return false;
    }
}
