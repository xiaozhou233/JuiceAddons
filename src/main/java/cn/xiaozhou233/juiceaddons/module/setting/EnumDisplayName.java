package cn.xiaozhou233.juiceaddons.module.setting;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * Implemented by enums that want a friendlier label in the ClickGUI.
 * Falls back to {@link Enum#name()} when not implemented.
 */
@Environment(EnvType.CLIENT)
public interface EnumDisplayName {

    String displayName();
}