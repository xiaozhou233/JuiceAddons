package cn.xiaozhou233.juiceaddons.module;

/**
 * Module categories. New modules are grouped by this value.
 */
public enum Category {
    HUNTING("Hunting"),
    FISHING("Fishing"),
    HUD("HUD");

    private final String displayName;

    Category(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return this.displayName;
    }
}
