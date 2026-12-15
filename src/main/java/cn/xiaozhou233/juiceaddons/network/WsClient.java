package cn.xiaozhou233.juiceaddons.network;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class WsClient {
  public static final Logger LOGGER = LoggerFactory.getLogger(JuiceAddons.MOD_ID + "/ws");
  private static final String URL = "wss://ja.api.xiaozhou233.cn/ws";
  private static final Object LOCK = new Object();
  private static final long[] RECONNECT_DELAYS_MS = {1000L, 2000L, 5000L, 10000L, 30000L};
  private static final OkHttpClient WS_CLIENT =
      HttpClient.getClient().newBuilder()
          .callTimeout(0, TimeUnit.MILLISECONDS)
          .pingInterval(20, TimeUnit.SECONDS)
          .build();

  private static boolean enabled;
  private static boolean connecting;
  private static boolean connected;
  private static boolean reconnectBlocked;
  private static int generation;
  private static int reconnectAttempt;
  private static long nextReconnectAt;
  @Nullable private static WebSocket socket;

  private WsClient() {}

  public static void start() {
    synchronized (LOCK) {
      if (enabled) {
        return;
      }

      enabled = true;
      reconnectBlocked = false;
      reconnectAttempt = 0;
      nextReconnectAt = 0L;
    }

    LOGGER.info("WS client started");
  }

  public static void tick() {
    synchronized (LOCK) {
      if (!enabled
          || reconnectBlocked
          || socket != null
          || connecting
          || System.currentTimeMillis() < nextReconnectAt) {
        return;
      }

      connectLocked();
    }
  }

  public static void shutdown() {
    synchronized (LOCK) {
      enabled = false;
      reconnectBlocked = true;
      closeLocked("Client shutting down");
    }

    LOGGER.info("WS client stopped");
  }

  public static boolean isConnected() {
    synchronized (LOCK) {
      return connected && socket != null;
    }
  }

  private static void connectLocked() {
    generation++;
    final int connectionGeneration = generation;
    connecting = true;

    LOGGER.info("WS connecting to {}", URL);
    Request request = new Request.Builder().url(URL).build();
    try {
      socket = WS_CLIENT.newWebSocket(request, new SocketListener(connectionGeneration));
    } catch (RuntimeException exception) {
      socket = null;
      connecting = false;
      long delay = scheduleReconnectLocked();
      LOGGER.warn("WS connection failed: {}", exception.toString());
      LOGGER.info("WS reconnecting in {} ms (attempt {})", delay, reconnectAttempt);
    }
  }

  private static void closeLocked(String reason) {
    generation++;
    WebSocket current = socket;
    socket = null;
    connecting = false;
    connected = false;

    if (current != null) {
      if (!current.close(1000, reason)) {
        current.cancel();
      }
    }
  }

  private static long scheduleReconnectLocked() {
    long delay = RECONNECT_DELAYS_MS[Math.min(reconnectAttempt, RECONNECT_DELAYS_MS.length - 1)];
    reconnectAttempt++;
    nextReconnectAt = System.currentTimeMillis() + delay;
    return delay;
  }

  private static void handleWelcome(int connectionGeneration, JsonObject packet) {
    synchronized (LOCK) {
      if (connectionGeneration != generation) {
        return;
      }

      connected = true;
      connecting = false;
      reconnectAttempt = 0;
      nextReconnectAt = 0L;
    }

    LOGGER.info("WS connected: session={}", string(packet, "session_id"));
  }

  private static void handleClosed(int connectionGeneration, int statusCode, String reason) {
    boolean reconnecting = false;
    long delay = 0L;
    int attempt = 0;
    String safeReason = reason == null ? "" : reason;

    synchronized (LOCK) {
      if (connectionGeneration != generation) {
        return;
      }

      generation++;
      socket = null;
      connecting = false;
      connected = false;

      if (enabled && !reconnectBlocked) {
        if (statusCode == 4001) {
          reconnectBlocked = true;
        } else {
          delay = scheduleReconnectLocked();
          attempt = reconnectAttempt;
          reconnecting = true;
        }
      }
    }

    LOGGER.warn("WS connection closed: {} {}", statusCode, safeReason);
    if (statusCode == 4001) {
      LOGGER.warn("WS session replaced by another connection; auto reconnect stopped");
    } else if (reconnecting) {
      LOGGER.info("WS reconnecting in {} ms (attempt {})", delay, attempt);
    }
  }

  private static void handleFailure(int connectionGeneration, Throwable error) {
    boolean reconnecting = false;
    long delay = 0L;
    int attempt = 0;

    synchronized (LOCK) {
      if (connectionGeneration != generation) {
        return;
      }

      generation++;
      WebSocket current = socket;
      socket = null;
      connecting = false;
      connected = false;

      if (enabled && !reconnectBlocked) {
        delay = scheduleReconnectLocked();
        attempt = reconnectAttempt;
        reconnecting = true;
      }

      if (current != null) {
        current.cancel();
      }
    }

    LOGGER.warn(
        "WS connection failed: {}", error == null ? "unknown" : error.toString());
    if (reconnecting) {
      LOGGER.info("WS reconnecting in {} ms (attempt {})", delay, attempt);
    }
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
      LOGGER.warn("Received invalid WS packet: {}", text);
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

  private static boolean isCurrent(int connectionGeneration) {
    synchronized (LOCK) {
      return connectionGeneration == generation;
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
      if (packet == null || !isCurrent(this.connectionGeneration)) {
        return;
      }

      String type = string(packet, "type");
      if (type == null) {
        return;
      }

      switch (type) {
        case "welcome" -> handleWelcome(this.connectionGeneration, packet);
        case "error" -> {
          String code = string(packet, "code");
          String message = string(packet, "message");
          LOGGER.warn("WS error [{}]: {}", code == null ? "UNKNOWN" : code, message == null ? "" : message);
        }
        default -> LOGGER.debug("Ignoring unknown WS packet type: {}", type);
      }
    }

    @Override
    public void onClosing(WebSocket webSocket, int code, String reason) {
      webSocket.close(1000, null);
    }

    @Override
    public void onClosed(WebSocket webSocket, int code, String reason) {
      handleClosed(this.connectionGeneration, code, reason);
    }

    @Override
    public void onFailure(WebSocket webSocket, Throwable throwable, okhttp3.Response response) {
      handleFailure(this.connectionGeneration, throwable);
    }
  }
}
