package cn.xiaozhou233.juiceaddons.account;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.mixin.MinecraftAccessor;
import cn.xiaozhou233.juiceaddons.util.Lang;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.authlib.EnvironmentParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.yggdrasil.ProfileResult;
import com.mojang.authlib.yggdrasil.YggdrasilEnvironment;
import com.mojang.authlib.yggdrasil.YggdrasilUserApiService;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.net.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Loads, saves and applies the accounts shown by the account switcher.
 * <p>
 * The account list lives in {@code ~/.juiceaddons/accounts.json}. Applying an account
 * replaces the session fields of {@link Minecraft}: the user, the resolved game profile
 * and the profile key manager that would otherwise still belong to the previous account.
 */
@Environment(EnvType.CLIENT)
public final class AccountManager {
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private static final Path DIRECTORY = Paths.get(System.getProperty("user.home", "."), ".juiceaddons");
    private static final Path FILE = DIRECTORY.resolve("accounts.json");

    private static Store store;

    private AccountManager() {
    }

    public static void init() {
        load();
    }

    public static List<Account> accounts() {
        loadIfNeeded();
        return store.accounts;
    }

    public static Account lastUsed() {
        loadIfNeeded();
        if (!hasText(store.lastUsed)) {
            return null;
        }

        for (Account account : store.accounts) {
            if (account.profileId().toString().equalsIgnoreCase(store.lastUsed)) {
                return account;
            }
        }
        return null;
    }

    public static synchronized void add(Account account) {
        loadIfNeeded();
        account.normalize();
        store.accounts.add(account);
        save();
    }

    /**
     * Adds the account, or replaces the stored entry with the same profile UUID.
     * Returns the account that ended up in the list.
     */
    public static synchronized Account addOrUpdate(Account account) {
        loadIfNeeded();
        account.normalize();

        for (int index = 0; index < store.accounts.size(); index++) {
            Account existing = store.accounts.get(index);
            if (!existing.profileId().equals(account.profileId())) {
                continue;
            }

            if (hasText(store.lastUsed)
                    && store.lastUsed.equalsIgnoreCase(existing.profileId().toString())) {
                store.lastUsed = account.profileId().toString();
            }
            store.accounts.set(index, account);
            save();
            return account;
        }

        store.accounts.add(account);
        save();
        return account;
    }

    /** Called from the auth manager change listener when a token is refreshed. */
    public static synchronized void updateAuthData(String profileId, JsonObject authData) {
        loadIfNeeded();
        if (!hasText(profileId) || authData == null) {
            return;
        }

        for (Account account : store.accounts) {
            if (account.profileId().toString().equalsIgnoreCase(profileId)) {
                account.authData = authData;
                save();
                return;
            }
        }
    }

    public static synchronized void update(int index, Account account) {
        loadIfNeeded();
        if (index < 0 || index >= store.accounts.size()) {
            return;
        }

        account.normalize();
        Account previous = store.accounts.get(index);
        if (hasText(store.lastUsed) && store.lastUsed.equalsIgnoreCase(previous.profileId().toString())) {
            store.lastUsed = account.profileId().toString();
        }
        store.accounts.set(index, account);
        save();
    }

    public static synchronized void remove(int index) {
        loadIfNeeded();
        if (index < 0 || index >= store.accounts.size()) {
            return;
        }

        Account removed = store.accounts.remove(index);
        if (hasText(store.lastUsed) && store.lastUsed.equalsIgnoreCase(removed.profileId().toString())) {
            store.lastUsed = "";
        }
        save();
    }

    /**
     * Applies an offline/manual account to the running client and remembers it as
     * the last used entry. A reconnect is required for the server to see it.
     */
    public static synchronized boolean use(Account account) {
        loadIfNeeded();
        if (account == null || !account.isUsable() || account.type == Account.Type.ONLINE) {
            return false;
        }

        if (!apply(account, null)) {
            return false;
        }

        store.lastUsed = account.profileId().toString();
        save();
        notify(Lang.tr("accounts.notify_title", "Account Switch"),
                Lang.tr("accounts.notify_switched", "Switched to {}. Rejoin the server to apply.", account.name));
        return true;
    }

    /**
     * Switches to any account. Microsoft accounts refresh their token chain off the
     * render thread before the session fields are replaced on the client thread.
     */
    public static CompletableFuture<Boolean> useAsync(Account account) {
        loadIfNeeded();
        if (account == null || !account.isUsable()) {
            return CompletableFuture.completedFuture(false);
        }
        if (account.type != Account.Type.ONLINE) {
            return CompletableFuture.completedFuture(use(account));
        }

        return MicrosoftAuthService.prepare(account).thenCompose(prepared -> {
            CompletableFuture<Boolean> result = new CompletableFuture<>();
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null) {
                result.complete(false);
                return result;
            }

            minecraft.execute(() -> {
                try {
                    account.name = prepared.profile().getName();
                    account.uuid = prepared.profile().getId().toString();
                    account.accessToken = prepared.token().getToken();
                    account.xuid = prepared.xuid();
                    account.authData = prepared.authData();

                    if (!apply(account, prepared.profileResult())) {
                        result.complete(false);
                        return;
                    }

                    synchronized (AccountManager.class) {
                        store.lastUsed = account.profileId().toString();
                        save();
                    }
                    notify(Lang.tr("accounts.notify_title", "Account Switch"),
                Lang.tr("accounts.notify_switched", "Switched to {}. Rejoin the server to apply.", account.name));
                    result.complete(true);
                } catch (Throwable throwable) {
                    result.completeExceptionally(throwable);
                }
            });
            return result;
        });
    }

    public static boolean isCurrent(Account account) {
        if (account == null) {
            return false;
        }

        Minecraft minecraft = Minecraft.getInstance();
        User user = minecraft == null ? null : minecraft.getUser();
        return user != null && account.profileId().equals(user.getProfileId());
    }

    public static void notify(String title, String message) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.gui == null) {
            return;
        }

        SystemToast.add(
                minecraft.gui.toastManager(),
                new SystemToast.SystemToastId(5000L),
                Component.literal(title),
                Component.literal(message)
        );
    }

    private static boolean apply(Account account, ProfileResult onlineProfile) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return false;
        }

        User user = account.toUser();
        User current = minecraft.getUser();
        if (account.type != Account.Type.ONLINE
                && current != null
                && current.getProfileId().equals(user.getProfileId())
                && current.getName().equals(user.getName())
                && Objects.equals(current.getAccessToken(), user.getAccessToken())) {
            return true;
        }

        MinecraftAccessor accessor = (MinecraftAccessor) minecraft;
        accessor.juiceaddons$setUser(user);
        ProfileResult profileResult = onlineProfile != null
                ? onlineProfile
                : new ProfileResult(new GameProfile(user.getProfileId(), user.getName()));
        accessor.juiceaddons$setProfileFuture(CompletableFuture.completedFuture(profileResult));

        if (account.type == Account.Type.ONLINE) {
            Proxy proxy = accessor.juiceaddons$getProxy();
            com.mojang.authlib.Environment environment = EnvironmentParser.getEnvironmentFromProperties()
                    .orElse(YggdrasilEnvironment.PROD.getEnvironment());
            UserApiService userApiService = new YggdrasilUserApiService(
                    user.getAccessToken(), proxy, environment);

            accessor.juiceaddons$setUserApiService(userApiService);
            accessor.juiceaddons$setUserPropertiesFuture(CompletableFuture.supplyAsync(() -> {
                try {
                    return userApiService.fetchProperties();
                } catch (Exception exception) {
                    JuiceAddons.LOGGER.warn("Failed to fetch user properties for {}",
                            user.getName(), exception);
                    return UserApiService.OFFLINE_PROPERTIES;
                }
            }, Util.backgroundExecutor()));
            accessor.juiceaddons$setProfileKeyPairManager(
                    ProfileKeyPairManager.create(userApiService, user, minecraft.gameDirectory.toPath()));
        } else {
            // Offline/manual accounts have no refreshable real services. Falling back to
            // the offline service avoids sending the previous account's token with the
            // new profile; chat signing stays disabled for these accounts.
            accessor.juiceaddons$setUserApiService(UserApiService.OFFLINE);
            accessor.juiceaddons$setUserPropertiesFuture(
                    CompletableFuture.completedFuture(UserApiService.OFFLINE_PROPERTIES));
            accessor.juiceaddons$setProfileKeyPairManager(ProfileKeyPairManager.EMPTY_KEY_MANAGER);
        }

        JuiceAddons.LOGGER.info("Applied account {} (profile {})",
                minecraft.getUser().getName(), minecraft.getGameProfile().name());
        return true;
    }

    private static void loadIfNeeded() {
        if (store == null) {
            load();
        }
    }

    private static void load() {
        Store loaded = null;

        if (Files.exists(FILE)) {
            try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                loaded = GSON.fromJson(reader, Store.class);
            } catch (Exception exception) {
                JuiceAddons.LOGGER.error("Failed to read {}, using an empty account list", FILE, exception);
            }
        }

        store = loaded == null ? new Store() : loaded;
        store.normalize();
    }

    public static synchronized void save() {
        loadIfNeeded();

        try {
            Files.createDirectories(DIRECTORY);
            Path temp = FILE.resolveSibling(FILE.getFileName() + ".tmp");

            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                GSON.toJson(store, writer);
            }

            try {
                Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException | FileAlreadyExistsException ignored) {
                Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception exception) {
            JuiceAddons.LOGGER.error("Failed to save {}", FILE, exception);
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static final class Store {
        public String lastUsed = "";
        public List<Account> accounts = new ArrayList<>();

        private void normalize() {
            if (this.lastUsed == null) {
                this.lastUsed = "";
            }
            if (this.accounts == null) {
                this.accounts = new ArrayList<>();
            }

            this.accounts.removeIf(account -> account == null || !hasText(account.name));
            for (Account account : this.accounts) {
                account.normalize();
            }
        }
    }
}
