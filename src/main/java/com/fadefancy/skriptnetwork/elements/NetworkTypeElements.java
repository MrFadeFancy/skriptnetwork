package com.fadefancy.skriptnetwork.elements;

import ch.njol.skript.Skript;
import ch.njol.skript.classes.ClassInfo;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.ExpressionType;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.skript.registrations.Classes;
import ch.njol.util.Kleenean;
import com.fadefancy.skriptnetwork.objects.NetworkPlayer;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;

import java.io.StreamCorruptedException;

/**
 * Registers custom Skript types (classes) used by the plugin.
 * Defines how Skript handles and serializes NetworkPlayer objects.
 */
public class NetworkTypeElements {

    static {
        // Register the 'networkplayer' type to allow Skript variables to hold
        // NetworkPlayer instances
        Classes.registerClass(new ClassInfo<>(NetworkPlayer.class, "networkplayer")
                .user("network ?players?")
                .name("Network Player")
                .description("Represents a conceptual player connected to the network via Redis or BungeeCord.")
                .since("1.0")
                // Note: Skript parser mapping was deliberately removed to prevent regex
                // conflicts
                // between native Bukkit players and NetworkPlayers
                .serializer(new ch.njol.skript.classes.Serializer<NetworkPlayer>() {

                    /**
                     * Serializes the NetworkPlayer object into a storable format.
                     */
                    @Override
                    public ch.njol.yggdrasil.Fields serialize(NetworkPlayer np) {
                        ch.njol.yggdrasil.Fields f = new ch.njol.yggdrasil.Fields();
                        f.putObject("name", np.getName());
                        return f;
                    }

                    /**
                     * Deserialization fallback (unused as we provide direct instantiation).
                     */
                    @Override
                    public void deserialize(NetworkPlayer o, ch.njol.yggdrasil.Fields f) {
                        // Handled by the other deserialize method
                    }

                    /**
                     * Reconstructs a NetworkPlayer object from stored variable data.
                     */
                    @Override
                    public NetworkPlayer deserialize(ch.njol.yggdrasil.Fields fields) throws StreamCorruptedException {
                        return new NetworkPlayer(fields.getObject("name", String.class));
                    }

                    @Override
                    public boolean mustSyncDeserialization() {
                        return false;
                    }

                    @Override
                    protected boolean canBeInstantiated() {
                        return false;
                    }
                }));

        // Allow script-side explicit conversion using 'network player %string%'
        Skript.registerExpression(ExprNetworkPlayer.class, NetworkPlayer.class, ExpressionType.SIMPLE,
                "network player %string%");
    }

    /**
     * Expression that constructs a NetworkPlayer object from a simple string name.
     * Often used as: set {_p} to network player "Steve"
     */
    public static class ExprNetworkPlayer extends SimpleExpression<NetworkPlayer> {
        private Expression<String> name;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            name = (Expression<String>) exprs[0];
            return true;
        }

        @Override
        protected @Nullable NetworkPlayer[] get(Event e) {
            String s = name.getSingle(e);
            if (s != null) {
                return new NetworkPlayer[] { new NetworkPlayer(s) };
            }
            return new NetworkPlayer[0];
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<? extends NetworkPlayer> getReturnType() {
            return NetworkPlayer.class;
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "network player " + name.toString(e, debug);
        }
    }
}
