package cn.xiaozhou233.juiceaddons.config;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * Visibility of the HUD elements that have their own module.
 * <p>
 * FishTimerHud is not listed here: it stays controlled by the Auto Fish
 * "Show Fish Timer HUD" setting.
 */
@Environment(EnvType.CLIENT)
public class Hud {
    public boolean dynamicIsland = true;
}
