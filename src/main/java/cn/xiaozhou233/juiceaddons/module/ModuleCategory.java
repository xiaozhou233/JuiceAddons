package cn.xiaozhou233.juiceaddons.module;

import cn.xiaozhou233.juiceaddons.util.Lang;

import java.util.Locale;

public enum ModuleCategory {
    SKYBLOCK("SkyBlock"),
    MACRO("Macro"),
    RENDER("Render"),
    MISC("Misc"),
    DEBUG("Debug");

    private final String displayName;

    ModuleCategory(String displayName) {
        this.displayName = displayName;
    }

    /** Stable English name, also used as the config key. */
    public String getEnglishName() {
        return this.displayName;
    }

    public String getDisplayName() {
        return Lang.category(this.displayName);
    }

    /** True when the query matches either the English or the localized name. */
    public boolean matchesSearch(String query) {
        String filter = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (filter.isEmpty()) {
            return true;
        }
        return this.displayName.toLowerCase(Locale.ROOT).contains(filter)
                || getDisplayName().toLowerCase(Locale.ROOT).contains(filter);
    }
}
