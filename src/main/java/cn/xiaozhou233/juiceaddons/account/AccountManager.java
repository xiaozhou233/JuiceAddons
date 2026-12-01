package cn.xiaozhou233.juiceaddons.account;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.mixin.MinecraftAccessor;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.yggdrasil.ProfileResult;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import net.minecraft.network.chat.Component;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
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

    public static void add(Account account) {
        loadIfNeeded();
        account.normalize();
        store.accounts.add(account);
        save();
    }

    public static void update(int index, Account account) {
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

    public static void remove(int index) {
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
     * Applies the account to the running client and remembers it as the account to
     * restore on the next launch. A reconnect is required for the server to see it.
     */
    public static boolean use(Account account) {
        loadIfNeeded();
        if (account == null || !account.isUsable()) {
            return false;
        }

        if (!apply(account)) {
            return false;
        }

        store.lastUsed = account.profileId().toString();
        save();
        notify("账号切换", "已切换到 " + account.name + "，重新进入服务器后生效");
        return true;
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

    private static boolean apply(Account account) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return false;
        }

        User user = account.toUser();
        User current = minecraft.getUser();
        if (current != null
                && current.getProfileId().equals(user.getProfileId())
                && current.getName().equals(user.getName())
                && Objects.equals(current.getAccessToken(), user.getAccessToken())) {
            return true;
        }

        MinecraftAccessor accessor = (MinecraftAccessor) minecraft;
        accessor.juiceaddons$setUser(user);
        accessor.juiceaddons$setProfileFuture(CompletableFuture.completedFuture(
                new ProfileResult(new GameProfile(user.getProfileId(), user.getName()))));
        // The vanilla services still belong to the launching account. Falling back to
        // the offline service avoids sending the previous account's token with the new
        // profile; chat signing is disabled until the next launch builds real services.
        accessor.juiceaddons$setUserApiService(UserApiService.OFFLINE);
        accessor.juiceaddons$setUserPropertiesFuture(
                CompletableFuture.completedFuture(UserApiService.OFFLINE_PROPERTIES));
        // The old key manager signs with the previous account's key. Reconnecting with
        // an empty manager keeps the session usable; chat signing resumes on restart.
        accessor.juiceaddons$setProfileKeyPairManager(ProfileKeyPairManager.EMPTY_KEY_MANAGER);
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

    public static void save() {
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
