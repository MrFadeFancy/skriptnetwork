package com.fadefancy.skriptnetwork.objects;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * A generalized object representing a player residing across the network
 * structure.
 * Wraps around the standard Bukkit player instance when the player is
 * physically
 * connected to the current host proxy.
 */
public class NetworkPlayer {

    private final String name;

    /**
     * Constructs a network player reference instance based solely on their
     * username.
     *
     * @param name The player's exact username handle.
     */
    public NetworkPlayer(String name) {
        this.name = name;
    }

    /**
     * Retrieves the username of this network player.
     *
     * @return The username as a string.
     */
    public String getName() {
        return name;
    }

    /**
     * Queries the local server dynamically to fetch the native Bukkit player object
     * if the player is physically logged into this exact server instance.
     *
     * @return The Bukkit Player instance, or null if they are on a remote
     *         server/offline.
     */
    public Player getPlayer() {
        return Bukkit.getPlayer(name);
    }

    /**
     * Soft check defining if the player is strictly logged into the local Bukkit
     * server environment.
     *
     * @return True if connected locally, false otherwise.
     */
    public boolean isOnline() {
        return getPlayer() != null;
    }

    /**
     * Renders the base username when coerced into a string format by Skript.
     */
    @Override
    public String toString() {
        return name;
    }

    /**
     * Compares equivalence primarily through internal string-case matching
     * to prevent object duplication conflicts.
     */
    @Override
    public boolean equals(Object obj) {
        if (obj instanceof NetworkPlayer) {
            return name.equalsIgnoreCase(((NetworkPlayer) obj).name);
        }
        return false;
    }
}
