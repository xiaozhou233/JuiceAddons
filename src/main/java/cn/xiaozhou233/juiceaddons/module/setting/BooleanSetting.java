package cn.xiaozhou233.juiceaddons.module.setting;

import cn.xiaozhou233.juiceaddons.util.Lang;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public final class BooleanSetting extends Setting<Boolean> {

    public BooleanSetting(String id, String name, String description, String group, boolean defaultValue) {
        super(id, name, description, group, defaultValue);
    }

    @Override
    public String displayValue() {
        return Boolean.TRUE.equals(this.get())
                ? Lang.tr("value.on", "On")
                : Lang.tr("value.off", "Off");
    }

    @Override
    protected Boolean parse(Object raw) {
        return raw instanceof Boolean value ? value : null;
    }
}
