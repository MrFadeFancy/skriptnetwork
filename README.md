# SkriptNetworkAddon

**SkriptNetworkAddon** is a powerful and seamless cross-server bridging addon for Skript. It binds multiple Spigot/Paper servers together over a BungeeCord network, utilizing **Redis** for lightning-fast pub/sub messaging and **MySQL/SQLite** for persistent data storage.

It allows your Skripts to easily communicate across servers, share global variables without delay, execute remote proxy commands, and teleport players network-wide without needing complex Java sockets or third-party messaging systems.

---

## 🌟 Features

*   **Global Variables (Zero-Latency):** Share Skript variables instantly across all your servers using Redis and SQL. Variables are cached locally for zero-latency retrieval.
*   **Cross-Server Actions:** Kick players, message players, execute console commands, or trigger scripts on entirely different servers.
*   **Global Player Tracking:** Instantly know which server a player is currently connected to, or retrieve their last known server after they disconnect.
*   **Server Health & Heartbeats:** Track server online statuses and global/per-server player counts transparently.
*   **BungeeCord Integration:** Built-in hooks to BungeeCord for routing players across servers directly from your scripts.
*   **File System Elements:** Utility expressions to create, delete, read, and write directly to files.
*   **Graceful Degradation:** If Redis falls offline, the plugin gracefully falls back to a slower polling SQL buffer to ensure your packets eventually arrive.

---

## 📦 Installation & Setup

1.  Drop `SkriptNetworkAddon.jar` into your `plugins/` folder on **all** Spigot/Paper servers across your network.
2.  Restart the servers to generate the default `config.yml`.
3.  Configure `config.yml` on every server:
    *   Set a unique `general.server-name` for each server (e.g., `lobby-1`, `survival`, `skyblock`).
    *   Configure your **SQL Database** (SQLite is default, but MySQL is highly recommended for cross-server setups).
    *   Enable and configure **Redis** credentials (Highly recommended for instant messaging).
4.  Restart the servers.

---

## 📖 Skript Documentation

### 💻 Network Variables

Network variables act just like regular Skript variables, except they automatically sync across every server running the addon.

```skript
# Set a network variable (Syncs globally)
set network variable "global_event_active" to true
set network variable "player_coins_%uuid of player%" to 500

# Math operations are supported and evaluate atomically across servers!
add 10 to network variable "player_coins_%uuid of player%"
remove 5 from network variable "player_coins_%uuid of player%"

# Delete a variable
delete network variable "global_event_active"
```

### 📡 Cross-Server Communication

Easily dispatch actions to remote servers.

```skript
# Send a private message to a player on another server
send network message "&aHello from Survival!" to "Notch"

# Kick a player remotely from the entire proxy
kick network player "Notch" due to "&cYou have been banned globally."

# Broadcast across the entire network
network broadcast "&eA global booster has been activated!"
network broadcast "&eLobby rebooting!" to "lobby-1,lobby-2"
```

### ⚙️ Command Execution

Run commands on other servers, or force players to run commands.

```skript
# Console command on a specific server
execute network command "say Hello Lobby!" on server "lobby-1"

# Console command on EVERY server
execute network command "save-all" on all servers

# Console command run where the specific player is located
execute network command "give %player% diamond 1" on server of "Notch"

# Force every single player on the network to run a command
execute network command "spawn" on all players

# Force a specific network player to execute a command (like /hub)
execute network command "hub" as "Notch"
```

### 🧭 Teleportation & Player Tracking

Move players seamlessly and find out where they are.

```skript
# Connect a local player to another server
connect player to "survival"

# Connect a local player to wherever another player is currently playing
connect player to network player "Notch"

# Finding locations
set {_server} to network server of "Notch"
set {_lastServer} to previous network server of "Notch"
```

### 📊 Server Analytics

```skript
# Get player counts
set {_localPlayers} to player count of "survival"
set {_globalPlayers} to global network player count

# Retrieve the ping of a cross-server player
set {_ping} to network ping of "Notch"

# Server Health Checks
if network server "lobby-1" is online:
    broadcast "Lobby is up!"
if network server "minigames" is offline:
    broadcast "Minigames is down!"
```

### 📁 File Management Utilities

Local file manipulation on the machine running the script.

```skript
# Create and write to a file
create file "plugins/MyScripts/data.txt"
write "Hello World" to file "plugins/MyScripts/data.txt"

# Read from a file
set {_data} to content of file "plugins/MyScripts/data.txt"

# Delete a file
delete file "plugins/MyScripts/data.txt"
```

---

## 🛠️ Requirements & Compatibility

- **Spigot/Paper**: 1.8.8 - 1.20+
- **Skript**: 2.6+ recommended
- **Java**: 8+ (Java 17 recommended for modern servers)
- **Infrastructure**: A Redis server (strongly recommended) and a MySQL server (or SQLite for single-server usage). BungeeCord or Velocity (with Bungee forwarding) is required for player teleportation.

---
*Created by the FadeFancy Development Team.*
