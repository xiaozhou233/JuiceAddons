package cn.xiaozhou233.juiceaddons.account;

import cn.xiaozhou233.juiceaddons.util.Lang;
import com.google.gson.JsonObject;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.User;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/**
 * One stored account. The type decides which fields are meaningful:
 * <ul>
 *     <li>{@link Type#OFFLINE}: only the name, UUID is derived from it.</li>
 *     <li>{@link Type#ONLINE}: Microsoft login, backed by the serialized {@link #authData}.</li>
 *     <li>{@link Type#MANUAL_ONLINE}: name + UUID + access token entered by hand.</li>
 * </ul>
 */
@Environment(EnvType.CLIENT)
public final class Account {
    public enum Type {
        OFFLINE("Offline"),
        ONLINE("Microsoft"),
        MANUAL_ONLINE("Manual Online");

        private final String displayName;

        Type(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return switch (this) {
                case OFFLINE -> Lang.tr("accounts.type.offline", this.displayName);
                case ONLINE -> Lang.tr("accounts.type.online", this.displayName);
                case MANUAL_ONLINE -> Lang.tr("accounts.type.manual", this.displayName);
            };
        }
    }

    public Type type = Type.OFFLINE;
    public String name = "";
    public String uuid = "";
    public String accessToken = "";
    public String clientId = "";
    public String xuid = "";
    /** Serialized {@code JavaAuthManager}; only meaningful for {@link Type#ONLINE}. */
    public JsonObject authData;

    public Account() {
    }

    public Account(Type type, String name, String uuid, String accessToken) {
        this.type = type == null ? Type.OFFLINE : type;
        this.name = name == null ? "" : name;
        this.uuid = uuid == null ? "" : uuid;
        this.accessToken = accessToken == null ? "" : accessToken;
    }

    /** True when this account has enough data to be applied to the session. */
    public boolean isUsable() {
        return switch (this.type) {
            case OFFLINE -> true;
            case ONLINE -> this.hasOnlineAuth();
            case MANUAL_ONLINE -> hasText(this.accessToken);
        };
    }

    public boolean hasToken() {
        return hasText(this.accessToken);
    }

    public boolean hasOnlineAuth() {
        return this.authData != null && !this.authData.isEmpty();
    }

    public UUID profileId() {
        UUID parsed = tryParse(this.uuid);
        return parsed == null ? offlineUuid(this.name) : parsed;
    }

    public User toUser() {
        return new User(
                this.name,
                this.profileId(),
                this.accessToken == null ? "" : this.accessToken.trim(),
                optional(this.xuid),
                optional(this.clientId)
        );
    }

    public String shortUuid() {
        if (!hasText(this.uuid)) {
            return Lang.tr("accounts.offline_uuid", "Offline UUID");
        }

        String value = this.uuid.trim();
        return value.length() > 13 ? value.substring(0, 13) + "..." : value;
    }

    public void normalize() {
        if (this.type == null) {
            this.type = Type.OFFLINE;
        }
        if (this.name == null) {
            this.name = "";
        }
        if (this.uuid == null) {
            this.uuid = "";
        }
        if (!hasText(this.uuid)) {
            this.uuid = offlineUuidString(this.name);
        }
        if (this.accessToken == null) {
            this.accessToken = "";
        }
        if (this.clientId == null) {
            this.clientId = "";
        }
        if (this.xuid == null) {
            this.xuid = "";
        }
        if (this.authData != null && this.authData.isEmpty()) {
            this.authData = null;
        }
    }

    public static UUID offlineUuid(String name) {
        String value = name == null ? "" : name;
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + value).getBytes(StandardCharsets.UTF_8));
    }

    public static String offlineUuidString(String name) {
        return offlineUuid(name).toString();
    }

    /** Parses a UUID with or without dashes, returning {@code null} when invalid. */
    public static String normalizeUuid(String raw) {
        if (raw == null) {
            return null;
        }

        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }

        if (value.length() == 32) {
            value = value.substring(0, 8)
                    + "-" + value.substring(8, 12)
                    + "-" + value.substring(12, 16)
                    + "-" + value.substring(16, 20)
                    + "-" + value.substring(20);
        }

        UUID parsed = tryParse(value);
        return parsed == null ? null : parsed.toString();
    }

    private static UUID tryParse(String value) {
        if (!hasText(value)) {
            return null;
        }

        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static Optional<String> optional(String value) {
        return hasText(value) ? Optional.of(value.trim()) : Optional.empty();
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
