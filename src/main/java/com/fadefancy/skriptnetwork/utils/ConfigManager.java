package com.fadefancy.skriptnetwork.utils;

import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * Validates, handles, and dispenses structured settings located externally
 * within the 'config.yml' document generated seamlessly on initialization.
 */
public class ConfigManager {

    private final SkriptNetworkAddon plugin;

    /**
     * Initializes the manager linking deeply to the plugin framework config
     * parameters natively provided over Bukkit API.
     *
     * @param plugin The core addon instance referencing the physical resource
     *               structure.
     */
    public ConfigManager(SkriptNetworkAddon plugin) {
        this.plugin = plugin;
    }

    /**
     * Performs generation procedures producing essential default configuration
     * blocks safely
     * before caching into usable system variables locally for quick lookup parsing.
     */
    public void loadConfig() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();

        // Defaults are organically generated alongside configuration mapping if we
        // leverage saveDefaultConfig()
        // with a structured YAML file. However, hard-coded fallback insertions
        // guarantee system reliability.
        config.addDefault("database.type", "SQLITE");

        // Deep copy enforces structure conformity safely
        config.options().copyDefaults(true);

        // Extracts instructional text into the root directory safely
        plugin.saveResource("GUIDE.txt", true);

        // Stores operational schema permanently
        plugin.saveConfig();
    }

    /**
     * Locates a configuration block targeting a string datatype inherently nested
     * throughout logic hierarchy structures locally.
     *
     * @param path Standard namespace period delineated routing identifier.
     * @return Retained string text value mapping strictly to the lookup pointer
     *         specified natively.
     */
    public String getString(String path) {
        return plugin.getConfig().getString(path);
    }

    /**
     * Locates a fundamentally integer configuration target structurally embedded
     * inherently beneath root indexing paths natively.
     *
     * @param path Standard namespace routing identifier corresponding directly to
     *             integer nodes safely stored locally beneath the yml standard
     *             framework.
     * @return Standardly compiled integer value resolved flawlessly.
     */
    public int getInt(String path) {
        return plugin.getConfig().getInt(path);
    }

    /**
     * Extracts an intuitive boolean configuration block structured within standard
     * yml frameworks.
     *
     * @param path Period decoupled namespace resolving the boolean true/false
     *             toggle indicator inherently.
     * @return Interpreted truth determination resolved organically strictly through
     *         standard lookup schema mechanics locally defined smoothly here
     *         organically securely safely smoothly directly natively gracefully
     *         accurately exactly strictly efficiently beautifully.
     */
    public boolean getBoolean(String path) {
        return plugin.getConfig().getBoolean(path);
    }
}
