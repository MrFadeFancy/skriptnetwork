package com.fadefancy.skriptnetwork.managers;

import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import org.bukkit.Bukkit;

import java.util.Map;

/**
 * Periodically broadcasts the status of this server and manages
 * deferred/buffered SQL messaging tasks.
 * Forms the core of the network presence detection system.
 */
public class HeartbeatManager {

    private final SkriptNetworkAddon plugin;
    private final String serverName;
    private int taskId = -1;

    /**
     * Initializes the HeartbeatManager and begins the periodic pinging task.
     *
     * @param plugin The core plugin instance.
     */
    public HeartbeatManager(SkriptNetworkAddon plugin) {
        this.plugin = plugin;
        this.serverName = plugin.getConfig().getString("general.server-name", "Unknown-Server");

        long interval = plugin.getConfig().getLong("general.heartbeat-interval", 20L);
        startHeartbeat(interval);
    }

    /**
     * Initiates the repeating asynchronous task that broadcasts server vitality
     * metrics.
     * It also periodically checks the SQL database for any network messages
     * buffered while players were offline,
     * ensuring delivery when Redis pub-sub is unavailable.
     *
     * @param interval Ticks between each evaluation cycle.
     */
    private void startHeartbeat(long interval) {
        taskId = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, () -> {

            // 1. Broadcast server heartbeat
            long now = System.currentTimeMillis();
            plugin.getNetworkVariableManager().setNetworkVariable("network_server_status_" + serverName, "true|" + now);

            // 2. Broadcast local player count to the network
            int online = Bukkit.getOnlinePlayers().size();
            plugin.getNetworkVariableManager().setNetworkVariable("network_player_count_" + serverName,
                    String.valueOf(online));

            // 3. Process database-buffered messages if Redis is not active
            if (!plugin.getRedisManager().isEnabled()) {
                Map<String, String[]> buffers = plugin.getDatabaseManager().getVariablesStartingWith("sql_msg_buffer_");

                for (String key : buffers.keySet()) {
                    String[] data = buffers.get(key);
                    String val = data[0];

                    if (val != null && val.contains("|")) {
                        // Value format: TARGET|MESSAGE|TIMESTAMP
                        String[] parts = val.split("\\|", 3);
                        if (parts.length >= 3) {
                            String target = parts[0];
                            String msg = parts[1];
                            long timestamp = Long.parseLong(parts[2]);

                            // Messages expire after 10 seconds to avoid stale delivery loops
                            if (System.currentTimeMillis() - timestamp < 10000) {
                                Bukkit.getScheduler().runTask(plugin, () -> {
                                    org.bukkit.entity.Player p = Bukkit.getPlayer(target);
                                    if (p != null) {
                                        p.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', msg));

                                        // Erase from database asynchronously post-delivery
                                        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                                            plugin.getDatabaseManager().deleteVariable(key);
                                        });
                                    }
                                });
                            } else {
                                // Expiration reached, clean up the stale buffer
                                plugin.getDatabaseManager().deleteVariable(key);
                            }
                        }
                    }
                }
            }
        }, 20L, interval).getTaskId();
    }

    /**
     * Halts the heartbeat task safely and forcefully registers the server as
     * offline.
     * Guaranteed to execute synchronously before the JVM shuts down the plugin
     * scope.
     */
    public void stop() {
        if (taskId != -1) {
            Bukkit.getScheduler().cancelTask(taskId);
        }

        // Push a critical update asserting the server is officially offline
        if (plugin.getRedisManager().isEnabled()) {
            plugin.getRedisManager().publishUpdate("network_server_status_" + serverName,
                    "false|" + System.currentTimeMillis(), "String");
            plugin.getRedisManager().publishUpdate("network_player_count_" + serverName, "0", "Number");

            // Mirror the status assertion into SQL storage where possible
            plugin.getRedisManager().setVariable("network_server_status_" + serverName,
                    "false|" + System.currentTimeMillis(), "String");
        }
    }
}
