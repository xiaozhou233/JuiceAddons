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
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

/**
 * Numeric setting rendered as a text field. Click the row to start editing,
 * Enter commits, ESC cancels. Values are clamped/snapped by {@link NumberSetting}.
 */
@Environment(EnvType.CLIENT)
public final class NumberWidget implements SettingWidget {
    private static final int HEIGHT = 16;
    private static final int BOX_WIDTH = 56;
    private static final int BOX_HEIGHT = 12;
    private static final int BOX_MARGIN = 10;
    private static final int MAX_INPUT = 8;

    private final NumberSetting setting;
    private boolean editing;
    private String buffer = "";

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
    public boolean isEditing() {
        return this.editing;
    }

    @Override
    public void commitEditing() {
        this.apply();
    }

    @Override
    public void cancelEditing() {
        this.stopEditing();
    }

    @Override
    public void render(GuiGraphicsExtractor graphics, Font font,
                       int x, int y, int width, int mouseX, int mouseY) {
        if (this.editing || GuiText.inside(mouseX, mouseY, x, y, width, HEIGHT)) {
            Render2D.fillRect(graphics, x, y, width, HEIGHT, ClickGuiTheme.ROW_HOVER);
        }

        Render2D.text(graphics, font,
                GuiText.trim(font, this.setting.getName(), width - BOX_WIDTH - BOX_MARGIN * 2 - 8),
                x + BOX_MARGIN, y + 4, ClickGuiTheme.TEXT_DIM, false);

        int boxX = x + width - BOX_MARGIN - BOX_WIDTH;
        int boxY = y + 2;

        Render2D.fillRect(graphics, boxX, boxY, BOX_WIDTH, BOX_HEIGHT,
                this.editing ? ClickGuiTheme.SEARCH_BG : ClickGuiTheme.SUBTLE);
        Render2D.outlineRect(graphics, boxX, boxY, BOX_WIDTH, BOX_HEIGHT, 1,
                this.editing ? ClickGuiTheme.ACCENT : ClickGuiTheme.BORDER_LIGHT);

        String text = this.editing ? this.buffer : this.setting.format();
        Render2D.text(graphics, font, text, boxX + 4, y + 4,
                this.editing ? ClickGuiTheme.TEXT : ClickGuiTheme.ACCENT, false);

        if (this.editing && (Util.getMillis() / 500L) % 2L == 0L) {
            Render2D.fillRect(graphics, boxX + 5 + font.width(text), y + 4, 1, 9,
                    ClickGuiTheme.ACCENT);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button,
                                int x, int y, int width) {
        if (button != 0 || !GuiText.inside(mouseX, mouseY, x, y, width, HEIGHT)) {
            return false;
        }

        this.editing = true;
        this.buffer = this.setting.format();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!this.editing) {
            return false;
        }

        switch (event.key()) {
            case GLFW.GLFW_KEY_ESCAPE -> {
                this.cancelEditing();
                return true;
            }
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_TAB -> {
                this.apply();
                return true;
            }
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (!this.buffer.isEmpty()) {
                    this.buffer = this.buffer.substring(0, this.buffer.length() - 1);
                }
                return true;
            }
            case GLFW.GLFW_KEY_DELETE -> {
                this.buffer = "";
                return true;
            }
            default -> {
                // Swallow every other key while editing so shortcuts cannot fire.
                return true;
            }
        }
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (!this.editing) {
            return false;
        }

        String typed = event.codepointAsString();
        if (typed.length() != 1) {
            return true;
        }

        char character = typed.charAt(0);
        boolean digit = character >= '0' && character <= '9';
        boolean dot = character == '.' && !this.setting.isInteger() && !this.buffer.contains(".");
        boolean minus = character == '-' && this.buffer.isEmpty();

        if ((digit || dot || minus) && this.buffer.length() < MAX_INPUT) {
            this.buffer += character;
        }
        return true;
    }

    private void apply() {
        String input = this.buffer.trim();
        if (!input.isEmpty()) {
            try {
                this.setting.set(Double.parseDouble(input));
                JuiceConfig.save();
            } catch (NumberFormatException ignored) {
                // Keep the previous value when the text is not a number.
            }
        }

        this.stopEditing();
    }

    private void stopEditing() {
        this.editing = false;
        this.buffer = "";
    }
}
