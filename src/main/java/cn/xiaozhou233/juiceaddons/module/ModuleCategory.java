package cn.xiaozhou233.juiceaddons.module;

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

    public String getDisplayName() {
        return this.displayName;
    }
}
