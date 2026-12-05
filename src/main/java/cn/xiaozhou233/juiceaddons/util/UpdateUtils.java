package cn.xiaozhou233.juiceaddons.util;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.network.HttpClient;
import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.Response;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

public final class UpdateUtils {
    public static final Logger LOGGER = LoggerFactory.getLogger(JuiceAddons.MOD_ID + "/update");

    private static final String BASE_URL = "https://ja.api.xiaozhou233.cn";
    private static final long NOTIFY_DELAY_MS = 3000L;
    private static final Gson GSON = new Gson();
    private static final AtomicBoolean CHECKING = new AtomicBoolean(false);
    private static final AtomicBoolean TICK_REGISTERED = new AtomicBoolean(false);

    @Nullable
    private static volatile UpdateResponse latestUpdate;
    private static volatile boolean notificationPending;
    private static boolean notified;
    private static long joinedWorldAtMs = -1L;

    private UpdateUtils() {
    }

    /**
     * Checks the update server. If a newer build is available, the notification is shown
     * a few seconds after the player enters a world.
     * The request is asynchronous and safe to call multiple times; concurrent checks are ignored.
     */
    public static void checkUpdate() {
        registerTickListener();

        if (!CHECKING.compareAndSet(false, true)) {
            LOGGER.debug("An update check is already running");
            return;
        }

        HttpClient.getAsync(BASE_URL + "/", new Callback() {
            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (response) {
                    if (!response.isSuccessful()) {
                        LOGGER.warn("Update server health check failed: HTTP {}", response.code());
                        finishCheck();
                        return;
                    }

                    UpdateInfo info = parse(response, UpdateInfo.class);
                    if (info == null || info.code() != 200 || !"ok".equals(info.status())) {
                        LOGGER.warn("Update server returned an unexpected health response");
                        finishCheck();
                        return;
                    }

                    LOGGER.debug("Update server online (version {}, uptime {}s)",
                            info.version(), info.uptime());
                    requestUpdate();
                } catch (Exception exception) {
                    LOGGER.warn("Failed to read update server health response", exception);
                    finishCheck();
                }
            }

            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException exception) {
                LOGGER.warn("Unable to reach update server at {}: {}", BASE_URL, exception.toString());
                finishCheck();
            }
        });
    }

    private static void requestUpdate() {
        String mcVersion = SharedConstants.getCurrentVersion().name();
        HttpUrl url = Objects.requireNonNull(HttpUrl.parse(BASE_URL + "/update"))
                .newBuilder()
                .addQueryParameter("version", JuiceAddons.MOD_VERSION)
                .addQueryParameter("mc_version", mcVersion)
                .build();

        HttpClient.getAsync(url.toString(), new Callback() {
            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                try (response) {
                    if (!response.isSuccessful()) {
                        ErrorResponse error = parse(response, ErrorResponse.class);
                        String message = error != null ? error.message() : "unknown error";
                        LOGGER.warn("Update check failed: HTTP {} ({})", response.code(), message);
                        return;
                    }

                    UpdateResponse update = parse(response, UpdateResponse.class);
                    if (update == null || update.code() != 200) {
                        LOGGER.warn("Update server returned an unexpected update response");
                        return;
                    }

                    latestUpdate = update;
                    LOGGER.info("Latest version is {} (client {})", update.latestVersion(), JuiceAddons.MOD_VERSION);

                    if (update.updateAvailable() && !notified) {
                        notificationPending = true;
                    }
                } catch (Exception exception) {
                    LOGGER.warn("Failed to read update response", exception);
                } finally {
                    finishCheck();
                }
            }

            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException exception) {
                LOGGER.warn("Unable to check for updates: {}", exception.toString());
                finishCheck();
            }
        });
    }

    @Nullable
    private static <T> T parse(Response response, Class<T> type) throws IOException {
        if (response.body() == null) {
            return null;
        }
        return GSON.fromJson(response.body().charStream(), type);
    }

    private static void registerTickListener() {
        if (TICK_REGISTERED.compareAndSet(false, true)) {
            ClientTickEvents.END_CLIENT_TICK.register(UpdateUtils::tick);
        }
    }

    /**
     * Shows the pending update notification a few seconds after the player enters a world.
     */
    private static void tick(Minecraft minecraft) {
        if (notified) {
            return;
        }

        if (minecraft.level == null || minecraft.player == null) {
            joinedWorldAtMs = -1L;
            return;
        }

        if (joinedWorldAtMs < 0L) {
            joinedWorldAtMs = System.currentTimeMillis();
        }

        if (!notificationPending) {
            return;
        }

        UpdateResponse update = latestUpdate;
        if (update == null || !update.updateAvailable()) {
            notificationPending = false;
            return;
        }

        if (System.currentTimeMillis() - joinedWorldAtMs < NOTIFY_DELAY_MS) {
            return;
        }

        notificationPending = false;
        notified = true;
        notifyUpdate(minecraft, update);
    }

    private static void notifyUpdate(Minecraft minecraft, UpdateResponse update) {
        if (minecraft.gui != null) {
            SystemToast.add(
                    minecraft.gui.toastManager(),
                    new SystemToast.SystemToastId(5000L),
                    Component.literal(Lang.tr("msg.update.title", "JuiceAddons Update")),
                    Component.literal(Lang.tr("msg.update.available", "Version {} is available",
                            update.latestVersion()))
            );
        }

        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }

        player.sendSystemMessage(Component.literal(
                Prefix.PREFIX + Lang.tr("msg.update.chat", "[Update] New version available: {}",
                        update.latestVersion())));

        String readme = update.versionReadme();
        if (readme != null && !readme.isBlank()) {
            for (String line : readme.split("\\R")) {
                if (!line.isBlank()) {
                    player.sendSystemMessage(Component.literal(Prefix.PREFIX + line));
                }
            }
        }
    }

    private static void finishCheck() {
        CHECKING.set(false);
    }

    @Nullable
    public static UpdateResponse getLatestUpdate() {
        return latestUpdate;
    }

    public static boolean isUpdateAvailable() {
        UpdateResponse update = latestUpdate;
        return update != null && update.updateAvailable();
    }

    public record UpdateInfo(
            int code,
            String version,
            String status,
            String timestamp,
            String uptime
    ) {
    }

    public record UpdateResponse(
            int code,
            @SerializedName("latest_version") String latestVersion,
            @SerializedName("version_readme") String versionReadme,
            @SerializedName("update_available") boolean updateAvailable
    ) {
    }

    public record ErrorResponse(int code, String message) {
    }
}
