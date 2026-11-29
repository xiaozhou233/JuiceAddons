package cn.xiaozhou233.juiceaddons.module.setting;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.function.Consumer;
import java.util.function.Supplier;

@Environment(EnvType.CLIENT)
public final class EnumSetting<E extends Enum<E>> extends Setting<E> {
    private final Class<E> type;
    private final Supplier<E> getter;
    private final Consumer<E> setter;

    public EnumSetting(String name, String description, String group, E defaultValue,
                       Class<E> type, Supplier<E> getter, Consumer<E> setter) {
        super(name, description, group, defaultValue);
        this.type = type;
        this.getter = getter;
        this.setter = setter;
    }

    @Override
    public E get() {
        return this.getter.get();
    }

    @Override
    public void set(E value) {
        if (value != null) {
            this.setter.accept(value);
        }
    }

    /** Cycles to the next constant; the ClickGUI calls this on click. */
    public E next() {
        E[] constants = this.type.getEnumConstants();
        E current = this.get();
        int next = current == null ? 0 : (current.ordinal() + 1) % constants.length;
        this.set(constants[next]);
        return this.get();
    }

    public String display() {
        E current = this.get();
        return current == null ? "?" : current.name();
    }
}
