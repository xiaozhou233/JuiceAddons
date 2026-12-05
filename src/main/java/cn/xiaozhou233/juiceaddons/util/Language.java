package cn.xiaozhou233.juiceaddons.util;

import java.util.Locale;

/**
 * Languages the mod can display. {@link #code()} is what gets stored in the
 * config; {@code null} in the config means "follow the Minecraft language".
 */
public enum Language {
    ZH_CN("中文", "zh_cn"),
    EN_US("English", "en_us");

    private final String label;
    private final String code;

    Language(String label, String code) {
        this.label = label;
        this.code = code;
    }

    public String label() {
        return this.label;
    }

    public String code() {
        return this.code;
    }

    /** Parses a stored/Minecraft language code, or returns {@code null} when unknown. */
    public static Language fromCode(String code) {
        if (code == null) {
            return null;
        }

        String value = code.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            return null;
        }
        if (value.startsWith("zh")) {
            return ZH_CN;
        }
        if (value.startsWith("en")) {
            return EN_US;
        }
        return null;
    }
}
