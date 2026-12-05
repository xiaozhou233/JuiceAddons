package cn.xiaozhou233.juiceaddons.ui.clickgui.widget;

import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.module.setting.Setting;
import cn.xiaozhou233.juiceaddons.render.Render2D;
import cn.xiaozhou233.juiceaddons.ui.clickgui.ClickGuiTheme;
import cn.xiaozhou233.juiceaddons.ui.clickgui.GuiText;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

@Environment(EnvType.CLIENT)
public final class BooleanWidget implements SettingWidget {
    private static final int HEIGHT = 16;
    private static final int BOX = 10;

    private final BooleanSetting setting;

    public BooleanWidget(BooleanSetting setting) {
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

        Render2D.text(graphics, font,
                GuiText.trim(font, this.setting.getDisplayName(), width - 44),
                x + ClickGuiTheme.SETTING_INDENT, y + 4, ClickGuiTheme.TEXT_DIM, false);

        int boxX = x + width - ClickGuiTheme.SETTING_INDENT - BOX;
        int boxY = y + 3;
        Render2D.outlineRect(graphics, boxX, boxY, BOX, BOX, 1, ClickGuiTheme.BORDER_LIGHT);

        if (this.setting.get()) {
            Render2D.fillRect(graphics, boxX + 2, boxY + 2, BOX - 4, BOX - 4, ClickGuiTheme.ACCENT);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button,
                                int x, int y, int width) {
        if (button != 0 || !GuiText.inside(mouseX, mouseY, x, y, width, HEIGHT)) {
            return false;
        }

        this.setting.set(!this.setting.get());
        JuiceConfig.save();
        return true;
    }
}
