package com.fadefancy.skriptnetwork.elements;

import ch.njol.skript.Skript;
import ch.njol.skript.lang.Condition;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.ExpressionType;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import com.fadefancy.skriptnetwork.objects.NetworkPlayer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.UUID;

/**
 * Contains Skript syntaxes related to executing commands, broadcasting
 * messages,
 * checking servers, kicking players, and determining latencies across the
 * network.
 */
public class NetworkCommandElements {

    static {
        // Register cross-server capabilities with Skript
        Skript.registerEffect(EffSendNetworkMessage.class,
                "send network message %string% to [network] player %string%");
        Skript.registerEffect(EffConnectPlayer.class, "send %player% to network server %string%");
        Skript.registerExpression(ExprPlayerCount.class, Number.class, ExpressionType.SIMPLE,
                "network player count of %string%");
        Skript.registerExpression(ExprGlobalPlayerCount.class, Number.class, ExpressionType.SIMPLE,
                "network global player count");
        Skript.registerExpression(ExprNetworkServerOfPlayer.class, String.class, ExpressionType.SIMPLE,
                "[the] network server of [player] %string%", "[the] network server of [player] %player%");
        Skript.registerCondition(CondNetworkServerOnline.class, "network server %string% is online");
        Skript.registerCondition(CondNetworkServerOffline.class, "network server %string% is offline");
        Skript.registerEffect(EffKickNetworkPlayer.class, "kick network player %object% [due to %-string%]");
        Skript.registerEffect(EffNetworkBroadcast.class,
                "broadcast network message %string% [in [servers] %-strings%]");
        Skript.registerEffect(EffExecuteNetworkCommand.class,
                "execute console command %string% on [network] server %string%");
        Skript.registerExpression(ExprNetworkPing.class, Number.class, ExpressionType.SIMPLE,
                "latency of network player %string%", "latency of network player [player] %player%");
        Skript.registerEffect(EffExecuteNetworkCommandOnPlayer.class,
                "execute console command %string% on [network] player %string%");
        Skript.registerEffect(EffExecuteNetworkCommandOnAllPlayers.class,
                "execute console command %string% on all [network] players");
        Skript.registerEffect(EffExecuteCommandByNetworkPlayer.class,
                "execute command %string% by network player %string%");
    }

    /**
     * Effect to send a message to a player on another server in the network.
     * Uses BungeeCord channels if available, otherwise delegates to Redis or SQL
     * buffers.
     */
    public static class EffSendNetworkMessage extends Effect {
        private Expression<String> message;
        private Expression<String> playerName;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            message = (Expression<String>) exprs[0];
            playerName = (Expression<String>) exprs[1];
            return true;
        }

        @Override
        protected void execute(Event e) {
            String msg = message.getSingle(e);
            String target = playerName.getSingle(e);
            if (msg != null && target != null) {
                Player p = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
                if (p != null) {
                    // Try to send via standard BungeeCord plugin messaging to reduce overhead
                    try {
                        ByteArrayOutputStream b = new ByteArrayOutputStream();
                        DataOutputStream out = new DataOutputStream(b);
                        out.writeUTF("Message");
                        out.writeUTF(target);
                        out.writeUTF(msg);
                        p.sendPluginMessage(SkriptNetworkAddon.getInstance(), "BungeeCord", b.toByteArray());
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                } else {
                    // Fallback using PubSub/Database when no suitable proxy messenger player is
                    // found
                    if (SkriptNetworkAddon.getInstance().getRedisManager().isEnabled()) {
                        SkriptNetworkAddon.getInstance().getNetworkVariableManager().setNetworkVariable(
                                "network_cmd_execution",
                                target + "|" + msg + "|" + System.currentTimeMillis() + "|" + UUID.randomUUID()
                                        + "|SEND_MESSAGE");
                    } else {
                        // Relies on database cache buffering mechanism
                        SkriptNetworkAddon.getInstance().getDatabaseManager().setVariable(
                                "sql_msg_buffer_" + UUID.randomUUID(),
                                target + "|" + msg + "|" + System.currentTimeMillis(),
                                "BUFFER_MSG");
                    }
                }
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "send network message " + message.toString(e, debug) + " to " + playerName.toString(e, debug);
        }
    }

    /**
     * Effect to connect a Bukkit player to a different BungeeCord proxy server.
     */
    public static class EffConnectPlayer extends Effect {
        private Expression<Player> player;
        private Expression<String> server;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            player = (Expression<Player>) exprs[0];
            server = (Expression<String>) exprs[1];
            return true;
        }

        @Override
        protected void execute(Event e) {
            Player p = player.getSingle(e);
            String s = server.getSingle(e);
            if (p != null && s != null) {
                SkriptNetworkAddon.getInstance().getBungeeManager().connectPlayer(p, s);
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "send player " + player.toString(e, debug) + " to server " + server.toString(e, debug);
        }
    }

    /**
     * Returns the player count of a specific server.
     * Value may be slightly delayed as it depends on asynchronous Bungee
     * interactions.
     */
    public static class ExprPlayerCount extends SimpleExpression<Number> {
        private Expression<String> server;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            server = (Expression<String>) exprs[0];
            return true;
        }

        @Override
        protected @Nullable Number[] get(Event e) {
            String s = server.getSingle(e);
            if (s != null) {
                SkriptNetworkAddon.getInstance().getBungeeManager().requestPlayerCount(s);
                return new Number[] {
                        com.fadefancy.skriptnetwork.utils.BungeeManager.serverPlayerCounts.getOrDefault(s, 0) };
            }
            return new Number[] { 0 };
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<? extends Number> getReturnType() {
            return Number.class;
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "network player count of " + server.toString(e, debug);
        }
    }

    /**
     * Returns the total amount of players connected across the entire network.
     */
    public static class ExprGlobalPlayerCount extends SimpleExpression<Number> {
        @Override
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            return true;
        }

        @Override
        protected @Nullable Number[] get(Event e) {
            SkriptNetworkAddon.getInstance().getBungeeManager().requestPlayerCount("ALL");
            return new Number[] { com.fadefancy.skriptnetwork.utils.BungeeManager.globalPlayerCount };
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<? extends Number> getReturnType() {
            return Number.class;
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "network global player count";
        }
    }

    /**
     * Retrieves the server identity/name a specified player is currently connected
     * to.
     */
    public static class ExprNetworkServerOfPlayer extends SimpleExpression<String> {
        private Expression<Object> player;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            player = (Expression<Object>) exprs[0];
            return true;
        }

        @Override
        protected @Nullable String[] get(Event e) {
            Object obj = player.getSingle(e);
            String pName = null;
            if (obj instanceof String) {
                pName = (String) obj;
            } else if (obj instanceof Player) {
                pName = ((Player) obj).getName();
            } else if (obj instanceof OfflinePlayer) {
                pName = ((OfflinePlayer) obj).getName();
            }

            if (pName != null) {
                Object val = SkriptNetworkAddon.getInstance().getNetworkVariableManager()
                        .getNetworkVariable("network_player_server_" + pName);
                return new String[] { val != null ? val.toString() : null };
            }
            return new String[] { null };
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<? extends String> getReturnType() {
            return String.class;
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "network server of " + player.toString(e, debug);
        }
    }

    /**
     * Condition verifying if a remote server in the network is visibly active and
     * online
     * using the central heartbeat tracking system.
     */
    public static class CondNetworkServerOnline extends Condition {
        private Expression<String> server;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            server = (Expression<String>) exprs[0];
            return true;
        }

        @Override
        public boolean check(Event e) {
            String s = server.getSingle(e);
            if (s == null)
                return false;

            Object val = SkriptNetworkAddon.getInstance().getNetworkVariableManager()
                    .getNetworkVariable("network_server_status_" + s);
            if (val != null) {
                String str = val.toString();
                if (str.startsWith("true|")) {
                    try {
                        long time = Long.parseLong(str.split("\\|")[1]);
                        long timeout = SkriptNetworkAddon.getInstance().getConfig().getLong("general.offline-timeout",
                                3000L);
                        return (System.currentTimeMillis() - time) < timeout;
                    } catch (Exception ex) {
                        return false;
                    }
                }
            }
            return false;
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "network server " + server.toString(e, debug) + " is online";
        }
    }

    /**
     * Condition inversely verifying if a remote server has timed out of the server
     * heartbeat
     * registry, considering it offline.
     */
    public static class CondNetworkServerOffline extends Condition {
        private Expression<String> server;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            server = (Expression<String>) exprs[0];
            return true;
        }

        @Override
        public boolean check(Event e) {
            String s = server.getSingle(e);
            if (s == null)
                return false;

            Object val = SkriptNetworkAddon.getInstance().getNetworkVariableManager()
                    .getNetworkVariable("network_server_status_" + s);
            if (val == null)
                return true;

            String str = val.toString();
            if (!str.startsWith("true|"))
                return true;

            try {
                long time = Long.parseLong(str.split("\\|")[1]);
                long timeout = SkriptNetworkAddon.getInstance().getConfig().getLong("general.offline-timeout", 3000L);
                return (System.currentTimeMillis() - time) >= timeout;
            } catch (Exception ex) {
                return true;
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "network server " + server.toString(e, debug) + " is offline";
        }
    }

    /**
     * Kicks a player out of the entire network irrespective of which server they
     * are connected to.
     */
    public static class EffKickNetworkPlayer extends Effect {
        private Expression<Object> player;
        private Expression<String> reason;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            player = (Expression<Object>) exprs[0];
            reason = (Expression<String>) exprs[1];
            return true;
        }

        @Override
        protected void execute(Event e) {
            Object obj = player.getSingle(e);
            String pName = null;
            if (obj instanceof String) {
                pName = (String) obj;
            } else if (obj instanceof Player) {
                pName = ((Player) obj).getName();
            } else if (obj instanceof NetworkPlayer) {
                pName = ((NetworkPlayer) obj).getName();
            }

            String r = reason != null ? reason.getSingle(e) : "Kicked from network";

            if (pName != null) {
                final String finalPName = pName;
                Player pl = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);

                if (pl != null) {
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    DataOutputStream out = new DataOutputStream(b);
                    try {
                        out.writeUTF("KickPlayer");
                        out.writeUTF(finalPName);
                        out.writeUTF(r);
                        pl.sendPluginMessage(SkriptNetworkAddon.getInstance(), "BungeeCord", b.toByteArray());
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                } else {
                    // Fallback routing when no online players are present locally to facilitate
                    // Bungee payload
                    if (SkriptNetworkAddon.getInstance().getRedisManager().isEnabled()) {
                        SkriptNetworkAddon.getInstance().getNetworkVariableManager().setNetworkVariable(
                                "network_cmd_execution",
                                "ALL_SERVERS|" + finalPName + "|" + System.currentTimeMillis() + "|"
                                        + UUID.randomUUID() + "|KICK_PLAYER|" + r);
                    } else {
                        SkriptNetworkAddon.getInstance().getLogger().warning(
                                "Cannot kick network player: No players online to send BungeeCord message and Redis is disabled.");
                    }
                }
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "kick network player " + player.toString(e, debug);
        }
    }

    /**
     * Propagates a stylized broadcast message to multiple specified servers, or the
     * entire network.
     */
    public static class EffNetworkBroadcast extends Effect {
        private Expression<String> message;
        private Expression<String> servers;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            message = (Expression<String>) exprs[0];
            servers = (Expression<String>) exprs[1];
            return true;
        }

        @Override
        protected void execute(Event e) {
            String msg = message.getSingle(e);
            String[] targetServers = servers != null ? servers.getAll(e) : null;

            String targetString = "ALL";
            if (targetServers != null && targetServers.length > 0) {
                targetString = String.join(",", targetServers);
            }

            if (msg != null) {
                if (SkriptNetworkAddon.getInstance().getRedisManager().isEnabled()) {
                    SkriptNetworkAddon.getInstance().getNetworkVariableManager().setNetworkVariable(
                            "network_broadcast_signal",
                            targetString + "|" + msg + "|" + System.currentTimeMillis());
                } else {
                    // Standalone fallback: merely act as standard Bukkit local broadcast
                    Bukkit.broadcastMessage(org.bukkit.ChatColor.translateAlternateColorCodes('&', msg));
                }
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "broadcast " + message.toString(e, debug);
        }
    }

    /**
     * Executes a raw console command remotely on an explicitly named server.
     */
    public static class EffExecuteNetworkCommand extends Effect {
        private Expression<String> command;
        private Expression<String> server;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            command = (Expression<String>) exprs[0];
            server = (Expression<String>) exprs[1];
            return true;
        }

        @Override
        protected void execute(Event e) {
            String cmd = command.getSingle(e);
            String s = server.getSingle(e);
            if (cmd != null && s != null) {
                SkriptNetworkAddon.getInstance().getNetworkVariableManager().setNetworkVariable("network_cmd_execution",
                        s + "|" + cmd + "|" + System.currentTimeMillis() + "|" + UUID.randomUUID());
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "execute console command " + command.toString(e, debug) + " on " + server.toString(e, debug);
        }
    }

    /**
     * Returns the cached latency/ping metrics of a mapped network player.
     */
    public static class ExprNetworkPing extends SimpleExpression<Number> {
        private Expression<Object> player;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            player = (Expression<Object>) exprs[0];
            return true;
        }

        @Override
        protected @Nullable Number[] get(Event e) {
            Object obj = player.getSingle(e);
            String pName = null;
            if (obj instanceof String) {
                pName = (String) obj;
            } else if (obj instanceof Player) {
                pName = ((Player) obj).getName();
            } else if (obj instanceof OfflinePlayer) {
                pName = ((OfflinePlayer) obj).getName();
            }

            if (pName != null) {
                Object val = SkriptNetworkAddon.getInstance().getNetworkVariableManager()
                        .getNetworkVariable("network_player_ping_" + pName);
                return new Number[] { val != null ? Integer.parseInt(val.toString()) : 0 };
            }
            return new Number[] { 0 };
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<? extends Number> getReturnType() {
            return Number.class;
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "latency of network player " + player.toString(e, debug);
        }
    }

    /**
     * Tracks down which server a player is stationed on and forces that server's
     * console to remotely execute a command concerning them.
     */
    public static class EffExecuteNetworkCommandOnPlayer extends Effect {
        private Expression<String> command;
        private Expression<String> playerName;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            command = (Expression<String>) exprs[0];
            playerName = (Expression<String>) exprs[1];
            return true;
        }

        @Override
        protected void execute(Event e) {
            String cmd = command.getSingle(e);
            String pName = playerName.getSingle(e);
            if (cmd != null && pName != null) {
                Object val = SkriptNetworkAddon.getInstance().getNetworkVariableManager()
                        .getNetworkVariable("network_player_server_" + pName);

                if (val != null) {
                    String server = val.toString();
                    SkriptNetworkAddon.getInstance().getNetworkVariableManager().setNetworkVariable(
                            "network_cmd_execution",
                            server + "|" + cmd + "|" + System.currentTimeMillis() + "|" + UUID.randomUUID());
                }
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "execute console command " + command.toString(e, debug) + " on network player "
                    + playerName.toString(e, debug);
        }
    }

    /**
     * Mass command execution applied recursively to all known proxy proxies across
     * servers.
     */
    public static class EffExecuteNetworkCommandOnAllPlayers extends Effect {
        private Expression<String> command;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            command = (Expression<String>) exprs[0];
            return true;
        }

        @Override
        protected void execute(Event e) {
            String cmd = command.getSingle(e);
            if (cmd != null) {
                SkriptNetworkAddon.getInstance().getNetworkVariableManager().setNetworkVariable("network_cmd_execution",
                        "ALL_PLAYERS|" + cmd + "|" + System.currentTimeMillis() + "|" + UUID.randomUUID());
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "execute console command " + command.toString(e, debug) + " on all network players";
        }
    }

    /**
     * Finds the target player's server and coerces the targeted player to manually
     * execute a given script/command string.
     */
    public static class EffExecuteCommandByNetworkPlayer extends Effect {
        private Expression<String> command;
        private Expression<String> playerName;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            command = (Expression<String>) exprs[0];
            playerName = (Expression<String>) exprs[1];
            return true;
        }

        @Override
        protected void execute(Event e) {
            String cmd = command.getSingle(e);
            String pName = playerName.getSingle(e);

            if (cmd != null && pName != null) {
                Object val = SkriptNetworkAddon.getInstance().getNetworkVariableManager()
                        .getNetworkVariable("network_player_server_" + pName);

                if (val != null) {
                    String server = val.toString();
                    SkriptNetworkAddon.getInstance().getNetworkVariableManager().setNetworkVariable(
                            "network_cmd_execution",
                            server + "|" + cmd + "|" + System.currentTimeMillis() + "|" + UUID.randomUUID()
                                    + "|PLAYER_EXECUTE|" + pName);
                }
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "execute command " + command.toString(e, debug) + " by network player "
                    + playerName.toString(e, debug);
        }
    }
}
