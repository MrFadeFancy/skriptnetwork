package com.fadefancy.skriptnetwork.database;

import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;
import redis.clients.jedis.JedisPubSub;

import java.util.UUID;

/**
 * Manages Redis connections and operations for the plugin.
 * Handles publish/subscribe (Pub/Sub) mechanics to facilitate real-time
 * cross-server communication and network variable synchronization.
 */
public class RedisManager {

    private final SkriptNetworkAddon plugin;
    private JedisPool jedisPool;
    private boolean enabled;
    private JedisPubSub pubSub;
    private final String SERVER_ID = UUID.randomUUID().toString();
    private long lastErrorTime = 0;

    /**
     * Initializes the RedisManager and attempts to connect if enabled.
     *
     * @param plugin      The main plugin instance.
     * @param forceEnable Whether to forcefully enable Redis, overriding
     *                    configuration.
     */
    public RedisManager(SkriptNetworkAddon plugin, boolean forceEnable) {
        this.plugin = plugin;
        connect(forceEnable);
    }

    /**
     * Establishes a connection to the Redis server using JedisPool.
     * Configures authentication based on the plugin's configuration file.
     *
     * @param forceEnable If true, enforces Redis connection regardless of config
     *                    state.
     */
    private void connect(boolean forceEnable) {
        FileConfiguration config = plugin.getConfig();

        if (forceEnable) {
            enabled = true;
        } else {
            enabled = config.getBoolean("redis.enabled", false);
        }

        if (!enabled)
            return;

        String host = config.getString("redis.host", "localhost");
        int port = config.getInt("redis.port", 6379);
        String username = config.getString("redis.username", "default");
        String password = config.getString("redis.password", "");
        boolean useSsl = config.getBoolean("redis.ssl", false);

        JedisPoolConfig poolConfig = new JedisPoolConfig();

        // Connect based on provided authentication credentials
        if (password == null || password.isEmpty()) {
            jedisPool = new JedisPool(poolConfig, host, port);
        } else if (username != null && !username.isEmpty() && !username.equals("default")) {
            jedisPool = new JedisPool(poolConfig, host, port, 5000, username, password, useSsl);
        } else {
            // Fallback for simple password auth or explicit "default" username
            jedisPool = new JedisPool(poolConfig, host, port, 5000, username, password, useSsl);
        }

        startSubscriber();
    }

    /**
     * Starts an asynchronous subscriber thread that listens to Redis Pub/Sub
     * channels.
     * Parses incoming variable updates and triggers the NetworkVariableUpdateEvent.
     */
    private void startSubscriber() {
        new Thread(() -> {
            while (enabled && !Thread.currentThread().isInterrupted()) {
                try (Jedis jedis = jedisPool.getResource()) {
                    if (pubSub != null && pubSub.isSubscribed()) {
                        pubSub.unsubscribe();
                    }

                    pubSub = new JedisPubSub() {
                        @Override
                        public void onMessage(String channel, String message) {
                            if (channel.equals("skriptnetwork:var_update")) {
                                try {
                                    // Separator "|||" handles Skript's "::" safely.
                                    // Format: [name]|||[type]|||[value]|||[serverID]
                                    String[] parts = message.split("\\|\\|\\|", 4);
                                    if (parts.length >= 3) {
                                        String varName = parts[0];
                                        String type = parts[1];
                                        String value = parts[2];
                                        String incomingServerID = (parts.length == 4) ? parts[3] : "";

                                        boolean isLocal = incomingServerID.equals(SERVER_ID);

                                        // Dispatch event on the main thread to ensure Bukkit API safety
                                        Bukkit.getScheduler().runTask(plugin, () -> {
                                            Bukkit.getPluginManager().callEvent(
                                                    new NetworkVariableUpdateEvent(varName, value, type, isLocal));
                                        });
                                    } else {
                                        plugin.getLogger().warning("[Redis-Sub] Invalid format: " + message);
                                    }
                                } catch (Exception e) {
                                    plugin.getLogger().warning("Error processing Redis message: " + e.getMessage());
                                    e.printStackTrace();
                                }
                            }
                        }
                    };

                    plugin.getLogger().info("Redis Pub/Sub: Subscribing...");
                    jedis.subscribe(pubSub, "skriptnetwork:var_update");
                } catch (Exception e) {
                    plugin.getLogger().warning("Redis Subscriber failed/disconnected: " + e.getMessage());
                    plugin.getLogger().warning("Reconnecting in 5 seconds...");
                    try {
                        Thread.sleep(5000);
                    } catch (InterruptedException ignored) {
                        break;
                    }
                }
            }
        }, "SkriptNetwork-RedisSubscriber").start();
    }

    /**
     * Publishes a variable update to the Redis network.
     *
     * @param varName The variable name to update.
     * @param value   The variable value.
     * @param type    The variable type.
     */
    public void publishUpdate(String varName, String value, String type) {
        if (!enabled || jedisPool == null)
            return;

        int attempts = 3;
        while (attempts > 0) {
            try (Jedis jedis = jedisPool.getResource()) {
                jedis.publish("skriptnetwork:var_update", varName + "|||" + type + "|||" + value + "|||" + SERVER_ID);
                return; // Success
            } catch (Exception e) {
                attempts--;
                if (attempts > 0) {
                    plugin.getLogger().warning("Redis publish failed for '" + varName + "'. Retrying in 1s... ("
                            + attempts + " attempts left)");
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                } else {
                    logError("Failed to publish Redis update after retries: " + e.getMessage());
                }
            }
        }
    }

    /**
     * Logs errors while applying a 60-second cooldown to prevent console spam.
     *
     * @param msg The error message to log.
     */
    private void logError(String msg) {
        if (System.currentTimeMillis() - lastErrorTime > 60000) {
            plugin.getLogger().warning(msg + " (Suppressing further errors for 60s)");
            lastErrorTime = System.currentTimeMillis();
        }
    }

    /**
     * Checks if Redis is correctly established and enabled.
     *
     * @return True if enabled, false otherwise.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Executes a read/write test to verify the Redis connection state.
     */
    public void testConnection() {
        if (!enabled)
            return;

        plugin.getLogger().info("Testing Redis connection...");
        try (Jedis jedis = jedisPool.getResource()) {
            jedis.set("skriptnetwork:handshake", "success");
            String result = jedis.get("skriptnetwork:handshake");

            if ("success".equals(result)) {
                plugin.getLogger().info("Redis connection test: SUCCESS");
            } else {
                plugin.getLogger().severe("Redis connection test: FAILED (Read verification failed)");
            }

            jedis.del("skriptnetwork:handshake");
        } catch (Exception e) {
            plugin.getLogger().severe("Redis connection test: FAILED");
            plugin.getLogger().warning("Redis subscription failed: " + e.getMessage());
            // Redis failures do not throw blocking exceptions; it will attempt to retry
            // automatically.
        }
    }

    /**
     * Safely closes the Redis connection pool and associated subscribers.
     */
    public void close() {
        if (pubSub != null && pubSub.isSubscribed()) {
            pubSub.unsubscribe();
        }
        if (jedisPool != null) {
            jedisPool.close();
        }
    }

    // --- Storage Methods (For when Database is NONE) ---

    /**
     * Directly stores a variable in Redis without requiring a separate SQL
     * database.
     *
     * @param name  The variable name.
     * @param value The variable value.
     * @param type  The variable type.
     */
    public void setVariable(String name, String value, String type) {
        if (!enabled || jedisPool == null)
            return;

        try (Jedis jedis = jedisPool.getResource()) {
            String key = "skriptnetwork:var:" + name;
            jedis.hset(key, "value", value);
            jedis.hset(key, "type", type);
            // Publish directly on the same connection to notify other servers
            jedis.publish("skriptnetwork:var_update", name + "|||" + type + "|||" + value + "|||" + SERVER_ID);
        } catch (Exception e) {
            logError("Failed to save variable to Redis: " + e.getMessage());
        }
    }

    /**
     * Increments a stored numeric variable in Redis directly.
     * Supports both integer and float arithmetic.
     *
     * @param name  The variable name.
     * @param delta The numeric value to add.
     * @return The updated string value resulting from the increment.
     */
    public String incrementVariable(String name, double delta) {
        if (!enabled || jedisPool == null)
            return null;

        try (Jedis jedis = jedisPool.getResource()) {
            String key = "skriptnetwork:var:" + name;
            String newVal;

            // Differentiate between whole number (long) vs double/float precision
            if (delta == (long) delta) {
                long res = jedis.hincrBy(key, "value", (long) delta);
                newVal = String.valueOf(res);
                jedis.hset(key, "type", "Number");
            } else {
                double res = jedis.hincrByFloat(key, "value", delta);
                // Reformat integer results to prevent Skript type misinterpretation
                if (res == (long) res) {
                    newVal = String.valueOf((long) res);
                    jedis.hset(key, "value", newVal);
                } else {
                    newVal = String.valueOf(res);
                }
                jedis.hset(key, "type", "Number");
            }

            // Immediately broadcast the updated value to the network
            jedis.publish("skriptnetwork:var_update", name + "|||Number|||" + newVal + "|||" + SERVER_ID);
            return newVal;

        } catch (Exception e) {
            logError("Failed to increment variable in Redis: " + e.getMessage());
            return null;
        }
    }

    /**
     * Retrieves the value of a specific variable from Redis.
     *
     * @param name The variable name.
     * @return The data value as a string, or null if not found.
     */
    public String getVariable(String name) {
        if (!enabled || jedisPool == null)
            return null;

        try (Jedis jedis = jedisPool.getResource()) {
            return jedis.hget("skriptnetwork:var:" + name, "value");
        } catch (Exception e) {
            logError("Failed to fetch variable from Redis: " + e.getMessage());
            return null;
        }
    }

    /**
     * Retrieves the type associated with a given variable stored in Redis.
     *
     * @param name The variable name.
     * @return The type class name, or null if not found.
     */
    public String getVariableType(String name) {
        if (!enabled || jedisPool == null)
            return null;

        try (Jedis jedis = jedisPool.getResource()) {
            return jedis.hget("skriptnetwork:var:" + name, "type");
        } catch (Exception e) {
            logError("Failed to fetch variable type from Redis: " + e.getMessage());
            return null;
        }
    }

    /**
     * Deletes a given variable from Redis cache.
     *
     * @param name The variable name to remove.
     */
    public void deleteVariable(String name) {
        if (!enabled || jedisPool == null)
            return;

        try (Jedis jedis = jedisPool.getResource()) {
            jedis.del("skriptnetwork:var:" + name);
        } catch (Exception e) {
            logError("Failed to delete variable from Redis: " + e.getMessage());
        }
    }
}
