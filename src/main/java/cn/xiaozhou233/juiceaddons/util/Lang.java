package cn.xiaozhou233.juiceaddons.util;

import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Translation lookup backed by {@code assets/juiceaddons/lang/*.json}.
 * <p>
 * Minecraft's {@code Component.translatable} always follows the global game
 * language, which cannot be controlled by the ClickGUI's own language button.
 * Loading the mod's lang files ourselves keeps translations data-driven while
 * allowing an independent in-GUI toggle.
 */
@Environment(EnvType.CLIENT)
public final class Lang {
    private static final Logger LOGGER = LoggerFactory.getLogger("juiceaddons/lang");
    private static final Gson GSON = new Gson();
    private static final Type MAP_TYPE = new TypeToken<Map<String, String>>() {
    }.getType();

    private static final Map<String, String> EN_US = load("en_us");
    private static final Map<String, String> ZH_CN = load("zh_cn");

    private Lang() {
    }

    private static Map<String, String> load(String code) {
        String path = "/assets/juiceaddons/lang/" + code + ".json";

        try (InputStream stream = Lang.class.getResourceAsStream(path)) {
            if (stream == null) {
                LOGGER.warn("Missing translation file {}", path);
                return Map.of();
            }

            try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                Map<String, String> loaded = GSON.fromJson(reader, MAP_TYPE);
                if (loaded == null || loaded.isEmpty()) {
                    return Map.of();
                }
                return Collections.unmodifiableMap(new HashMap<>(loaded));
            }
        } catch (Exception exception) {
            LOGGER.error("Failed to read {}", path, exception);
            return Map.of();
        }
    }

    // ------------------------------------------------------------------
    // Current language
    // ------------------------------------------------------------------

    /** Resolves the configured language, defaulting to English. */
    public static Language current() {
        Language explicit = Language.fromCode(JuiceConfig.get().gui.language);
        return explicit == null ? Language.EN_US : explicit;
    }

    public static boolean isChinese() {
        return current() == Language.ZH_CN;
    }

    public static void set(Language language) {
        JuiceConfig.get().gui.language = language == null ? null : language.code();
        JuiceConfig.save();
    }

    /** Clears the override so the mod falls back to its default language (English). */
    public static void reset() {
        JuiceConfig.get().gui.language = null;
        JuiceConfig.save();
    }

    public static void toggle() {
        set(current() == Language.ZH_CN ? Language.EN_US : Language.ZH_CN);
    }

    /** Label shown on the ClickGUI language button. */
    public static String buttonLabel() {
        return current() == Language.ZH_CN ? "中文" : "EN";
    }

    // ------------------------------------------------------------------
    // Generic lookup
    // ------------------------------------------------------------------

    public static String tr(String key) {
        return tr(key, key);
    }

    public static String tr(String key, String fallback) {
        boolean chinese = isChinese();
        String value = (chinese ? ZH_CN : EN_US).get(key);
        if (value == null && chinese) {
            value = EN_US.get(key);
        }
        return value == null ? fallback : value;
    }

    /** Replaces {@code {}} placeholders one by one, avoiding {@link String#format} escapes. */
    public static String tr(String key, String fallback, Object... args) {
        String pattern = tr(key, fallback);
        if (args == null || args.length == 0) {
            return pattern;
        }

        String result = pattern;
        for (Object arg : args) {
            int index = result.indexOf("{}");
            if (index < 0) {
                break;
            }
            result = result.substring(0, index) + arg + result.substring(index + 2);
        }
        return result;
    }

    public static String moduleName(String moduleId, String english) {
        return tr("module." + slug(moduleId) + ".name", english);
    }

    public static String moduleDescription(String moduleId, String english) {
        return tr("module." + slug(moduleId) + ".desc", english);
    }

    public static String settingName(String owner, String settingId, String english) {
        return tr("setting." + slug(owner) + "." + settingId + ".name", english);
    }

    public static String settingDescription(String owner, String settingId, String english) {
        return tr("setting." + slug(owner) + "." + settingId + ".desc", english);
    }

    public static String group(String english) {
        return tr("group." + slug(english), english);
    }

    public static String enumName(Enum<?> value, String english) {
        if (value == null) {
            return english;
        }
        return tr("enum." + value.getDeclaringClass().getSimpleName() + "." + value.name(), english);
    }

    public static String category(String english) {
        return tr("category." + slug(english), english);
    }

    /** Stable translation-key fragment: {@code "Auto Fish"} becomes {@code "auto_fish"}. */
    public static String slug(String value) {
        if (value == null) {
            return "";
        }

        String lower = value.trim().toLowerCase(Locale.ROOT);
        StringBuilder builder = new StringBuilder(lower.length());
        boolean lastUnderscore = false;
        for (int index = 0; index < lower.length(); index++) {
            char character = lower.charAt(index);
            if ((character >= 'a' && character <= 'z') || (character >= '0' && character <= '9')) {
                builder.append(character);
                lastUnderscore = false;
            } else if (!lastUnderscore && builder.length() > 0) {
                builder.append('_');
                lastUnderscore = true;
            }
        }

        int length = builder.length();
        while (length > 0 && builder.charAt(length - 1) == '_') {
            length--;
        }
        return builder.substring(0, length);
    }
}
