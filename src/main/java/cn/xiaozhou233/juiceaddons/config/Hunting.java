package cn.xiaozhou233.juiceaddons.config;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public class Hunting {
    /** Master switch of the merged {@code ShulkerESP} module. */
    public boolean shulkerEsp = false;

    /** ShulkerESP setting: glow every shulker. */
    public boolean glowShulker = false;

    /** ShulkerESP setting: draw lines to every shulker. */
    public boolean lineToShulker = false;
}
