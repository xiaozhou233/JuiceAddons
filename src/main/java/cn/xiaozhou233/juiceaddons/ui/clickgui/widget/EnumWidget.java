package cn.xiaozhou233.juiceaddons.ui.clickgui.widget;

import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.setting.EnumSetting;
import cn.xiaozhou233.juiceaddons.module.setting.Setting;
import cn.xiaozhou233.juiceaddons.render.Render2D;
import cn.xiaozhou233.juiceaddons.ui.clickgui.ClickGuiTheme;
import cn.xiaozhou233.juiceaddons.ui.clickgui.GuiText;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

@Environment(EnvType.CLIENT)
public final class EnumWidget implements SettingWidget {
    private static final int HEIGHT = 16;

    private final EnumSetting<?> setting;

    public EnumWidget(EnumSetting<?> setting) {
        this.setting = setting;
    }

    @Override
    public Setting<?> setting() {
        return this.setting;
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    public void render(GuiGraphicsExtractor graphics, Font font,
                       int x, int y, int width, int mouseX, int mouseY) {
        if (GuiText.inside(mouseX, mouseY, x, y, width, HEIGHT)) {
            Render2D.fillRect(graphics, x, y, width, HEIGHT, ClickGuiTheme.ROW_HOVER);
        }

        String value = this.setting.display() + " >";
        int valueWidth = font.width(value);

        Render2D.text(graphics, font,
                GuiText.trim(font, this.setting.getName(), width - valueWidth - 24),
                x + ClickGuiTheme.SETTING_INDENT, y + 4, ClickGuiTheme.TEXT_DIM, false);
        Render2D.textRight(graphics, font, value, x + width - ClickGuiTheme.SETTING_INDENT, y + 4,
                ClickGuiTheme.TEXT, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button,
                                int x, int y, int width) {
        if (button != 0 || !GuiText.inside(mouseX, mouseY, x, y, width, HEIGHT)) {
            return false;
        }

        this.setting.next();
        JuiceConfig.save();
        return true;
    }
}
