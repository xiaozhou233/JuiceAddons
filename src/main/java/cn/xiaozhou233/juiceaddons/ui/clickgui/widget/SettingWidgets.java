package cn.xiaozhou233.juiceaddons.ui.clickgui.widget;

import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.module.setting.EnumSetting;
import cn.xiaozhou233.juiceaddons.module.setting.NumberSetting;
import cn.xiaozhou233.juiceaddons.module.setting.Setting;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public final class SettingWidgets {
    private SettingWidgets() {
    }

    public static SettingWidget create(Setting<?> setting) {
        if (setting instanceof BooleanSetting booleanSetting) {
            return new BooleanWidget(booleanSetting);
        }
        if (setting instanceof NumberSetting numberSetting) {
            return new NumberWidget(numberSetting);
        }
        if (setting instanceof EnumSetting<?> enumSetting) {
            return new EnumWidget(enumSetting);
        }
        throw new IllegalArgumentException("No ClickGUI widget for " + setting.getClass().getSimpleName());
    }
}
