package com.kryspak.simplexmcbridge;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import io.papermc.paper.advancement.AdvancementDisplay;

import java.net.URI;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

public final class SimplexMcBridge extends JavaPlugin
        implements Listener, CommandExecutor {

    private final Gson gson = new Gson();
    private final AtomicBoolean connecting = new AtomicBoolean(false);

    private volatile WebSocketClient socket;
    private BukkitTask reconnectTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);

        if (getCommand("simplexbridge") != null) {
            getCommand("simplexbridge").setExecutor(this);
        }

        scheduleReconnectLoop();
        connectNow();
    }

    private String websocketUrl() {
        String host = getConfig().getString("simplex.host", "127.0.0.1");
        int port = getConfig().getInt("simplex.port", 5226);
        return "ws://" + host + ":" + port + "/";
    }

    private String groupId() {
        return getConfig().getString("simplex.group-id", "1")
                .replace("#", "")
                .trim();
    }

    private void connectNow() {
        WebSocketClient current = socket;
        if (current != null && current.isOpen()) {
            return;
        }

        if (!connecting.compareAndSet(false, true)) {
            return;
        }

        try {
            WebSocketClient newSocket = new WebSocketClient(
                    URI.create(websocketUrl())
            ) {
                @Override
                public void onOpen(ServerHandshake handshake) {
                    connecting.set(false);
                    getLogger().info("Connected to SimpleX WebSocket.");
                    sendApiCommand("/_start");
                }

                @Override
                public void onMessage(String raw) {
                    handleSimplexEvent(raw);
                }

                @Override
                public void onClose(int code, String reason, boolean remote) {
                    connecting.set(false);
                    getLogger().warning("SimpleX WebSocket closed: " + reason);
                }

                @Override
                public void onError(Exception exception) {
                    connecting.set(false);
                    getLogger().warning("SimpleX WebSocket error: "
                            + exception.getMessage());
                }
            };

            socket = newSocket;
            newSocket.connect();
        } catch (Exception exception) {
            connecting.set(false);
            getLogger().warning("Could not start SimpleX connection: "
                    + exception.getMessage());
        }
    }

    private void scheduleReconnectLoop() {
        if (reconnectTask != null) {
            reconnectTask.cancel();
        }

        long seconds = Math.max(
                2L,
                getConfig().getLong("reconnect.interval-seconds", 10L)
        );
        long ticks = seconds * 20L;

        reconnectTask = Bukkit.getScheduler().runTaskTimerAsynchronously(
                this,
                () -> {
                    WebSocketClient current = socket;
                    if ((current == null || !current.isOpen())
                            && !connecting.get()) {
                        connectNow();
                    }
                },
                ticks,
                ticks
        );
    }

    private void reconnectNow() {
        WebSocketClient oldSocket = socket;
        socket = null;
        connecting.set(false);

        if (oldSocket != null) {
            oldSocket.close();
        }

        // Let the old connection begin closing before opening another.
        Bukkit.getScheduler().runTaskLater(this, this::connectNow, 2L);
    }

    private void sendApiCommand(String command) {
        WebSocketClient current = socket;
        if (current == null || !current.isOpen()) {
            return;
        }

        JsonObject request = new JsonObject();
        request.addProperty("corrId", UUID.randomUUID().toString());
        request.addProperty("cmd", command);

        try {
            synchronized (current) {
                current.send(gson.toJson(request));
            }
        } catch (Exception exception) {
            getLogger().warning("Could not send SimpleX command: "
                    + exception.getMessage());
        }
    }

    private void sendToSimplex(String formatKey, String... replacements) {
        String template = getConfig().getString(formatKey, "");
        if (template.isBlank()) {
            return;
        }

        String message = applyPlaceholders(template, replacements);
        message = ChatColor.stripColor(message)
                .replace('\n', ' ')
                .replace('\r', ' ');

        String id = groupId();
        if (id.isBlank()) {
            getLogger().warning("simplex.group-id is empty; message not sent.");
            return;
        }

        sendApiCommand("/_send #" + id + " text " + message);
    }

    private String applyPlaceholders(String template, String... replacements) {
        String result = template;

        for (int i = 0; i + 1 < replacements.length; i += 2) {
            result = result.replace(
                    "{" + replacements[i] + "}",
                    replacements[i + 1]
            );
        }

        return result;
    }

    @EventHandler
    public void onMinecraftChat(AsyncPlayerChatEvent event) {
        if (!getConfig().getBoolean("features.chat", true)) {
            return;
        }

        sendToSimplex(
                "formats.minecraft-to-simplex",
                "player", event.getPlayer().getName(),
                "message", event.getMessage()
        );
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (getConfig().getBoolean("features.join", true)) {
            sendToSimplex("formats.join",
                    "player", event.getPlayer().getName());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (getConfig().getBoolean("features.quit", true)) {
            sendToSimplex("formats.quit",
                    "player", event.getPlayer().getName());
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        if (!getConfig().getBoolean("features.death", true)) {
            return;
        }

        String deathMessage = event.getDeathMessage();
        if (deathMessage == null) {
            deathMessage = event.getEntity().getName() + " died";
        }

        sendToSimplex("formats.death", "message", deathMessage);
    }

    @EventHandler
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        if (!getConfig().getBoolean("features.advancements", true)) {
            return;
        }

        AdvancementDisplay display = event.getAdvancement().getDisplay();
        if (display == null || !display.doesAnnounceToChat()) {
            return;
        }

        // On 1.20.1 title() returns the readable title string.
        sendToSimplex(
                "formats.advancement",
                "player", event.getPlayer().getName(),
                "advancement", PlainTextComponentSerializer.plainText().serialize(display.title())
        );
    }

    private void handleSimplexEvent(String raw) {
        try {
            JsonObject root = JsonParser.parseString(raw).getAsJsonObject();

            // Ignore command replies, such as replies to our own /_send.
            if (root.has("corrId") && !root.get("corrId").isJsonNull()) {
                return;
            }

            if (!root.has("resp") || !root.get("resp").isJsonObject()) {
                return;
            }

            JsonObject response = root.getAsJsonObject("resp");
            if (!response.has("type")
                    || !"newChatItems".equals(
                            response.get("type").getAsString())
                    || !response.has("chatItems")
                    || !response.get("chatItems").isJsonArray()) {
                return;
            }

            JsonArray items = response.getAsJsonArray("chatItems");

            for (JsonElement element : items) {
                if (!element.isJsonObject()) {
                    continue;
                }

                JsonObject wrapper = element.getAsJsonObject();

                if (getConfig().getBoolean(
                        "inbound.filter-to-configured-group", true)) {
                    String actualGroupId = findStringForKey(
                            wrapper.get("chatInfo"), "groupId"
                    );

                    if (actualGroupId == null
                            || !normalizeId(actualGroupId)
                                    .equals(normalizeId(groupId()))) {
                        continue;
                    }
                }

                String message = extractReceivedText(wrapper);
                if (message == null || message.isBlank()) {
                    continue;
                }

                if (getConfig().getBoolean(
                        "inbound.ignore-bot-sent-messages", true)
                        && !isReceivedMessage(wrapper)) {
                    continue;
                }

                String displayName = findMemberDisplayName(wrapper);
                String format = getConfig().getString(
                        "formats.simplex-to-minecraft",
                        "&b[#] &f{name}&7: &r{message}"
                );

                String rendered = applyPlaceholders(
                        format,
                        "name", displayName,
                        "message", message
                );

                String finalMessage = ChatColor.translateAlternateColorCodes(
                        '&', rendered
                );

                Bukkit.getScheduler().runTask(this,
                        () -> Bukkit.broadcastMessage(finalMessage));
            }
        } catch (Exception exception) {
            getLogger().warning("Could not parse SimpleX event: "
                    + exception.getMessage());
        }
    }

    private boolean isReceivedMessage(JsonObject wrapper) {
        JsonObject chatItem = objectAt(wrapper, "chatItem");
        JsonObject content = objectAt(chatItem, "content");

        if (content == null) {
            return false;
        }

        if (content.has("type")
                && "rcvMsgContent".equals(
                        content.get("type").getAsString())) {
            return true;
        }

        // Tolerate the alternate nested shape used by some API versions.
        return content.has("rcvMsgContent");
    }

    private String extractReceivedText(JsonObject wrapper) {
        JsonObject chatItem = objectAt(wrapper, "chatItem");
        JsonObject content = objectAt(chatItem, "content");

        if (content == null) {
            return null;
        }

        JsonObject msgContent = null;

        if (content.has("type")
                && "rcvMsgContent".equals(
                        content.get("type").getAsString())) {
            msgContent = objectAt(content, "msgContent");
        } else if (content.has("rcvMsgContent")) {
            msgContent = objectAt(
                    objectAt(content, "rcvMsgContent"),
                    "msgContent"
            );
        }

        if (msgContent == null
                || !msgContent.has("type")
                || !"text".equals(msgContent.get("type").getAsString())
                || !msgContent.has("text")
                || !msgContent.get("text").isJsonPrimitive()) {
            return null;
        }

        return msgContent.get("text").getAsString();
    }

    private String findMemberDisplayName(JsonObject wrapper) {
        JsonObject chatItem = objectAt(wrapper, "chatItem");
        JsonObject chatDir = objectAt(chatItem, "chatDir");

        String name = findStringForKeys(
                chatDir,
                "displayName",
                "localDisplayName",
                "memberName"
        );

        if (name == null) {
            name = findStringForKeys(
                    chatItem,
                    "displayName",
                    "localDisplayName",
                    "memberName"
            );
        }

        return name == null || name.isBlank() ? "SimpleX" : name;
    }

    private String findStringForKey(JsonElement element, String wantedKey) {
        if (element == null || !element.isJsonObject()) {
            return null;
        }

        JsonObject object = element.getAsJsonObject();

        if (object.has(wantedKey) && object.get(wantedKey).isJsonPrimitive()) {
            return object.get(wantedKey).getAsString();
        }

        for (String key : object.keySet()) {
            String found = findStringForKey(object.get(key), wantedKey);
            if (found != null) {
                return found;
            }
        }

        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                String found = findStringForKey(child, wantedKey);
                if (found != null) {
                    return found;
                }
            }
        }

        return null;
    }

    private String findStringForKeys(JsonElement element, String... keys) {
        if (element == null) {
            return null;
        }

        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();

            for (String key : keys) {
                if (object.has(key) && object.get(key).isJsonPrimitive()) {
                    return object.get(key).getAsString();
                }
            }

            // Prefer member/profile objects over unrelated event metadata.
            String[] preferred = {
                    "memberProfile", "fromProfile", "profile", "member"
            };

            for (String key : preferred) {
                if (object.has(key)) {
                    String found = findStringForKeys(object.get(key), keys);
                    if (found != null) {
                        return found;
                    }
                }
            }

            for (String key : object.keySet()) {
                String found = findStringForKeys(object.get(key), keys);
                if (found != null) {
                    return found;
                }
            }
        } else if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                String found = findStringForKeys(child, keys);
                if (found != null) {
                    return found;
                }
            }
        }

        return null;
    }

    private JsonObject objectAt(JsonObject object, String key) {
        if (object == null
                || !object.has(key)
                || !object.get(key).isJsonObject()) {
            return null;
        }

        return object.getAsJsonObject(key);
    }

    private String normalizeId(String id) {
        return id == null ? "" : id.replace("#", "").trim();
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!sender.hasPermission("simplexmcbridge.admin")) {
            sender.sendMessage(ChatColor.RED + "You don't have permission.");
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sender.sendMessage(ChatColor.AQUA
                    + "/simplexbridge status|reconnect|reload");
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "status" -> {
                WebSocketClient current = socket;
                sender.sendMessage(ChatColor.YELLOW + "SimpleX: "
                        + (current != null && current.isOpen()
                        ? ChatColor.GREEN + "connected"
                        : ChatColor.RED + "disconnected"));
                sender.sendMessage(ChatColor.YELLOW + "Endpoint: "
                        + websocketUrl());
                sender.sendMessage(ChatColor.YELLOW + "Group: #"
                        + groupId());
            }

            case "reconnect" -> {
                reconnectNow();
                sender.sendMessage(ChatColor.GREEN
                        + "Reconnect requested.");
            }

            case "reload" -> {
                reloadConfig();
                scheduleReconnectLoop();
                reconnectNow();
                sender.sendMessage(ChatColor.GREEN
                        + "Config reloaded; reconnect requested.");
            }

            default -> sender.sendMessage(ChatColor.RED
                    + "Usage: /simplexbridge status|reconnect|reload");
        }

        return true;
    }

    @Override
    public void onDisable() {
        if (reconnectTask != null) {
            reconnectTask.cancel();
        }

        WebSocketClient current = socket;
        socket = null;

        if (current != null) {
            current.close();
        }
    }
}
