package cn.xiaozhou233.juiceaddons;

import cn.xiaozhou233.juiceaddons.ui.clickgui.ClickGUIScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

public class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return ClickGUIScreen::new;
    }
}
