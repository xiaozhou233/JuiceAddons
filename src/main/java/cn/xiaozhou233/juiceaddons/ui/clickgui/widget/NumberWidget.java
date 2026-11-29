package cn.xiaozhou233.juiceaddons.ui.clickgui.widget;

import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.setting.NumberSetting;
import cn.xiaozhou233.juiceaddons.module.setting.Setting;
import cn.xiaozhou233.juiceaddons.render.Render2D;
import cn.xiaozhou233.juiceaddons.ui.clickgui.ClickGuiTheme;
import cn.xiaozhou233.juiceaddons.ui.clickgui.GuiText;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

@Environment(EnvType.CLIENT)
public final class NumberWidget implements SettingWidget {
    private static final int HEIGHT = 24;
    private static final int TRACK_MARGIN = 10;

    private final NumberSetting setting;
    private boolean dragging;

    public NumberWidget(NumberSetting setting) {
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
        if (this.dragging || GuiText.inside(mouseX, mouseY, x, y, width, HEIGHT)) {
            Render2D.fillRect(graphics, x, y, width, HEIGHT, ClickGuiTheme.ROW_HOVER);
        }

        Render2D.text(graphics, font,
                GuiText.trim(font, this.setting.getName(), width - 60),
                x + TRACK_MARGIN, y + 3, ClickGuiTheme.TEXT_DIM, false);
        Render2D.textRight(graphics, font,
                this.setting.format(), x + width - TRACK_MARGIN, y + 3,
                ClickGuiTheme.ACCENT, false);

        int left = x + TRACK_MARGIN;
        int right = x + width - TRACK_MARGIN;
        int trackWidth = Math.max(1, right - left);
        int trackY = y + 16;

        Render2D.fillRect(graphics, left, trackY, trackWidth, 2, ClickGuiTheme.TRACK);

        double fraction = Math.max(0.0D, Math.min(1.0D, this.setting.fraction()));
        int filled = (int) Math.round(trackWidth * fraction);
        if (filled > 0) {
            Render2D.fillRect(graphics, left, trackY, filled, 2, ClickGuiTheme.ACCENT);
        }

        int knobX = left + filled;
        Render2D.fillRect(graphics, knobX - 1, trackY - 3, 3, 8, ClickGuiTheme.ACCENT);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button,
                                int x, int y, int width) {
        if (button != 0 || !GuiText.inside(mouseX, mouseY, x, y, width, HEIGHT)) {
            return false;
        }

        this.dragging = true;
        this.apply(mouseX, x, width);
        return true;
    }

    @Override
    public void mouseDragged(double mouseX, double mouseY, int x, int y, int width) {
        if (this.dragging) {
            this.apply(mouseX, x, width);
        }
    }

    @Override
    public void mouseReleased() {
        if (this.dragging) {
            this.dragging = false;
            JuiceConfig.save();
        }
    }

    private void apply(double mouseX, int x, int width) {
        int left = x + TRACK_MARGIN;
        int right = x + width - TRACK_MARGIN;
        int trackWidth = Math.max(1, right - left);

        double fraction = (mouseX - left) / trackWidth;
        fraction = Math.max(0.0D, Math.min(1.0D, fraction));
        this.setting.set(this.setting.getMin() + fraction * (this.setting.getMax() - this.setting.getMin()));
    }
}
