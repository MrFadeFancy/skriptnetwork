package com.fadefancy.skriptnetwork.managers;

import com.fadefancy.skriptnetwork.SkriptNetworkAddon;
import com.fadefancy.skriptnetwork.database.DatabaseManager;
import com.fadefancy.skriptnetwork.database.RedisManager;
import com.fadefancy.skriptnetwork.database.NetworkVariableUpdateEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages the multi-layered caching and transactional state of network
 * variables.
 * Implements a prioritized memory caching system backed by Redis, with a
 * secondary SQL write-through layer.
 * Resolves latency constraints by predicting local writes optimistically.
 */
public class NetworkVariableManager implements Listener {

    private final SkriptNetworkAddon plugin;
    private final DatabaseManager dbManager;
    private final RedisManager redisManager;

    // Zero-latency volatile memory store
    private final Map<String, CachedValue> cache = new ConcurrentHashMap<>();

    // Tracks asynchronous writes to prevent "Echo Suppression" (stale updates
    // overriding fresh local writes)
    private final Map<String, AtomicInteger> pendingOperations = new ConcurrentHashMap<>();

    // Ensures Redis updates execute strictly sequentially to prevent race
    // conditions
    private final ExecutorService updateExecutor = Executors.newSingleThreadExecutor();

    // Decouples SQL persisting latency entirely from the rapid Redis stream
    // execution
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();

    /**
     * Internal structure mirroring a network variable's state and meta-properties.
     */
    private static class CachedValue {
        String value;
        String type;
        long timestamp;

        public CachedValue(String value, String type, long timestamp) {
            this.value = value;
            this.type = type;
            this.timestamp = timestamp;
        }
    }

    /**
     * Instantiates the network memory manager and begins listening to cross-server
     * cache invalidation events.
     *
     * @param plugin       The core plugin.
     * @param dbManager    The SQL database bridge.
     * @param redisManager The Redis PubSub and memory bridge.
     */
    public NetworkVariableManager(SkriptNetworkAddon plugin, DatabaseManager dbManager, RedisManager redisManager) {
        this.plugin = plugin;
        this.dbManager = dbManager;
        this.redisManager = redisManager;

        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /**
     * Temporarily flags a variable key as having an active remote write operation
     * unresolved.
     */
    private void incrementPending(String name) {
        pendingOperations.computeIfAbsent(name, k -> new AtomicInteger(0)).incrementAndGet();
    }

    /**
     * Resolves the pending status of a variable key after an operation concludes.
     *
     * @return The number of operations still queued for this variable.
     */
    private int decrementPending(String name) {
        AtomicInteger counter = pendingOperations.get(name);
        if (counter == null)
            return 0;
        return counter.decrementAndGet();
    }

    /**
     * Modifies or creates a new variable globally across the network cache.
     * Evaluates optimistically (applies the value locally before the network
     * acknowledges).
     *
     * @param name  The designated key name.
     * @param value The raw object/value to bind. (Passing null simulates deletion).
     */
    public void setNetworkVariable(String name, Object value) {
        String serializedValue;
        String type;

        if (value == null) {
            deleteNetworkVariable(name);
            return;
        }

        // Object Class Type Inferencing
        if (value instanceof String) {
            serializedValue = (String) value;
            type = "String";
        } else if (value instanceof Number) {
            serializedValue = String.valueOf(value);
            type = "Number";
        } else if (value instanceof Boolean) {
            serializedValue = String.valueOf(value);
            type = "Boolean";
        } else {
            serializedValue = value.toString();
            type = "Object";
        }

        // 1. UPDATE LOCAL CACHE INSTANTLY (Zero Lag for the current server executing
        // the Skript)
        cache.put(name, new CachedValue(serializedValue, type, System.currentTimeMillis()));

        // Mark variable as dirty to protect against subsequent echo callbacks
        incrementPending(name);

        // 2. ASYNC UPDATE (Push data to Redis queue seamlessly)
        updateExecutor.submit(() -> {
            try {
                if (redisManager.isEnabled()) {
                    redisManager.setVariable(name, serializedValue, type); // Store & Publish (in one go)
                }
            } finally {
                decrementPending(name);
            }
        });

        // 3. PERSIST TO SQL (Ensure data outlives Redis service restarts)
        if (dbManager != null) {
            dbExecutor.submit(() -> {
                dbManager.setVariable(name, serializedValue, type);
            });
        }
    }

    /**
     * Purges a variable entirely from local cache, Redis, and the permanent SQL
     * engine.
     *
     * @param name Key of the variable to destroy.
     */
    public void deleteNetworkVariable(String name) {
        // 1. REMOVE LOCAL CACHE INSTANTLY
        cache.remove(name);

        incrementPending(name);

        // 2. ASYNC UPDATE (Redis Network Propogation)
        updateExecutor.submit(() -> {
            try {
                if (redisManager.isEnabled()) {
                    redisManager.publishUpdate(name, "DELETE", "DELETE");
                    redisManager.deleteVariable(name);
                }
            } finally {
                decrementPending(name);
            }
        });

        // 3. PERSIST TO SQL DOMAIN
        if (dbManager != null) {
            dbExecutor.submit(() -> {
                dbManager.setVariable(name, null, "DELETE");
            });
        }
    }

    /**
     * Retrieves a variable from memory, resorting to network lookup strictly upon
     * local cache miss.
     * 
     * @param name The variable string key.
     * @return The parsed Object representation, or null if untouched/deleted.
     */
    public Object getNetworkVariable(String name) {
        // 1. READ FROM LOCAL CACHE (Zero Latency access)
        if (cache.containsKey(name)) {
            CachedValue cv = cache.get(name);
            return parseValue(cv.value, cv.type);
        }

        // 2. CACHE MISS FALLBACK
        // Interrogates Redis on the calling thread briefly, caching the response for
        // subsequent local gets.
        if (redisManager.isEnabled()) {
            String value = redisManager.getVariable(name);
            String type = redisManager.getVariableType(name);
            if (value != null && type != null) {
                cache.put(name, new CachedValue(value, type, System.currentTimeMillis()));
                return parseValue(value, type);
            }
        }

        // 3. DEEP STORAGE FALLBACK
        // Look through SQL. Very slow, but prevents data loss if Redis evicted keys
        // unexpectedly.
        if (dbManager != null) {
            String value = dbManager.getVariable(name);
            String type = dbManager.getVariableType(name);
            if (value != null) {
                cache.put(name, new CachedValue(value, type, System.currentTimeMillis()));
                return parseValue(value, type);
            }
        }

        return null;
    }

    /**
     * Listens to Redis pub-sub updates originating from alternate proxy servers.
     * Evaluates whether the remote data should override local RAM or be
     * disregarded.
     *
     * @param e The Update event context.
     */
    @EventHandler
    public void onVariableUpdate(NetworkVariableUpdateEvent e) {
        // Discard reflective signals spawned by our own update routines
        if (e.isLocal()) {
            return;
        }

        // Avoid downgrading a fresh optimistic variable write with an older echo
        // received via Network latency
        AtomicInteger pending = pendingOperations.get(e.getVariableName());
        if (pending != null && pending.get() > 0) {
            return;
        }

        String val = e.getValue();
        String type = e.getType();

        // Integrate or remove the changed variable accordingly
        if (val != null && !val.equals("DELETE")) {
            cache.put(e.getVariableName(), new CachedValue(val, type, System.currentTimeMillis()));
        } else {
            cache.remove(e.getVariableName());
        }

        // Internal diagnostic view
        if (plugin.getConfig().getBoolean("general.debug", false)) {
            plugin.getLogger().info("[Sync] Updated local cache from network: " + e.getVariableName() + " = " + val);
        }
    }

    /**
     * Direct interface method permitting the HeartbeatManager to inject cache
     * updates directly.
     */
    public void updateCache(String name, String value, String type) {
        if (value != null && !value.equals("DELETE")) {
            cache.put(name, new CachedValue(value, type, System.currentTimeMillis()));
        } else {
            cache.remove(name);
        }
    }

    /**
     * Deserializes pure strings back into distinct Objects based on tracking
     * metadata context.
     * Crucial to keep numeric values acting nicely within the Skript environment.
     *
     * @param value The string serialized layout.
     * @param type  The identifier defining format.
     * @return The interpreted runtime Object.
     */
    private Object parseValue(String value, String type) {
        if (value == null)
            return null;
        if ("Number".equals(type)) {
            try {
                if (value.contains("."))
                    return Double.parseDouble(value);
                return Long.parseLong(value);
            } catch (NumberFormatException e) {
                return 0; // Better safe than dropping a heavy error stack
            }
        } else if ("Boolean".equals(type)) {
            return Boolean.parseBoolean(value);
        }
        return value;
    }

    /**
     * A sophisticated atomic incrementer capable of managing cross-server variable
     * math collisions effectively.
     * Ex: Server A adds 5 to Player Money, Server B subtracts 2 concurrently.
     * Relies centrally on backend Redis capabilities (HINCR / INCRBYFLOAT).
     *
     * @param name  The mathematical variable key.
     * @param delta Decimal shift value.
     */
    public void atomicIncrement(String name, double delta) {

        // --- Optimistic Math Update (Zero Latency Impression) ---
        if (cache.containsKey(name)) {
            try {
                CachedValue cv = cache.get(name);
                double val = Double.parseDouble(cv.value);
                val += delta;

                String cacheVal;
                // Intelligently strip precision zero-trailers if integers format better
                if (val == (long) val) {
                    cacheVal = String.valueOf((long) val);
                } else {
                    cacheVal = String.valueOf(val);
                }

                cache.put(name, new CachedValue(cacheVal, "Number", System.currentTimeMillis()));
            } catch (Exception ignored) {
            }
        }

        incrementPending(name);

        updateExecutor.submit(() -> {
            String newVal = null;
            try {
                if (redisManager.isEnabled()) {
                    // Send pure delta delta-query to resolve locking concerns directly in Redis
                    // thread
                    newVal = redisManager.incrementVariable(name, delta);

                    // Redis pub-subs back, which we suppress. So we verify write order below.
                    int remaining = decrementPending(name);

                    // IF there's still a pending write, discarding this new retrieval implies we
                    // mathematically overwrote its value already locally. Avoid regression!
                    if (remaining == 0 && newVal != null) {
                        cache.put(name, new CachedValue(newVal, "Number", System.currentTimeMillis()));
                    }
                } else {
                    decrementPending(name);
                }
            } catch (Exception e) {
                decrementPending(name); // Prevent soft-locking
                e.printStackTrace();
            }

            // Sync the finalized calculation result to SQL Storage passively
            if (dbManager != null && newVal != null) {
                final String finalVal = newVal;
                dbExecutor.submit(() -> {
                    dbManager.setVariable(name, finalVal, "Number");
                });
            } else if (dbManager != null) {
                dbExecutor.submit(() -> {
                    dbManager.incrementVariable(name, delta);
                });
            }
        });
    }

    /**
     * Halts all listener mechanics and safely terminates thread executors.
     */
    public void shutdown() {
        org.bukkit.event.HandlerList.unregisterAll(this);
        updateExecutor.shutdown();
        dbExecutor.shutdown();
    }
}
