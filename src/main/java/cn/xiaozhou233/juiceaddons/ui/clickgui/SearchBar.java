package cn.xiaozhou233.juiceaddons.ui.clickgui;

import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.render.Render2D;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/**
 * Top bar text field. While focused, ESC removes focus (handled by the screen)
 * and every printable character is appended to the filter query.
 */
@Environment(EnvType.CLIENT)
public final class SearchBar {
    private static final String PLACEHOLDER = "Search modules...";
    private static final int TEXT_PADDING = 7;

    private String query = "";
    private boolean focused;
    private int x;
    private int y;

    public void layout(int screenWidth) {
        this.x = (screenWidth - ClickGuiTheme.SEARCH_WIDTH) / 2;
        this.y = 8;
    }

    public int getX() {
        return this.x;
    }

    public int getY() {
        return this.y;
    }

    public String getQuery() {
        return this.query;
    }

    public boolean isFocused() {
        return this.focused;
    }

    public void blur() {
        this.focused = false;
    }

    public boolean isFiltering() {
        return !this.query.trim().isEmpty();
    }

    public boolean matches(Module module) {
        String filter = this.query.trim().toLowerCase(Locale.ROOT);
        if (filter.isEmpty()) {
            return true;
        }

        return module.getName().toLowerCase(Locale.ROOT).contains(filter)
                || module.getCategory().getDisplayName().toLowerCase(Locale.ROOT).contains(filter);
    }

    public void render(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        boolean hovered = GuiText.inside(mouseX, mouseY, this.x, this.y,
                ClickGuiTheme.SEARCH_WIDTH, ClickGuiTheme.SEARCH_HEIGHT);

        Render2D.fillRect(graphics, this.x, this.y,
                ClickGuiTheme.SEARCH_WIDTH, ClickGuiTheme.SEARCH_HEIGHT, ClickGuiTheme.SEARCH_BG);
        Render2D.outlineRect(graphics, this.x, this.y,
                ClickGuiTheme.SEARCH_WIDTH, ClickGuiTheme.SEARCH_HEIGHT, 1,
                this.focused ? ClickGuiTheme.TEXT_DIM
                        : (hovered ? ClickGuiTheme.BORDER_LIGHT : ClickGuiTheme.PANEL_BORDER));

        int textX = this.x + TEXT_PADDING;
        int textY = this.y + 5;
        int textWidth = ClickGuiTheme.SEARCH_WIDTH - TEXT_PADDING * 2 - 2;

        if (this.query.isEmpty()) {
            Render2D.text(graphics, font, PLACEHOLDER, textX, textY, ClickGuiTheme.TEXT_MUTED, false);
        } else {
            String visible = GuiText.tail(font, this.query, textWidth);
            Render2D.text(graphics, font, visible, textX, textY, ClickGuiTheme.TEXT, false);

            if (this.focused && (Util.getMillis() / 500L) % 2L == 0L) {
                Render2D.fillRect(graphics, textX + font.width(visible) + 1, textY - 1, 1, 11,
                        ClickGuiTheme.ACCENT);
            }
        }
    }

    /** Returns true when the click landed inside the field. */
    public boolean mouseClicked(double mouseX, double mouseY) {
        if (GuiText.inside(mouseX, mouseY, this.x, this.y,
                ClickGuiTheme.SEARCH_WIDTH, ClickGuiTheme.SEARCH_HEIGHT)) {
            this.focused = true;
            return true;
        }

        this.focused = false;
        return false;
    }

    public boolean keyPressed(KeyEvent event) {
        if (!this.focused) {
            return false;
        }

        if (event.key() == GLFW.GLFW_KEY_BACKSPACE) {
            if (!this.query.isEmpty()) {
                this.query = this.query.substring(0, this.query.length() - 1);
            }
            return true;
        }

        return false;
    }

    public boolean charTyped(CharacterEvent event) {
        if (!this.focused || !event.isAllowedChatCharacter()) {
            return false;
        }

        if (this.query.length() < 64) {
            this.query += event.codepointAsString();
        }
        return true;
    }
}
