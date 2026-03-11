package com.fadefancy.skriptnetwork.elements;

import ch.njol.skript.Skript;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.ExpressionType;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.util.Kleenean;
import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;

/**
 * Specifically manages Skript bindings for retrieving cached details relating
 * to servers,
 * prominently extracting the last known server environment a player resided on
 * before disconnecting.
 */
public class ServerTrackerElements {

    static {
        // Expression exposing the last logged server assignment of a roaming network
        // player
        Skript.registerExpression(ExprPreviousServer.class, String.class, ExpressionType.SIMPLE,
                "[the] (previous|last) [network] server of %string%");
    }

    /**
     * Determines and serves Skript the most recent server ID bound to a queried
     * player profile name.
     */
    public static class ExprPreviousServer extends ch.njol.skript.lang.util.SimpleExpression<String> {
        private Expression<String> playerName;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            playerName = (Expression<String>) exprs[0];
            return true;
        }

        @Override
        protected @Nullable String[] get(Event e) {
            String currName = playerName.getSingle(e);
            if (currName != null) {
                // Poll memory for the retained last assigned proxy server
                Object val = SkriptNetworkAddon.getInstance().getNetworkVariableManager()
                        .getNetworkVariable("network_player_last_server_" + currName);
                if (val != null) {
                    return new String[] { val.toString() };
                }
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
            return "previous server of " + playerName.toString(e, debug);
        }
    }
}
