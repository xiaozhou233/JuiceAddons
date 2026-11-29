package cn.xiaozhou233.juiceaddons.ui.clickgui.widget;

import cn.xiaozhou233.juiceaddons.module.setting.Setting;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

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

    default boolean isEditing() {
        return false;
    }

    /** Applies the current text and stops editing (focus loss / close). */
    default void commitEditing() {
    }

    /** Discards the current text and stops editing (ESC). */
    default void cancelEditing() {
    }

    default boolean keyPressed(KeyEvent event) {
        return false;
    }

    default boolean charTyped(CharacterEvent event) {
        return false;
    }
}
