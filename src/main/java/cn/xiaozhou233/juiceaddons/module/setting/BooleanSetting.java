package cn.xiaozhou233.juiceaddons.module.setting;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public final class BooleanSetting extends Setting<Boolean> {

    public BooleanSetting(String id, String name, String description, String group, boolean defaultValue) {
        super(id, name, description, group, defaultValue);
    }

    @Override
    protected Boolean parse(Object raw) {
        return raw instanceof Boolean value ? value : null;
    }
}
