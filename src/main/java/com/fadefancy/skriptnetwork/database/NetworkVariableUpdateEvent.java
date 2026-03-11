package com.fadefancy.skriptnetwork.database;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * A custom Bukkit event that is fired whenever a network variable is updated.
 * This event allows other plugins or Skript scripts to react to changes
 * in the network variable cache.
 */
public class NetworkVariableUpdateEvent extends Event {

    private static final HandlerList handlers = new HandlerList();

    private final String variableName;
    private final String value;
    private final String type;
    private final boolean isLocal;

    /**
     * Constructs a new NetworkVariableUpdateEvent.
     *
     * @param variableName The name/key of the updated variable.
     * @param value        The new fully serialized string value of the variable.
     * @param type         The data type defining the variable.
     * @param isLocal      Indicates if this update originated locally or came from
     *                     an external source (like Redis).
     */
    public NetworkVariableUpdateEvent(String variableName, String value, String type, boolean isLocal) {
        this.variableName = variableName;
        this.value = value;
        this.type = type;
        this.isLocal = isLocal;
    }

    /**
     * Constructs a new NetworkVariableUpdateEvent, assuming the update is external.
     *
     * @param variableName The name/key of the updated variable.
     * @param value        The new fully serialized string value of the variable.
     * @param type         The data type defining the variable.
     */
    public NetworkVariableUpdateEvent(String variableName, String value, String type) {
        this(variableName, value, type, false);
    }

    /**
     * Gets the name of the network variable that was updated.
     *
     * @return The variable name.
     */
    public String getVariableName() {
        return variableName;
    }

    /**
     * Gets the newly updated value of the network variable.
     *
     * @return The serialized variable value.
     */
    public String getValue() {
        return value;
    }

    /**
     * Gets the defined type of the network variable.
     *
     * @return The variable type.
     */
    public String getType() {
        return type;
    }

    /**
     * Checks if this update event was triggered by local server activity.
     *
     * @return True if the update is local, false if it originated externally.
     */
    public boolean isLocal() {
        return isLocal;
    }

    @Override
    public HandlerList getHandlers() {
        return handlers;
    }

    /**
     * Static method signature required by Bukkit for custom events.
     *
     * @return The HandlerList array attached to this event.
     */
    public static HandlerList getHandlerList() {
        return handlers;
    }
}
