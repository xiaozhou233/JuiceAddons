package cn.xiaozhou233.juiceaddons.module.setting;

import cn.xiaozhou233.juiceaddons.util.Lang;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public final class EnumSetting<E extends Enum<E>> extends Setting<E> {
    private final Class<E> enumType;

    public EnumSetting(String id, String name, String description, String group,
                       E defaultValue, Class<E> enumType) {
        super(id, name, description, group, defaultValue);
        this.enumType = enumType;
    }

    public E next() {
        E[] constants = this.enumType.getEnumConstants();
        E current = this.get();
        int next = current == null ? 0 : (current.ordinal() + 1) % constants.length;
        this.set(constants[next]);
        return this.get();
    }

    @Override
    public String displayValue() {
        return this.display();
    }

    public String display() {
        E current = this.get();
        if (current == null) {
            return "?";
        }
        String english = current instanceof EnumDisplayName named ? named.displayName() : current.name();
        return Lang.enumName(current, english);
    }

    @Override
    protected E parse(Object raw) {
        if (!(raw instanceof String name)) {
            return null;
        }

        try {
            return Enum.valueOf(this.enumType, name);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    @Override
    protected Object toConfigValue() {
        E current = this.get();
        return current == null ? null : current.name();
    }
}
