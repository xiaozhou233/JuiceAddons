package cn.xiaozhou233.juiceaddons.account;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.yggdrasil.ProfileResult;
import cn.xiaozhou233.juiceaddons.util.Lang;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.lenni0451.commons.httpclient.HttpClient;
import net.minecraft.client.Minecraft;
import net.raphimc.minecraftauth.MinecraftAuth;
import net.raphimc.minecraftauth.java.JavaAuthManager;
import net.raphimc.minecraftauth.java.exception.MinecraftProfileNotFoundException;
import net.raphimc.minecraftauth.java.model.MinecraftProfile;
import net.raphimc.minecraftauth.java.model.MinecraftToken;
import net.raphimc.minecraftauth.msa.data.MsaConstants;
import net.raphimc.minecraftauth.msa.exception.MsaRequestException;
import net.raphimc.minecraftauth.msa.model.MsaApplicationConfig;
import net.raphimc.minecraftauth.msa.model.MsaDeviceCode;
import net.raphimc.minecraftauth.msa.model.MsaToken;
import net.raphimc.minecraftauth.msa.service.impl.DeviceCodeMsaAuthService;
import net.raphimc.minecraftauth.util.http.exception.ApiHttpRequestException;
import net.raphimc.minecraftauth.xbl.model.XblUserProfile;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Microsoft device-code login and token refresh for {@link Account.Type#ONLINE}.
 */
@Environment(EnvType.CLIENT)
public final class MicrosoftAuthService {
    private static final String USER_AGENT = "JuiceAddons/1.0.1";

    private static final HttpClient HTTP_CLIENT = MinecraftAuth.createHttpClient(USER_AGENT);
    private static final MsaApplicationConfig APPLICATION_CONFIG =
            new MsaApplicationConfig(MsaConstants.JAVA_TITLE_ID, MsaConstants.SCOPE_TITLE_AUTH);

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "JuiceAddons-MicrosoftAuth");
        thread.setDaemon(true);
        return thread;
    });

    private MicrosoftAuthService() {
    }

    public record PreparedAccount(
            MinecraftProfile profile,
            MinecraftToken token,
            ProfileResult profileResult,
            String xuid,
            JsonObject authData
    ) {
    }

    /**
     * Starts the device-code flow. The callback is invoked from the login thread,
     * so callers that touch UI state must switch to the client thread themselves.
     */
    public static LoginSession login(Consumer<MsaDeviceCode> onDeviceCode) {
        LoginSession session = new LoginSession(onDeviceCode);
        session.start();
        return session;
    }

    /**
     * Refreshes the stored token chain and returns everything needed to apply the
     * account to the running client. Runs off the render thread.
     */
    public static CompletableFuture<PreparedAccount> prepare(Account account) {
        return CompletableFuture.supplyAsync(() -> {
            if (account == null || account.authData == null) {
                throw new IllegalStateException(Lang.tr("msauth.missing_data",
                        "Account is missing Microsoft login data. Please log in again."));
            }

            try {
                JavaAuthManager authManager = JavaAuthManager.fromJson(HTTP_CLIENT, account.authData);
                final String profileId = account.profileId().toString();
                authManager.getChangeListeners().add(
                        () -> AccountManager.updateAuthData(profileId, JavaAuthManager.toJson(authManager)));

                MinecraftToken token = authManager.getMinecraftToken().getUpToDate();
                MinecraftProfile profile = authManager.getMinecraftProfile().getUpToDate();
                ProfileResult profileResult = fetchProfileResult(profile);

                return new PreparedAccount(
                        profile,
                        token,
                        profileResult,
                        cachedXuid(authManager),
                        JavaAuthManager.toJson(authManager)
                );
            } catch (Exception exception) {
                throw new CompletionException(exception);
            }
        }, EXECUTOR);
    }

    /** Turns an exception from the login/refresh flow into a short localized message. */
    public static String describe(Throwable throwable) {
        Throwable cause = unwrap(throwable);

        if (cause instanceof MinecraftProfileNotFoundException) {
            return Lang.tr("msauth.no_java_profile",
                    "This Microsoft account has no Minecraft Java profile.");
        }
        if (cause instanceof TimeoutException) {
            return Lang.tr("msauth.timeout", "Login timed out. Please retry.");
        }
        if (cause instanceof MsaRequestException msa) {
            String error = msa.getError();
            if ("authorization_declined".equals(error)) {
                return Lang.tr("msauth.cancelled", "Login was cancelled.");
            }
            if ("expired_token".equals(error) || "bad_verification_code".equals(error)) {
                return Lang.tr("msauth.code_expired", "The login code expired. Please retry.");
            }
            return hasText(msa.getErrorMessage())
                    ? msa.getErrorMessage()
                    : Lang.tr("msauth.failed", "Microsoft login failed: {}",
                    hasText(error) ? error : Lang.tr("msauth.unknown", "Unknown error"));
        }
        if (cause instanceof ApiHttpRequestException api) {
            return hasText(api.getErrorMessage())
                    ? api.getErrorMessage()
                    : Lang.tr("msauth.request_failed", "Login service request failed: {}", api.getError());
        }
        if (cause instanceof IOException) {
            return Lang.tr("msauth.network_failed", "Network request failed: {}", safeMessage(cause));
        }
        return safeMessage(cause);
    }

    private static ProfileResult fetchProfileResult(MinecraftProfile profile) {
        GameProfile fallback = new GameProfile(profile.getId(), profile.getName());

        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null) {
                ProfileResult result = minecraft.services().sessionService()
                        .fetchProfile(profile.getId(), true);
                if (result != null) {
                    return result;
                }
            }
        } catch (Throwable ignored) {
            // The bare profile still lets the session work; skin data is optional.
        }

        return new ProfileResult(fallback);
    }

    private static String cachedXuid(JavaAuthManager authManager) {
        XblUserProfile profile = authManager.getXboxUserProfile().getCached();
        return profile == null ? "" : profile.getId();
    }

    private static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current instanceof ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static String safeMessage(Throwable throwable) {
        String message = throwable.getMessage();
        return hasText(message) ? message : throwable.getClass().getSimpleName();
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    public static final class LoginSession {
        private final CompletableFuture<Account> future = new CompletableFuture<>();
        private final DeviceCodeMsaAuthService authService;
        private final Thread thread;

        private LoginSession(Consumer<MsaDeviceCode> onDeviceCode) {
            this.authService = new DeviceCodeMsaAuthService(HTTP_CLIENT, APPLICATION_CONFIG, onDeviceCode);
            this.thread = new Thread(this::run, "JuiceAddons-MicrosoftLogin");
            this.thread.setDaemon(true);
        }

        public CompletableFuture<Account> future() {
            return this.future;
        }

        public void cancel() {
            this.thread.interrupt();
        }

        private void start() {
            this.thread.start();
        }

        private void run() {
            try {
                MsaToken msaToken = this.authService.acquireToken();
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException("Login cancelled");
                }

                JavaAuthManager authManager = JavaAuthManager.create(HTTP_CLIENT).login(msaToken);
                MinecraftToken token = authManager.getMinecraftToken().getUpToDate();
                MinecraftProfile profile = authManager.getMinecraftProfile().getUpToDate();

                Account account = new Account(
                        Account.Type.ONLINE,
                        profile.getName(),
                        profile.getId().toString(),
                        token.getToken()
                );
                account.xuid = cachedXuid(authManager);
                final String profileId = account.profileId().toString();
                authManager.getChangeListeners().add(
                        () -> AccountManager.updateAuthData(profileId, JavaAuthManager.toJson(authManager)));
                account.authData = JavaAuthManager.toJson(authManager);

                this.future.complete(account);
            } catch (Throwable throwable) {
                if (Thread.currentThread().isInterrupted()) {
                    this.future.cancel(false);
                } else {
                    this.future.completeExceptionally(throwable);
                }
            }
        }
    }
}
