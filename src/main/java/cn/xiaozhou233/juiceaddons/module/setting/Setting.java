package cn.xiaozhou233.juiceaddons.module.setting;

import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.util.Lang;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.function.Consumer;

@Environment(EnvType.CLIENT)
public abstract class Setting<T> {
    private final String id;
    private final String name;
    private final String description;
    private final String group;
    private final T defaultValue;

    private T value;
    private String owner;
    private Consumer<T> listener;

    protected Setting(String id, String name, String description, String group, T defaultValue) {
        this.id = id;
        this.name = name;
        this.description = description == null ? "" : description;
        this.group = group == null ? "" : group;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
    }

    public String getId() {
        return this.id;
    }

    public String getName() {
        return this.name;
    }

    public String getDisplayName() {
        return Lang.settingName(this.owner, this.id, this.name);
    }

    public String getDescription() {
        return this.description;
    }

    public String getDisplayDescription() {
        return Lang.settingDescription(this.owner, this.id, this.description);
    }

    public String getGroup() {
        return this.group;
    }

    public String getDisplayGroup() {
        return Lang.group(this.group);
    }

    public T getDefault() {
        return this.defaultValue;
    }

    public T get() {
        return this.value;
    }

    /** Short human-readable current value, shown in the ClickGUI tooltip. */
    public String displayValue() {
        T current = this.get();
        return current == null ? "?" : String.valueOf(current);
    }

    public void set(T value) {
        if (value == null) {
            return;
        }

        this.value = this.normalize(value);
        this.persist();

        if (this.listener != null) {
            this.listener.accept(this.value);
        }
    }

    public void reset() {
        this.set(this.defaultValue);
    }

    public void applyStored(Object raw) {
        T parsed = this.parse(raw);
        if (parsed == null) {
            return;
        }

        this.value = this.normalize(parsed);
        this.persist();

        if (this.listener != null) {
            this.listener.accept(this.value);
        }
    }

    public Setting<T> onChange(Consumer<T> listener) {
        this.listener = listener;
        return this;
    }

    public void attach(String moduleName) {
        this.owner = moduleName;
    }

    protected T normalize(T value) {
        return value;
    }

    protected abstract T parse(Object raw);

    protected Object toConfigValue() {
        return this.value;
    }

    private void persist() {
        if (this.owner == null) {
            return;
        }

        JuiceConfig.get().modules.setSetting(this.owner, this.id, this.toConfigValue());
    }
}
