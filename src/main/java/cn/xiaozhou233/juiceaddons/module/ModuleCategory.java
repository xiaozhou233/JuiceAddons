package cn.xiaozhou233.juiceaddons.module;

public enum ModuleCategory {
    HUNTING("Hunting"),
    FISHING("Fishing"),
    HUD("HUD");

    private final String displayName;

    ModuleCategory(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return this.displayName;
    }
}
