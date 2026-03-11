package com.fadefancy.skriptnetwork.elements;

import ch.njol.skript.Skript;
import ch.njol.skript.classes.Changer;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.ExpressionType;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import ch.njol.util.coll.CollectionUtils;
import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;

/**
 * Registers syntax elements specifically dealing with the reading and modifying
 * of volatile network variables accessible across the proxy network.
 */
public class NetworkVariableElements {

    static {
        // Register the primary cross-server variable expression
        // Example logic: set network variable "foo" to "bar"
        Skript.registerExpression(ExprNetworkVariable.class, Object.class, ExpressionType.SIMPLE,
                "network [variable] %string%");
    }

    /**
     * Expression that represents an abstract network variable.
     * Supports fetching, establishing, adding, removing, and wiping remote
     * variables.
     */
    public static class ExprNetworkVariable extends SimpleExpression<Object> {

        private Expression<String> varName;

        @Override
        @SuppressWarnings("unchecked")
        public boolean init(Expression<?>[] exprs, int matchedPattern, Kleenean isDelayed,
                SkriptParser.ParseResult parseResult) {
            varName = (Expression<String>) exprs[0];
            return true;
        }

        /**
         * Fetches a snapshot of the variable's value.
         */
        @Override
        protected @Nullable Object[] get(Event e) {
            String name = varName.getSingle(e);
            if (name != null) {
                return new Object[] {
                        SkriptNetworkAddon.getInstance().getNetworkVariableManager().getNetworkVariable(name) };
            }
            return new Object[0];
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<?> getReturnType() {
            return Object.class;
        }

        @Override
        public String toString(@Nullable Event e, boolean debug) {
            return "network variable " + varName.toString(e, debug);
        }

        /**
         * Informs Skript about which setter actions (e.g. SET, DELETE, ADD) this
         * expression permits.
         */
        @Override
        public @Nullable Class<?>[] acceptChange(Changer.ChangeMode mode) {
            if (mode == Changer.ChangeMode.SET || mode == Changer.ChangeMode.ADD || mode == Changer.ChangeMode.REMOVE) {
                return CollectionUtils.array(Object.class);
            } else if (mode == Changer.ChangeMode.DELETE || mode == Changer.ChangeMode.RESET) {
                return CollectionUtils.array(); // Deleting requires no generic args
            }
            return null;
        }

        /**
         * Triggered automatically by Skript when a script forcefully changes the
         * variable.
         * Redirects the operation to the NetworkVariableManager cache layer.
         *
         * @param e     The event executing the change.
         * @param delta The data to apply to the variable.
         * @param mode  The type of manipulation requested (ADD, SET, DROP, etc).
         */
        @Override
        public void change(Event e, @Nullable Object[] delta, Changer.ChangeMode mode) {
            String name = varName.getSingle(e);
            if (name == null)
                return;

            if (mode == Changer.ChangeMode.SET && delta != null && delta.length > 0) {
                Object val = delta[0];
                SkriptNetworkAddon.getInstance().getNetworkVariableManager().setNetworkVariable(name, val);
            } else if (mode == Changer.ChangeMode.DELETE || mode == Changer.ChangeMode.RESET) {
                SkriptNetworkAddon.getInstance().getNetworkVariableManager().deleteNetworkVariable(name);
            } else if ((mode == Changer.ChangeMode.ADD || mode == Changer.ChangeMode.REMOVE) && delta != null
                    && delta.length > 0) {

                // --- Atomic Math Path ---
                // Facilitates remote calculation of numbers without race conditions
                double deltaVal = 0;
                try {
                    deltaVal = Double.parseDouble(delta[0].toString());
                } catch (NumberFormatException ex) {
                    return; // Ignore if trying to add text
                }

                if (mode == Changer.ChangeMode.REMOVE) {
                    deltaVal = -deltaVal;
                }

                // Push modification synchronously back to the network engine
                SkriptNetworkAddon.getInstance().getNetworkVariableManager().atomicIncrement(name, deltaVal);
            }
        }
    }
}
