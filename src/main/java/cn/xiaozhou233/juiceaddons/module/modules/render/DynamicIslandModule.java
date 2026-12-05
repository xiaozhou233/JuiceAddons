package cn.xiaozhou233.juiceaddons.module.modules.render;

import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.ui.hud.DynamicIsland;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public class DynamicIslandModule extends Module {

    public DynamicIslandModule() {
        super("DynamicIsland", "Ping pill at the top of the screen.", ModuleCategory.RENDER, true);

        if (this.isEnabled()) {
            DynamicIsland.register();
        } else {
            DynamicIsland.unregister();
        }
    }

    @Override
    protected void onEnable() {
        DynamicIsland.register();
    }

    @Override
    protected void onDisable() {
        DynamicIsland.unregister();
    }
}
