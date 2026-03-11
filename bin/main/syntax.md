# SkriptNetworkAddon - Syntax Guide

This plugin connects your entire network, allowing you to share variables, execute commands, and track players across servers.

## Network Variables
Variables that are shared across all servers.
Supported Types: `String`, `Number`, `Boolean`.
Operations: `set`, `delete`, `add`, `remove`.
**Note:** `add` and `remove` operations are **Atomic** and **Race-Condition Free**. They use Redis for instant (<5ms) synchronization and MySQL for background persistence.


```skript
# Set a global variable
set network variable "global.motd" to "Welcome to the Network!"

# Read a global variable
set {_motd} to network variable "global.motd"
broadcast "%{_motd}%"

# Math operations (Atomic updates)
add 1 to network variable "global.player_count"
remove 50 from network variable "player.balance.%player%"

# Delete a variable
delete network variable "global.motd"
```

## Cross-Server Commands
Execute console commands on other servers or targeting players.

### 1. Execute on specific server
```skript
# Syntax: execute console command %string% on [network] server %string%
execute console command "say Hello from Hub!" on server "Creative"
```

### 2. Execute on specific player's server
Finds which server the player is on and executes the command there.
```skript
# Syntax: execute console command %string% on [network] player %string%
execute console command "kick %arg-1%" on network player arg-1
```

**Network Player Type:**
Used primarily for the **Kick** command or variables.
**Note:** Implicit parsing is disabled to prevent conflicts. You cannot use `parsed as network player`.
```skript
set {_target} to network player "M7MED1"
```

### 3. Execute on ALL servers/players
Runs the command everywhere or for every player.
```skript
# Run on ALL servers (once per server)
execute console command "stop" on server "ALL"

# Run for ALL players (iterates every player)
# Supports {player} placeholder
execute console command "crate give {player} key" on all network players
```

## Player Tracking
Check where players are and manage them.

```skript
# Get a player's current server name
set {_server} to network server of player "Notch"

# Check global online count
set {_total} to network global player count

# Check specific server count
set {_lobby_count} to network player count of "Lobby-1"

# Check if a server is online (Heartbeat check)
if network server "MiniGame-1" is online:
    broadcast "MiniGame-1 is ready!"
else:
    broadcast "MiniGame-1 is offline..."
```

## Network Management
Utilities for managing the network.

```skript
# Send a player to another server (BungeeCord)
# Syntax: send %player% to network server %string%
send player to network server "Survival"

# Kick a player from the network (BungeeCord)
kick network player "Hacker123" due to "Banned"

# Connect local player to a network player's server
# Syntax: connect %player% to network player %string%
connect player to network player "FriendName"

# Get a player's ping (Global)
set {_ping} to latency of network player "GamerTag"
```

## Network Files
Manage files across the network (Local file operations with network compatibility in mind).
**Note:** These are local file operations but namespaced to avoid conflicts.

```skript
# Create a file
create network file "plugins/MyPlugin/data.txt"

# Write to a file
write "Log Entry" to network file "plugins/MyPlugin/data.txt"

# Read a file
set {_content} to content of network file "plugins/MyPlugin/data.txt"

# Delete a file
delete network file "plugins/MyPlugin/data.txt"
```

## Messaging
Communication between servers.

```skript
# Broadcast to the entire network
broadcast network message "&cAlert: &eServer restart in 5 minutes!"

# Send a specific network message (Plugin Message channel)
# Supports Redis/SQL Fallback if no players are online (Console Friendly)
send network message "Hello" to player "Friend"
```

## Complete Example Script
Here is a full example script `network_manager.sk` that uses almost every feature:

```skript
command /networkmanager <text> <text>:
    permission: op
    trigger:
        # 1. Manage a specific server
        if arg-1 is "server":
            set {_server} to arg-2
            
            # Check Status
            if network server {_server} is online:
                send "&a%{_server}% is ONLINE."
                
                # Get Player Count
                set {_count} to network player count of {_server}
                send "&7Players: %{_count}%"
            else:
                send "&c%{_server}% is OFFLINE."

        # 2. Ban a player across the network
        if arg-1 is "ban":
            set {_player} to arg-2
            
            # Find where they are
            set {_server} to network server of player {_player}
            
            if {_server} is set:
                send "&eFound %{_player}% on server %{_server}%. Banning..."
                
                # Execute ban command on that specific server
                execute console command "ban %{_player}% Network Ban" on network server {_server}
                
                # Kick them from the proxy to be sure
                kick network player {_player} due to "&cYou have been banned from the network."
                
                # Broadcast to everyone
                broadcast network message "&c&lNETWORK &8» &e%{_player}% &7was banned from the network."
            else:
                send "&cPlayer %{_player}% is not online."

        # 3. Network Maintenance Mode
        if arg-1 is "maintenance":
            if arg-2 is "on":
                set network variable "global.maintenance" to "true"
                broadcast network message "&c&lNETWORK &8» &eMaintenance mode ENABLED."
                
                # Kick all players? (Optional logic)
                execute console command "kickall Maintenance" on all network players
            
            else if arg-2 is "off":
                delete network variable "global.maintenance"
                broadcast network message "&a&lNETWORK &8» &eMaintenance mode DISABLED."

on join:
    # Check Global Maintenance Variable
    set {_maint} to network variable "global.maintenance"
    if {_maint} is "true":
        if player does not have permission "network.admin":
            kick player due to "&cNetwork is currently in maintenance mode."
```
