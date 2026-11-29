package cn.xiaozhou233.juiceaddons.ui.clickgui;

import cn.xiaozhou233.juiceaddons.config.GuiConfig;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleManager;
import cn.xiaozhou233.juiceaddons.render.Render2D;
import cn.xiaozhou233.juiceaddons.ui.clickgui.widget.SettingWidget;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * A draggable column with one header and a scrollable list of modules.
 */
@Environment(EnvType.CLIENT)
public final class CategoryPanel {
    private static final int BOTTOM_MARGIN = 8;
    private static final int SCROLL_STEP = 14;

    private final ModuleCategory category;
    private final List<ModuleEntry> entries = new ArrayList<>();

    private int x;
    private int y;
    private int scroll;
    private boolean collapsed;
    private boolean dragging;
    private int dragOffsetX;
    private int dragOffsetY;

    public CategoryPanel(ModuleCategory category) {
        this.category = category;
        for (Module module : ModuleManager.getModules(category)) {
            this.entries.add(new ModuleEntry(module));
        }
    }

    public ModuleCategory getCategory() {
        return this.category;
    }

    public int getX() {
        return this.x;
    }

    public int getY() {
        return this.y;
    }

    /** Height of this panel with every module row collapsed, used for default placement. */
    public int collapsedHeight() {
        int rows = 0;
        for (ModuleEntry entry : this.entries) {
            if (entry.isFiltered()) {
                rows++;
            }
        }
        return ClickGuiTheme.HEADER_HEIGHT + 2 + rows * ClickGuiTheme.ROW_HEIGHT;
    }

    public void setPosition(int x, int y) {
        this.x = x;
        this.y = y;
    }

    public void clamp(int screenWidth, int screenHeight) {
        this.x = Math.max(0, Math.min(Math.max(0, screenWidth - ClickGuiTheme.PANEL_WIDTH), this.x));
        this.y = Math.max(0,
                Math.min(Math.max(0, screenHeight - ClickGuiTheme.HEADER_HEIGHT - BOTTOM_MARGIN), this.y));
    }

    public void savePosition() {
        JuiceConfig.get().gui.panels.put(this.category.name(),
                new GuiConfig.PanelPosition(this.x, this.y));
    }

    public boolean isFiltered() {
        for (ModuleEntry entry : this.entries) {
            if (!entry.isFiltered()) {
                continue;
            }
            return true;
        }
        return false;
    }

    /** Updates every entry's search visibility. */
    public void applyFilter(java.util.function.Predicate<Module> filter) {
        for (ModuleEntry entry : this.entries) {
            entry.setFiltered(filter.test(entry.getModule()));
        }
    }

    private List<ModuleEntry> visibleEntries() {
        List<ModuleEntry> visible = new ArrayList<>(this.entries.size());
        for (ModuleEntry entry : this.entries) {
            if (entry.isFiltered()) {
                visible.add(entry);
            }
        }
        return visible;
    }

    private int contentHeight() {
        if (this.collapsed) {
            return 0;
        }

        int height = 0;
        for (ModuleEntry entry : this.entries) {
            if (entry.isFiltered()) {
                height += entry.layoutHeight();
            }
        }
        return height;
    }

    private int panelHeight(int screenHeight) {
        int maxContent = Math.max(0, screenHeight - this.y - ClickGuiTheme.HEADER_HEIGHT - 2 - BOTTOM_MARGIN);
        return ClickGuiTheme.HEADER_HEIGHT + 2 + Math.min(contentHeight(), maxContent);
    }

    private int contentX() {
        return this.x + 1;
    }

    private int contentWidth() {
        return ClickGuiTheme.PANEL_WIDTH - 2;
    }

    private int contentTop() {
        return this.y + ClickGuiTheme.HEADER_HEIGHT + 1;
    }

    private int contentViewHeight(int screenHeight) {
        return Math.max(0, panelHeight(screenHeight) - ClickGuiTheme.HEADER_HEIGHT - 2);
    }

    private int clampScroll(int screenHeight) {
        int max = Math.max(0, contentHeight() - contentViewHeight(screenHeight));
        this.scroll = Math.max(0, Math.min(max, this.scroll));
        return this.scroll;
    }

    public void render(GuiGraphicsExtractor graphics, Font font,
                       int mouseX, int mouseY, int screenWidth, int screenHeight,
                       ClickGUIScreen screen) {
        clamp(screenWidth, screenHeight);
        clampScroll(screenHeight);

        int height = panelHeight(screenHeight);

        Render2D.fillRect(graphics, this.x, this.y, ClickGuiTheme.PANEL_WIDTH, height, ClickGuiTheme.PANEL);
        Render2D.outlineRect(graphics, this.x, this.y, ClickGuiTheme.PANEL_WIDTH, height, 1,
                ClickGuiTheme.PANEL_BORDER);

        if (GuiText.inside(mouseX, mouseY, this.x + 1, this.y + 1,
                ClickGuiTheme.PANEL_WIDTH - 2, ClickGuiTheme.HEADER_HEIGHT - 1)) {
            Render2D.fillRect(graphics, this.x + 1, this.y + 1,
                    ClickGuiTheme.PANEL_WIDTH - 2, ClickGuiTheme.HEADER_HEIGHT - 1,
                    ClickGuiTheme.HEADER_HOVER);
        }

        Render2D.text(graphics, font, this.category.getDisplayName(),
                this.x + 8, this.y + 5, ClickGuiTheme.TEXT, false);
        Render2D.text(graphics, font, this.collapsed ? ">" : "v",
                this.x + ClickGuiTheme.PANEL_WIDTH - 12, this.y + 5,
                ClickGuiTheme.TEXT_MUTED, false);

        Render2D.fillRect(graphics, this.x + 1, this.y + ClickGuiTheme.HEADER_HEIGHT,
                ClickGuiTheme.PANEL_WIDTH - 2, 1, ClickGuiTheme.PANEL_BORDER);

        if (this.collapsed) {
            return;
        }

        int top = contentTop();
        int bottom = this.y + height - 1;
        int view = this.contentViewHeight(screenHeight);
        int total = contentHeight();

        if (view > 0) {
            graphics.enableScissor(this.x + 1, top, this.x + ClickGuiTheme.PANEL_WIDTH - 1, bottom);

            int cursor = top - this.scroll;
            for (ModuleEntry entry : this.entries) {
                if (!entry.isFiltered()) {
                    continue;
                }
                entry.render(graphics, font, contentX(), cursor, contentWidth(),
                        mouseX, mouseY, screen.isCapturing(entry.getModule()));
                cursor += entry.layoutHeight();
            }

            graphics.disableScissor();
        }

        if (total > view && view > 0) {
            int barHeight = Math.max(10, view * view / total);
            int barY = top + (view - barHeight) * this.scroll / Math.max(1, total - view);
            Render2D.fillRect(graphics, this.x + ClickGuiTheme.PANEL_WIDTH - 3, barY, 2, barHeight,
                    ClickGuiTheme.SCROLLBAR);
        }
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button, ClickGUIScreen screen) {
        clamp(screen.width, screen.height);

        if (!GuiText.inside(mouseX, mouseY, this.x, this.y,
                ClickGuiTheme.PANEL_WIDTH, panelHeight(screen.height))) {
            return false;
        }

        if (GuiText.inside(mouseX, mouseY, this.x, this.y,
                ClickGuiTheme.PANEL_WIDTH, ClickGuiTheme.HEADER_HEIGHT)) {
            if (GuiText.inside(mouseX, mouseY, this.x + ClickGuiTheme.PANEL_WIDTH - 16,
                    this.y, 16, ClickGuiTheme.HEADER_HEIGHT)) {
                this.collapsed = !this.collapsed;
                return true;
            }

            this.dragging = true;
            this.dragOffsetX = (int) Math.round(mouseX - this.x);
            this.dragOffsetY = (int) Math.round(mouseY - this.y);
            return true;
        }

        clampScroll(screen.height);

        int cursor = contentTop() - this.scroll;
        int cursorBottom = this.y + panelHeight(screen.height) - 1;
        for (ModuleEntry entry : this.entries) {
            if (!entry.isFiltered()) {
                continue;
            }

            int entryBottom = cursor + entry.layoutHeight();
            if (entryBottom <= contentTop() || cursor >= cursorBottom) {
                cursor = entryBottom;
                continue;
            }

            if (button == 0 && entry.hitKeyChip(mouseX, mouseY, contentX(), cursor, contentWidth())) {
                screen.startKeyCapture(entry.getModule());
                return true;
            }

            if (entry.mouseClicked(mouseX, mouseY, button, contentX(), cursor, contentWidth())) {
                return true;
            }
            cursor = entryBottom;
        }

        return true;
    }

    public void mouseDragged(double mouseX, double mouseY, double deltaX, double deltaY,
                             int screenWidth, int screenHeight) {
        if (this.dragging) {
            this.x = (int) Math.round(mouseX - this.dragOffsetX);
            this.y = (int) Math.round(mouseY - this.dragOffsetY);
            clamp(screenWidth, screenHeight);
            return;
        }

        int cursor = contentTop() - this.scroll;
        for (ModuleEntry entry : this.entries) {
            if (!entry.isFiltered()) {
                continue;
            }
            entry.mouseDragged(mouseX, mouseY, contentX(), cursor, contentWidth());
            cursor += entry.layoutHeight();
        }
    }

    /** Returns true when the panel itself moved and its position should be saved. */
    public boolean mouseReleased() {
        boolean wasDragging = this.dragging;
        this.dragging = false;

        for (ModuleEntry entry : this.entries) {
            entry.mouseReleased();
        }

        return wasDragging;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY, int screenHeight) {
        if (this.collapsed
                || !GuiText.inside(mouseX, mouseY, this.x, this.y,
                ClickGuiTheme.PANEL_WIDTH, panelHeight(screenHeight))) {
            return false;
        }

        if (contentHeight() <= contentViewHeight(screenHeight)) {
            return true;
        }

        this.scroll -= (int) Math.round(scrollY * SCROLL_STEP);
        clampScroll(screenHeight);
        return true;
    }

    /** Routes typing to an active text field; returns false when nothing is edited. */
    public boolean keyPressed(KeyEvent event) {
        for (ModuleEntry entry : this.entries) {
            if (entry.isFiltered() && entry.keyPressed(event)) {
                return true;
            }
        }
        return false;
    }

    public boolean charTyped(CharacterEvent event) {
        for (ModuleEntry entry : this.entries) {
            if (entry.isFiltered() && entry.charTyped(event)) {
                return true;
            }
        }
        return false;
    }

    /** Applies any text field that is still being edited. */
    public void commitEditors() {
        for (ModuleEntry entry : this.entries) {
            entry.commitEditors();
        }
    }

    /** Setting row under the mouse; used for the full name/description tooltip. */
    public SettingWidget settingWidgetAt(double mouseX, double mouseY, int screenHeight) {
        if (this.collapsed || !GuiText.inside(mouseX, mouseY, this.x, this.y,
                ClickGuiTheme.PANEL_WIDTH, panelHeight(screenHeight))) {
            return null;
        }

        if (mouseY < contentTop() || mouseY >= this.y + panelHeight(screenHeight) - 1) {
            return null;
        }

        clampScroll(screenHeight);

        int cursor = contentTop() - this.scroll;
        for (ModuleEntry entry : this.entries) {
            if (!entry.isFiltered()) {
                continue;
            }

            SettingWidget widget = entry.settingWidgetAt(mouseX, mouseY, contentX(), cursor, contentWidth());
            if (widget != null) {
                return widget;
            }
            cursor += entry.layoutHeight();
        }

        return null;
    }

    /** Module row under the mouse, used for the description tooltip. */
    public ModuleEntry entryAt(double mouseX, double mouseY, int screenHeight) {        if (this.collapsed || !GuiText.inside(mouseX, mouseY, this.x, this.y,
                ClickGuiTheme.PANEL_WIDTH, panelHeight(screenHeight))) {
            return null;
        }

        if (mouseY < contentTop() || mouseY >= this.y + panelHeight(screenHeight) - 1) {
            return null;
        }

        clampScroll(screenHeight);

        int cursor = contentTop() - this.scroll;
        for (ModuleEntry entry : this.entries) {
            if (!entry.isFiltered()) {
                continue;
            }

            if (mouseY >= cursor && mouseY < cursor + ClickGuiTheme.ROW_HEIGHT) {
                return entry;
            }
            cursor += entry.layoutHeight();
        }

        return null;
    }
}
