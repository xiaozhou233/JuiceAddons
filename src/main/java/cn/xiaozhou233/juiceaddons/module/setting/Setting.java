package cn.xiaozhou233.juiceaddons.module.setting;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * One editable value owned by a {@link cn.xiaozhou233.juiceaddons.module.Module}.
 * <p>
 * Settings are thin wrappers around the plain fields in {@code config/}, so the
 * ClickGUI can render a widget without the module knowing anything about GUI
 * code. The {@code group} is an optional section header inside the module's
 * settings popup (for example "Throw" / "Catch").
 */
@Environment(EnvType.CLIENT)
public abstract class Setting<T> {
    private final String name;
    private final String description;
    private final String group;
    private final T defaultValue;

    protected Setting(String name, String description, String group, T defaultValue) {
        this.name = name;
        this.description = description == null ? "" : description;
        this.group = group == null ? "" : group;
        this.defaultValue = defaultValue;
    }

    public String getName() {
        return this.name;
    }

    public String getDescription() {
        return this.description;
    }

    /** Section header inside the popup; empty when the setting has no group. */
    public String getGroup() {
        return this.group;
    }

    public T getDefault() {
        return this.defaultValue;
    }

    public void reset() {
        this.set(this.defaultValue);
    }

    public abstract T get();

    public abstract void set(T value);
}
