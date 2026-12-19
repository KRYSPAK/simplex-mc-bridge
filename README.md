<p align="center">
  <img src="https://raw.githubusercontent.com/KRYSPAK/simplex-mc-bridge/refs/heads/main/SimplexBridge_banner.png" />
</p>

---

A Minecraft plugin that connects in-game chat with a SimpleX group chat. It uses the WebSocket interface of the SimpleX Terminal CLI to pass messages between Minecraft and SimpleX.

### Features
- Send Minecraft chat messages to a SimpleX group
- Send messages from the SimpleX group to Minecraft
- Send leave/join messages to a SimpleX group
- Send death/advancement messages to a SimpleX group
- Designed for Purpur 1.20.1
- Configurable

### Requirements
- A Minecraft server running Purpur 1.20.1 (or similar)
- SimpleX Terminal CLI with its WebSocket interface configured
- Java version required by your server and plugin

### Installation
1. Download the plugin JAR from the project's releases.
2. Place it in your servers `plugins` folder.
3. Configure the SimpleX Terminal CLI WebSocket connection and plugin settings.
4. Restart the server.

See the configuration file and the [SimpleX Terminal CLI documentation](https://simplex.chat/docs/cli.html) for connection details.

### Configuration
After the first server start, edit the plugin's `config.yml` in its folder under `plugins/`, then restart the server or use the plugin's reload command `/simplexbridge reload`.

```yaml
simplex:
  host: "127.0.0.1"
  port: 5226
  group-id: "1"

reconnect:
  interval-seconds: 10

inbound:
  # When true, only relay events whose groupId matches simplex.group-id.
  # If the SimpleX event doesn't contain a readable groupId, it is skipped.
  filter-to-configured-group: true
  ignore-bot-sent-messages: true

features:
  chat: true
  join: true
  quit: true
  death: true
  advancements: true

formats:
  minecraft-to-simplex: "**<{player}>** {message}"
  simplex-to-minecraft: "&f<&b# &f{name}&f> &r{message}"
  join: "*{player} joined the server*"
  quit: "*{player} left the server*"
  death: "*{message}*"
  advancement: "*{player} earned the advancement {advancement}*"
```

#### Settings
- `simplex.host` - Hostname or IP address of the SimpleX Terminal CLI WebSocket server (usually `127.0.0.1`).
- `simplex.port` - Port used by that WebSocket server.
- `simplex.group-id` - Group ID to use for the bridge.
- `reconnect.interval-seconds` - How many seconds to wait before trying to reconnect, if the WebSocket has disconnected.
- `inbound.filter-to-configured-group` - When enabled, only messages with readable group ID matching `simplex.group-id` are relayed. Events without a readable group ID are skipped.
- `inbound.ignore-bot-sent-messages` - When enabled, messages sent by the CLI account are not relayed back to Minecraft.
- `features.chat`, `features.join`, `features.quit`, `features.death` and `features.advancements` - Enable or disable relaying chat messages, server join messages, server leave messages, player death messages or advancement messages.
- `formats.minecraft-to-simplex` - Format used for messages sent from Minecraft to SimpleX.
- `formats.simplex-to-minecraft` - Format used for messages sent from SimpleX to Minecraft.
- `formats.join` - Format used for join messages sent from Minecraft to SimpleX.
- `formats.quit` - Format used for leave messages sent from Minecraft to SimpleX.
- `formats.death` - Format used for player death messages sent from Minecraft to SimpleX.
- `formats.advancement` - Format used for advancement messages sent from Minecraft to SimpleX.

### SimpleX Terminal CLI setup
Follow install instructions from [SimpleX Terminal CLI documentation](https://simplex.chat/docs/cli.html).<div></div>
Start the WebSocket server by `simplex-chat -p 5226`

### Building from source
1. Install `Java 21` and `Maven`.
2. Clone this repository.
3. Run `mvn package` in the root directory.

---

<img src="https://raw.githubusercontent.com/KRYSPAK/simplex-mc-bridge/refs/heads/main/SimplexBridge.png" align="left"/>
SimpleX Minecraft Bridge<br>
<a href="https://github.com/KRYSPAK/simplex-mc-bridge">github.com/KRYSPAK/simplex-mc-bridge</a>
