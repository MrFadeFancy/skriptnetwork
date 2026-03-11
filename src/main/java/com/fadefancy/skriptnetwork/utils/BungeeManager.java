package com.fadefancy.skriptnetwork.utils;

import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Direct channel hook bridging communication between the Spigot backend and the
 * BungeeCord multiplexer.
 * Exclusively handles high-velocity tracking components like player populations
 * and proxy shifting.
 */
public class BungeeManager implements PluginMessageListener {

    private final SkriptNetworkAddon plugin;
    public static int globalPlayerCount = 0;

    // Concurrency-safe lookup tracking remote player density
    public static final Map<String, Integer> serverPlayerCounts = new ConcurrentHashMap<>();

    /**
     * Constructs the BungeeManager and officially registers designated network
     * pipelines.
     *
     * @param plugin The parent addon instance bridging the proxy configuration.
     */
    public BungeeManager(SkriptNetworkAddon plugin) {
        this.plugin = plugin;
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, "BungeeCord");
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, "BungeeCord", this);
    }

    /**
     * Receives and unpacks serialized byte packets pushed downstream from the
     * BungeeCord proxy.
     *
     * @param channel The channel namespace. Should invariably be "BungeeCord".
     * @param player  The arbitrary proxy player utilized statically to resolve the
     *                message payload.
     * @param message The raw compiled byte array containing plugin-specific
     *                messaging flags.
     */
    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!channel.equals("BungeeCord")) {
            return;
        }

        ByteArrayDataInput in = ByteStreams.newDataInput(message);
        String subchannel = in.readUTF();

        if (subchannel.equals("PlayerCount")) {
            String server = in.readUTF();
            int count = in.readInt();

            if (server.equals("ALL")) {
                globalPlayerCount = count;
            }
            serverPlayerCounts.put(server, count);
        }
    }

    /**
     * Queries the proxy for the specific target server a named player occupies.
     *
     * @param playerName Username of the queried player.
     */
    public void requestPlayerServer(String playerName) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("GetPlayerServer");
        out.writeUTF(playerName);
        sendBungeeMessage(out);
    }

    /**
     * Asks the proxy backend to furnish the IP bindings of a mapped target server
     * via a plugin message.
     *
     * @param serverName Name alias of the localized server block.
     */
    public void requestServerIp(String serverName) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("ServerIP");
        out.writeUTF(serverName);
        sendBungeeMessage(out);
    }

    /**
     * Transmits a serialized byte output array across the unified proxy pipeline
     * utilizing the nearest player instance available organically.
     *
     * @param out The structured plugin messaging packet mapped for Bungee
     *            interpretation.
     */
    private void sendBungeeMessage(ByteArrayDataOutput out) {
        Player p = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if (p != null) {
            p.sendPluginMessage(plugin, "BungeeCord", out.toByteArray());
        }
    }

    /**
     * Stubbed command interface historically reserved for injecting command lines
     * securely against proxy.
     *
     * @param playerName Identifier of execution anchor.
     * @param command    Syntax structure executed physically against proxy root
     *                   console.
     */
    public void sendCommand(String playerName, String command) {
        // Implementation logic reserved depending upon proxy integrations
    }

    /**
     * Immediately instructs BungeeCord to seamlessly pull the given player into the
     * isolated proxy perimeter matching the server string parameters.
     *
     * @param player Target executing player physically mapped locally within this
     *               proxy session context.
     * @param server Literal string destination address recognized directly by
     *               Bungee configs.
     */
    public void connectPlayer(Player player, String server) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("Connect");
        out.writeUTF(server);
        player.sendPluginMessage(plugin, "BungeeCord", out.toByteArray());
    }

    /**
     * Submits an asynchronous request packet questioning proxy nodes directly about
     * raw population totals.
     *
     * @param server Explicit server alias configured over Bungee. "ALL" denotes
     *               total cumulative count.
     */
    public void requestPlayerCount(String server) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("PlayerCount");
        out.writeUTF(server);

        // Find an arbitrary player to channel the outgoing data load through.
        Player p = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if (p != null) {
            p.sendPluginMessage(plugin, "BungeeCord", out.toByteArray());
        }
    }
}
