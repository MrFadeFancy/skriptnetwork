package com.fadefancy.skriptnetwork.managers;

import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import com.fadefancy.skriptnetwork.database.NetworkVariableUpdateEvent;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

/**
 * Listens to remote network variable update events and intercepts specific
 * internal commands.
 * Handles the execution logic for cross-server player kicks, commands, and
 * broadcast messaging.
 */
public class NetworkCommandListener implements Listener {

    private final SkriptNetworkAddon plugin;
    private final String serverName;
    private String lastExecutionId = "";

    /**
     * Instantiates the command listener, registering it with Bukkit's event
     * manager.
     *
     * @param plugin The parent addon instance.
     */
    public NetworkCommandListener(SkriptNetworkAddon plugin) {
        this.plugin = plugin;
        this.serverName = plugin.getConfig().getString("general.server-name", "Unknown-Server");
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /**
     * Intercepts NetworkVariableUpdateEvents to trigger network-wide command
     * executions.
     *
     * @param e The network update event containing new data payloads.
     */
    @EventHandler
    public void onVariableUpdate(NetworkVariableUpdateEvent e) {
        if (e.getVariableName().equals("network_cmd_execution")) {
            fetchAndExecute();
        } else if (e.getVariableName().equals("network_broadcast_signal")) {
            String val = e.getValue();
            if (val != null && val.contains("|")) {
                // Formatting Protocol: TARGET|MESSAGE|TIMESTAMP
                String[] parts = val.split("\\|", 3);
                if (parts.length >= 3) {
                    String target = parts[0];
                    String msg = parts[1];

                    // Determine if the broadcast is intended globally ("ALL") or specifically for
                    // this server.
                    if (target.equalsIgnoreCase("ALL") || isTargeted(target)) {
                        Bukkit.broadcastMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', msg));
                    }
                } else {
                    // Legacy payload formatting fallback processor
                    String msg = val.substring(0, val.lastIndexOf("|"));
                    Bukkit.broadcastMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', msg));
                }
            }
        }
    }

    /**
     * Determines whether this server instance is listed in a multi-targeted string
     * payload.
     *
     * @param targetString A comma-separated list of intended recipient server
     *                     names.
     * @return True if this server is a valid target.
     */
    private boolean isTargeted(String targetString) {
        String[] targets = targetString.split(",");
        for (String t : targets) {
            if (t.equalsIgnoreCase(serverName)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Fetches the latest command execution packet and executes it safely.
     * Decouples the processing to run asynchronously initially, before jumping back
     * to
     * main thread scheduler to interact with the Bukkit API properly.
     */
    private void fetchAndExecute() {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Object val = plugin.getNetworkVariableManager().getNetworkVariable("network_cmd_execution");
            if (val != null) {
                String data = val.toString();
                String[] parts = data.split("\\|");

                if (parts.length >= 4) {
                    String target = parts[0];
                    String cmd = parts[1]; // Note: in KICK_PLAYER mode, this field holds the player's name
                    // parts[2] = TIMESTAMP (unused currently for evaluation bounds)
                    String id = parts[3];
                    String mode = parts.length > 4 ? parts[4] : "CONSOLE";

                    // Deduplicate identical packets to prevent recursive execution loops
                    if (!id.equals(lastExecutionId)) {
                        lastExecutionId = id;

                        // Case: Dedicated cross-server proxy kick
                        if (mode.equals("KICK_PLAYER")) {
                            String reason = parts.length > 5 ? parts[5] : "Kicked from network";
                            String playerName = cmd;

                            Bukkit.getScheduler().runTask(plugin, () -> {
                                org.bukkit.entity.Player p = Bukkit.getPlayer(playerName);
                                if (p != null) {
                                    // Send specialized Plugin Message to eject player seamlessly
                                    try {
                                        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                                        java.io.DataOutputStream out = new java.io.DataOutputStream(b);
                                        out.writeUTF("KickPlayer");
                                        out.writeUTF(p.getName());
                                        out.writeUTF(reason);
                                        p.sendPluginMessage(plugin, "BungeeCord", b.toByteArray());
                                        plugin.getLogger().info("Sent proxy kick request for: " + playerName);
                                    } catch (Exception ex) {
                                        ex.printStackTrace();
                                        // Primitive fallback ensuring the user drops even without proxy relaying
                                        p.kickPlayer(reason);
                                    }
                                }
                            });
                            return; // Terminates execution chain
                        }

                        // Case: Explicit console execution OR Forced player command execution
                        if (target.equalsIgnoreCase("ALL") || target.equalsIgnoreCase(serverName)) {
                            Bukkit.getScheduler().runTask(plugin, () -> {
                                if (mode.equals("PLAYER_EXECUTE") && parts.length > 5) {
                                    String playerName = parts[5];
                                    org.bukkit.entity.Player p = Bukkit.getPlayer(playerName);
                                    if (p != null) {
                                        p.performCommand(cmd);
                                        plugin.getLogger()
                                                .info("Executed command via network player " + playerName + ": " + cmd);
                                    }
                                } else {
                                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                                    plugin.getLogger().info("Executed network command: " + cmd);
                                }
                            });
                        }
                        // Case: Specialized private proxy messaging via console instructions
                        else if (mode.equals("SEND_MESSAGE")) {
                            String msg = cmd;
                            String targetPlayer = target;

                            Bukkit.getScheduler().runTask(plugin, () -> {
                                org.bukkit.entity.Player p = Bukkit.getPlayer(targetPlayer);
                                if (p != null) {
                                    p.sendMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', msg));
                                }
                            });
                        }
                        // Case: Force command execution generically against all players iteratively
                        else if (target.equals("ALL_PLAYERS")) {
                            Bukkit.getScheduler().runTask(plugin, () -> {
                                for (org.bukkit.entity.Player p : Bukkit.getOnlinePlayers()) {
                                    String pCmd = cmd.replace("{player}", p.getName());
                                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), pCmd);
                                }
                                plugin.getLogger().info("Executed network command for all local players: " + cmd);
                            });
                        }
                    }
                }
            }
        });
    }
}
