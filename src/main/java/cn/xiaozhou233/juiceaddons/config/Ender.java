package cn.xiaozhou233.juiceaddons.config;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public class Ender {
    /** Master switch of the merged {@code EnderNodeESP} module. */
    public boolean enderNodeEsp = false;

    /** EnderNodeESP setting: glow ender node blocks. */
    public boolean glowEnderNode = false;

    /** EnderNodeESP setting: draw lines to ender node blocks. */
    public boolean lineToEnderNode = false;
}
