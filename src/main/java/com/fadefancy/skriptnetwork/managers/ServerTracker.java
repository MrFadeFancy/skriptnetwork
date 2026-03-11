package com.fadefancy.skriptnetwork.managers;

import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Basic listener ensuring that players integrating into the server are
 * appropriately logged
 * within the decentralized network variables as specifically bound to this
 * server instance.
 */
public class ServerTracker implements Listener {

    private final SkriptNetworkAddon plugin;
    private final String serverName;

    /**
     * Initializes the tracker and registers the inherent Bukkit events.
     *
     * @param plugin The parent addon instance.
     */
    public ServerTracker(SkriptNetworkAddon plugin) {
        this.plugin = plugin;
        this.serverName = plugin.getConfig().getString("general.server-name", "Unknown-Server");
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /**
     * Inscribes the player's network server location variable upon connection.
     *
     * @param e Standard PlayerJoinEvent.
     */
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        // Establishes the volatile pointer mapping the player's name directly to this
        // server
        plugin.getNetworkVariableManager().setNetworkVariable("network_player_server_" + e.getPlayer().getName(),
                serverName);

        // Note: UUID tracking (e.g. network_player_uuid_server_<UUID>) can be added
        // here
        // if Skript syntax dependencies require cross-referencing by unique identifier.
    }

    /**
     * Clears the player's active location pointer to maintain network cleanliness
     * and prevent false online statuses.
     *
     * @param e Standard PlayerQuitEvent.
     */
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        // By actively deleting the variable pointer instead of setting it to "OFFLINE",
        // we heavily conserve Redis and SQL memory allocations globally.
        plugin.getNetworkVariableManager().deleteNetworkVariable("network_player_server_" + e.getPlayer().getName());
    }

    /**
     * Cleanup hook triggered when the plugin shuts down gracefully.
     */
    public void onDisable() {
        // Reserve method for potential shutdown clearing mechanics if scaling
        // necessitates it
    }
}
