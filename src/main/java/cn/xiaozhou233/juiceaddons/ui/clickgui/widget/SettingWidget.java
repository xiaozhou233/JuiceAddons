package cn.xiaozhou233.juiceaddons.ui.clickgui.widget;

import cn.xiaozhou233.juiceaddons.module.setting.Setting;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * A single row inside a module's settings popup.
 */
@Environment(EnvType.CLIENT)
public interface SettingWidget {

    Setting<?> setting();

    int height();

    void render(GuiGraphicsExtractor graphics, Font font,
                int x, int y, int width, int mouseX, int mouseY);

    default boolean mouseClicked(double mouseX, double mouseY, int button,
                                 int x, int y, int width) {
        return false;
    }

    default void mouseDragged(double mouseX, double mouseY, int x, int y, int width) {
    }

    default void mouseReleased() {
    }
}
