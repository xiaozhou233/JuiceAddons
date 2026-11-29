package cn.xiaozhou233.juiceaddons.module.modules;

import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.Category;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.ui.hud.DynamicIsland;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * Registers/unregisters the DynamicIsland HUD element with the module toggle.
 */
@Environment(EnvType.CLIENT)
public class DynamicIslandModule extends Module {

    public DynamicIslandModule() {
        super("DynamicIsland", "Ping pill at the top of the screen.", Category.HUD,
                () -> JuiceConfig.get().hud.dynamicIsland,
                value -> JuiceConfig.get().hud.dynamicIsland = value);

        this.sync();
    }

    @Override
    protected void onToggled(boolean enabled) {
        this.sync();
    }

    private void sync() {
        if (this.isEnabled()) {
            DynamicIsland.register();
        } else {
            DynamicIsland.unregister();
        }
    }
}
