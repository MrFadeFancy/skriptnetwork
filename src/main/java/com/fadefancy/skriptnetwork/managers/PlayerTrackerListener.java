package com.fadefancy.skriptnetwork.managers;

import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Listens to native Bukkit player events to dynamically register and deregister
 * players
 * from the network's cross-server indexing pool.
 */
public class PlayerTrackerListener implements Listener {

    private final SkriptNetworkAddon plugin;
    private final String serverName;

    /**
     * Starts tracking player ingress and egress on the current physical server
     * instance.
     *
     * @param plugin The parent plugin class instance.
     */
    public PlayerTrackerListener(SkriptNetworkAddon plugin) {
        this.plugin = plugin;
        this.serverName = plugin.getConfig().getString("general.server-name", "Unknown-Server");
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /**
     * Broadcasts to all integrated proxy servers that a given player is now
     * residing within this server node.
     *
     * @param e Standard PlayerJoinEvent detailing connection timing.
     */
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        plugin.getNetworkVariableManager().setNetworkVariable(
                "network_player_server_" + e.getPlayer().getName(), serverName);
    }

    /**
     * Reclassifies a disconnecting player footprint, shifting from "actively here"
     * to "was here last".
     * Provides other network servers insight into disconnect flows.
     *
     * @param e Standard PlayerQuitEvent triggered immediately preceding true socket
     *          disconnection.
     */
    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        String playerName = e.getPlayer().getName();

        // Convert the active presence indicator into a historical indicator
        plugin.getNetworkVariableManager().setNetworkVariable("network_player_last_server_" + playerName, serverName);

        // Remove active location metadata globally across proxy instances
        plugin.getNetworkVariableManager().deleteNetworkVariable("network_player_server_" + playerName);
    }
}
