package cn.xiaozhou233.juiceaddons.network;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import okhttp3.Request;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.function.Consumer;

public final class IrcClient {
    private static final String URL = "ws://127.0.0.1:8080/ws/irc";
    public static final Logger LOGGER = LoggerFactory.getLogger(JuiceAddons.MOD_ID + "/irc");

    private static final Object LOCK = new Object();
    private static final int MAX_MESSAGE_LENGTH = 256;
    private static final int MAX_QUEUED_MESSAGES = 32;
    private static final long MIN_SEND_INTERVAL_MS = 250L;
    private static final long CONNECT_TIMEOUT_MS = 30000L;
    private static final long DISABLE_GRACE_MS = 10000L;
    private static final long[] RECONNECT_DELAYS_MS = {1000L, 2000L, 5000L, 10000L, 30000L};

    @Nullable
    private static volatile Listener listener;
    private static boolean enabled;
    private static boolean connecting;
    private static boolean authenticated;
    private static boolean reconnectBlocked;
    private static int generation;
    private static int reconnectAttempt;
    private static long nextReconnectAt;
    @Nullable
    private static WebSocket socket;
    private static final ArrayDeque<String> pendingMessages = new ArrayDeque<>();
    private static int nonceCounter;
    private static long nextSendAt;
    private static long connectionDeadlineAt;
    private static long pendingDisableAt;
    private static boolean failureLogged;

    private IrcClient() {
    }

    public enum SendResult {
        SENT,
        QUEUED,
        DISABLED,
        RECONNECT_REQUIRED,
        INVALID_MESSAGE,
        TOO_LONG,
        QUEUE_FULL
    }

    public interface Listener {
        void onConnecting();

        void onWelcome(Welcome welcome);

        void onChat(ChatMessage message);

        void onUserJoined(UserEvent event);

        void onUserLeft(UserEvent event);

        void onError(String code, String message);

        void onDisconnected(int statusCode, String reason, boolean reconnecting, long retryDelayMs);

        void onConnectFailed(String error, boolean reconnecting, long retryDelayMs);

        void onConnectTimeout();
    }

    public record Welcome(
            String sessionId,
            String uuid,
            String username,
            String rank,
            String rankPrefix,
            String channel,
            String motd,
            String serverTime
    ) {
    }

    public record ChatMessage(
            String messageId,
            String uuid,
            String username,
            String rank,
            String rankPrefix,
            String channel,
            String message,
            String timestamp
    ) {
    }

    public record UserEvent(
            String uuid,
            String username,
            String rank,
            String rankPrefix,
            String channel,
            String timestamp
    ) {
    }

    public static void setListener(@Nullable Listener listener) {
        IrcClient.listener = listener;
    }

    public static void setEnabled(boolean value) {
        synchronized (LOCK) {
            if (enabled == value) {
                return;
            }

            enabled = value;
            reconnectBlocked = false;
            reconnectAttempt = 0;
            nextReconnectAt = 0L;
            failureLogged = false;

            if (value) {
                pendingDisableAt = 0L;
                connectionDeadlineAt = authenticated
                        ? 0L
                        : System.currentTimeMillis() + CONNECT_TIMEOUT_MS;
            } else if (authenticated && socket != null) {
                // Keep the session alive briefly so rapid toggling does not
                // broadcast user_left / user_joined to everyone in the channel.
                pendingDisableAt = System.currentTimeMillis() + DISABLE_GRACE_MS;
                connectionDeadlineAt = 0L;
            } else {
                closeLocked("IRC disabled");
            }
        }
    }

    public static void connectNow() {
        boolean started;
        synchronized (LOCK) {
            if (!enabled || reconnectBlocked || socket != null || connecting) {
                return;
            }

            nextReconnectAt = 0L;
            started = connectLocked();
        }

        if (started) {
            dispatch(Listener::onConnecting);
        }
    }

    public static void tick() {
        boolean started = false;
        boolean timedOut = false;
        synchronized (LOCK) {
            if (!enabled && pendingDisableAt > 0L
                    && System.currentTimeMillis() >= pendingDisableAt) {
                pendingDisableAt = 0L;
                closeLocked("IRC disabled");
            }

            if (enabled && !authenticated && connectionDeadlineAt > 0L
                    && System.currentTimeMillis() >= connectionDeadlineAt) {
                connectionDeadlineAt = 0L;
                reconnectBlocked = true;
                closeLocked("Connection timeout");
                timedOut = true;
            } else if (enabled && !reconnectBlocked && socket == null && !connecting
                    && System.currentTimeMillis() >= nextReconnectAt) {
                started = connectLocked();
            }
        }

        if (timedOut) {
            dispatch(Listener::onConnectTimeout);
        }
        if (started) {
            dispatch(Listener::onConnecting);
        }

        pumpQueue();
    }

    public static SendResult sendMessage(String rawMessage) {
        String message = rawMessage == null ? "" : rawMessage.strip();
        if (message.isEmpty()) {
            return SendResult.INVALID_MESSAGE;
        }
        if (message.codePointCount(0, message.length()) > MAX_MESSAGE_LENGTH) {
            return SendResult.TOO_LONG;
        }

        synchronized (LOCK) {
            if (!enabled) {
                return SendResult.DISABLED;
            }
            if (reconnectBlocked) {
                return SendResult.RECONNECT_REQUIRED;
            }

            if (authenticated && socket != null && pendingMessages.isEmpty() && trySendLocked(message)) {
                return SendResult.SENT;
            }

            if (pendingMessages.size() >= MAX_QUEUED_MESSAGES) {
                return SendResult.QUEUE_FULL;
            }

            pendingMessages.addLast(message);
            return SendResult.QUEUED;
        }
    }

    public static boolean isConnected() {
        synchronized (LOCK) {
            return authenticated && socket != null;
        }
    }

    public static void shutdown() {
        synchronized (LOCK) {
            enabled = false;
            reconnectBlocked = true;
            closeLocked("Client shutting down");
        }
    }

    private static boolean connectLocked() {
        generation++;
        final int connectionGeneration = generation;
        connecting = true;
        reconnectBlocked = false;

        Request request = new Request.Builder().url(URL).build();
        try {
            socket = HttpClient.getClient().newWebSocket(request, new SocketListener(connectionGeneration));
            return true;
        } catch (RuntimeException exception) {
            socket = null;
            connecting = false;
            long delay = scheduleReconnectLocked();
            logConnectionFailure("Failed to open IRC connection", exception);
            dispatch(listener -> listener.onConnectFailed(
                    exception.getClass().getSimpleName(), true, delay));
            return false;
        }
    }

    private static void closeLocked(String reason) {
        generation++;
        WebSocket current = socket;
        socket = null;
        connecting = false;
        authenticated = false;
        connectionDeadlineAt = 0L;
        pendingDisableAt = 0L;
        pendingMessages.clear();

        if (current != null) {
            JsonObject quit = new JsonObject();
            quit.addProperty("type", "quit");
            current.send(quit.toString());
            current.close(1000, reason);
        }
    }

    private static boolean trySendLocked(String message) {
        long now = System.currentTimeMillis();
        if (now < nextSendAt) {
            return false;
        }
        if (!sendChatLocked(message)) {
            return false;
        }

        nextSendAt = now + MIN_SEND_INTERVAL_MS;
        return true;
    }

    private static void pumpQueue() {
        synchronized (LOCK) {
            if (!enabled || reconnectBlocked || !authenticated || socket == null) {
                return;
            }

            while (!pendingMessages.isEmpty()) {
                String message = pendingMessages.peekFirst();
                if (!trySendLocked(message)) {
                    return;
                }
                pendingMessages.removeFirst();
            }
        }
    }

    private static boolean sendChatLocked(String message) {
        WebSocket current = socket;
        if (current == null) {
            return false;
        }

        JsonObject packet = new JsonObject();
        packet.addProperty("type", "chat");
        packet.addProperty("message", message);
        packet.addProperty("nonce", Integer.toString(++nonceCounter));

        try {
            return current.send(packet.toString());
        } catch (RuntimeException exception) {
            LOGGER.warn("Failed to send IRC message", exception);
            return false;
        }
    }

    private static long scheduleReconnectLocked() {
        long delay = RECONNECT_DELAYS_MS[Math.min(reconnectAttempt, RECONNECT_DELAYS_MS.length - 1)];
        reconnectAttempt++;
        nextReconnectAt = System.currentTimeMillis() + delay;
        return delay;
    }

    private static void handleWelcome(int connectionGeneration, JsonObject packet) {
        Welcome welcome = new Welcome(
                string(packet, "session_id"),
                string(packet, "uuid"),
                string(packet, "username"),
                string(packet, "rank"),
                string(packet, "rank_prefix"),
                string(packet, "channel"),
                string(packet, "motd"),
                string(packet, "server_time")
        );

        synchronized (LOCK) {
            if (connectionGeneration != generation) {
                return;
            }

            authenticated = true;
            connecting = false;
            reconnectAttempt = 0;
            nextReconnectAt = 0L;
            nextSendAt = 0L;
            connectionDeadlineAt = 0L;
            failureLogged = false;
        }

        LOGGER.info("IRC connected as {} ({})", welcome.username(), welcome.rank());
        dispatch(listener -> listener.onWelcome(welcome));
    }

    private static void handleClosed(int connectionGeneration, int statusCode, String reason) {
        boolean reconnecting = false;
        long delay = 0L;

        synchronized (LOCK) {
            if (connectionGeneration != generation) {
                return;
            }

            generation++;
            socket = null;
            connecting = false;
            authenticated = false;

            if (enabled && !reconnectBlocked) {
                if (statusCode == 4001) {
                    reconnectBlocked = true;
                    connectionDeadlineAt = 0L;
                    pendingMessages.clear();
                } else {
                    if (connectionDeadlineAt == 0L) {
                        connectionDeadlineAt = System.currentTimeMillis() + CONNECT_TIMEOUT_MS;
                    }
                    delay = scheduleReconnectLocked();
                    reconnecting = true;
                }
            } else {
                connectionDeadlineAt = 0L;
                pendingDisableAt = 0L;
                pendingMessages.clear();
            }
        }

        String safeReason = reason == null ? "" : reason;
        boolean retrying = reconnecting;
        long retryDelay = delay;
        LOGGER.info("IRC connection closed: {} {}", statusCode, safeReason);
        dispatch(listener -> listener.onDisconnected(statusCode, safeReason, retrying, retryDelay));
    }

    private static void handleFailure(int connectionGeneration, Throwable error) {
        boolean reconnecting = false;
        long delay = 0L;

        synchronized (LOCK) {
            if (connectionGeneration != generation) {
                return;
            }

            generation++;
            WebSocket current = socket;
            socket = null;
            connecting = false;
            authenticated = false;

            if (enabled && !reconnectBlocked) {
                if (connectionDeadlineAt == 0L) {
                    connectionDeadlineAt = System.currentTimeMillis() + CONNECT_TIMEOUT_MS;
                }
                delay = scheduleReconnectLocked();
                reconnecting = true;
            } else {
                connectionDeadlineAt = 0L;
                pendingDisableAt = 0L;
                pendingMessages.clear();
            }

            if (current != null) {
                current.cancel();
            }
        }

        logConnectionFailure("IRC connection failed", error);
        boolean retrying = reconnecting;
        long retryDelay = delay;
        dispatch(listener -> listener.onConnectFailed(
                error.getClass().getSimpleName(), retrying, retryDelay));
    }

    private static void sendHello(WebSocket webSocket, int connectionGeneration) {
        Minecraft minecraft = Minecraft.getInstance();
        User user = minecraft == null ? null : minecraft.getUser();
        if (user == null) {
            handleFailure(connectionGeneration, new IOException("Minecraft user is unavailable"));
            return;
        }

        JsonObject hello = new JsonObject();
        hello.addProperty("type", "hello");
        hello.addProperty("uuid", user.getProfileId().toString());
        hello.addProperty("username", user.getName());
        hello.addProperty("client_version", JuiceAddons.MOD_VERSION);

        if (!webSocket.send(hello.toString())) {
            handleFailure(connectionGeneration, new IOException("Failed to send hello"));
        }
    }

    @Nullable
    private static JsonObject parsePacket(String text) {
        try {
            JsonElement element = JsonParser.parseString(text);
            return element.isJsonObject() ? element.getAsJsonObject() : null;
        } catch (RuntimeException exception) {
            LOGGER.warn("Received invalid IRC packet: {}", text);
            return null;
        }
    }

    @Nullable
    private static String string(JsonObject packet, String name) {
        JsonElement element = packet.get(name);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
            return null;
        }
        return element.getAsString();
    }

    private static void logConnectionFailure(String message, Throwable error) {
        String reason = error.getClass().getSimpleName();
        if (!failureLogged) {
            failureLogged = true;
            LOGGER.warn("{} ({})", message, reason);
        } else {
            LOGGER.debug("{} ({})", message, reason);
        }
    }

    private static void dispatch(Consumer<Listener> action) {
        Listener current = listener;
        if (current == null) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            accept(current, action);
            return;
        }

        minecraft.execute(() -> {
            Listener latest = listener;
            if (latest != null) {
                accept(latest, action);
            }
        });
    }

    private static void accept(Listener listener, Consumer<Listener> action) {
        try {
            action.accept(listener);
        } catch (RuntimeException exception) {
            LOGGER.warn("IRC listener threw while handling a packet", exception);
        }
    }

    private static final class SocketListener extends WebSocketListener {
        private final int connectionGeneration;

        private SocketListener(int connectionGeneration) {
            this.connectionGeneration = connectionGeneration;
        }

        @Override
        public void onOpen(WebSocket webSocket, okhttp3.Response response) {
            synchronized (LOCK) {
                if (this.connectionGeneration != generation) {
                    webSocket.close(1000, "Stale connection");
                    return;
                }
            }

            sendHello(webSocket, this.connectionGeneration);
        }

        @Override
        public void onMessage(WebSocket webSocket, String text) {
            JsonObject packet = parsePacket(text);
            if (packet == null) {
                return;
            }

            String type = string(packet, "type");
            if (type == null || !isCurrent(this.connectionGeneration)) {
                return;
            }

            switch (type) {
                case "welcome" -> handleWelcome(this.connectionGeneration, packet);
                case "chat" -> {
                    if (!isCurrent(this.connectionGeneration)) {
                        return;
                    }
                    ChatMessage message = new ChatMessage(
                            string(packet, "message_id"),
                            string(packet, "uuid"),
                            string(packet, "username"),
                            string(packet, "rank"),
                            string(packet, "rank_prefix"),
                            string(packet, "channel"),
                            string(packet, "message"),
                            string(packet, "timestamp")
                    );
                    dispatch(listener -> listener.onChat(message));
                }
                case "user_joined" -> {
                    if (!isCurrent(this.connectionGeneration)) {
                        return;
                    }
                    UserEvent event = userEvent(packet);
                    dispatch(listener -> listener.onUserJoined(event));
                }
                case "user_left" -> {
                    if (!isCurrent(this.connectionGeneration)) {
                        return;
                    }
                    UserEvent event = userEvent(packet);
                    dispatch(listener -> listener.onUserLeft(event));
                }
                case "error" -> {
                    String code = string(packet, "code");
                    String message = string(packet, "message");
                    dispatch(listener -> listener.onError(
                            code == null ? "UNKNOWN" : code,
                            message == null ? "" : message));
                }
                case "ack" -> LOGGER.debug("IRC message acked: {}", string(packet, "message_id"));
                case "pong" -> LOGGER.debug("IRC pong: {}", string(packet, "id"));
                default -> LOGGER.debug("Ignoring unknown IRC packet type: {}", type);
            }
        }

        @Override
        public void onClosing(WebSocket webSocket, int code, String reason) {
            if (isCurrent(this.connectionGeneration)) {
                webSocket.close(1000, null);
            }
        }

        @Override
        public void onClosed(WebSocket webSocket, int code, String reason) {
            handleClosed(this.connectionGeneration, code, reason);
        }

        @Override
        public void onFailure(WebSocket webSocket, Throwable throwable, okhttp3.Response response) {
            handleFailure(this.connectionGeneration, throwable);
        }

        private static UserEvent userEvent(JsonObject packet) {
            return new UserEvent(
                    string(packet, "uuid"),
                    string(packet, "username"),
                    string(packet, "rank"),
                    string(packet, "rank_prefix"),
                    string(packet, "channel"),
                    string(packet, "timestamp")
            );
        }
    }

    private static boolean isCurrent(int connectionGeneration) {
        synchronized (LOCK) {
            return connectionGeneration == generation;
        }
    }
}
