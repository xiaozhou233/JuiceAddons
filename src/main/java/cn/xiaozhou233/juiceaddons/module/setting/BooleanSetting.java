package cn.xiaozhou233.juiceaddons.module.setting;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

@Environment(EnvType.CLIENT)
public final class BooleanSetting extends Setting<Boolean> {
    private final BooleanSupplier getter;
    private final Consumer<Boolean> setter;

    public BooleanSetting(String name, String description, String group, boolean defaultValue,
                          BooleanSupplier getter, Consumer<Boolean> setter) {
        super(name, description, group, defaultValue);
        this.getter = getter;
        this.setter = setter;
    }

    @Override
    public Boolean get() {
        return this.getter.getAsBoolean();
    }

    @Override
    public void set(Boolean value) {
        this.setter.accept(value != null && value);
    }
}
