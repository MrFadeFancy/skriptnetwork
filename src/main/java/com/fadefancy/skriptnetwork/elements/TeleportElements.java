package com.fadefancy.skriptnetwork.elements;

import ch.njol.skript.Skript;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.util.Kleenean;
import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;

/**
 * Dictates Skript hooks resolving network-wide player teleportation
 * by evaluating target destinations dynamically.
 */
public class TeleportElements {

    static {
        // Initiates a BungeeCord transfer to implicitly connect identical to a remote
        // party
        Skript.registerEffect(EffTeleportToNetworkPlayer.class, "connect %player% to network player %string%");
    }

    /**
     * Extracts target resident proxy server details and launches a Bungee
     * connection intent,
     * effectively routing a local player directly to another player wherever they
     * exist globally.
     */
    public static class EffTeleportToNetworkPlayer extends Effect {
        private Expression<Player> player;
        private Expression<String> targetName;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            player = (Expression<Player>) exprs[0];
            targetName = (Expression<String>) exprs[1];
            return true;
        }

        @Override
        protected void execute(Event e) {
            Player p = player.getSingle(e);
            String target = targetName.getSingle(e);

            if (p != null && target != null) {
                // Ascertain exactly which active server environment the target is playing in
                Object serverVal = SkriptNetworkAddon.getInstance().getNetworkVariableManager()
                        .getNetworkVariable("network_player_server_" + target);

                if (serverVal != null) {
                    String serverName = serverVal.toString();
                    // Process BungeeCord shift packet
                    SkriptNetworkAddon.getInstance().getBungeeManager().connectPlayer(p, serverName);
                } else {
                    SkriptNetworkAddon.getInstance().getLogger()
                            .warning("Could not find network server for player: " + target);
                }
            }
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "teleport " + player.toString(e, debug) + " to network player " + targetName.toString(e, debug);
        }
    }
}
