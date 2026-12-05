package cn.xiaozhou233.juiceaddons.ui.clickgui;

import cn.xiaozhou233.juiceaddons.config.GuiConfig;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.setting.Setting;
import cn.xiaozhou233.juiceaddons.render.Render2D;
import cn.xiaozhou233.juiceaddons.ui.accountswitcher.AccountSwitcherScreen;
import cn.xiaozhou233.juiceaddons.ui.clickgui.widget.SettingWidget;
import cn.xiaozhou233.juiceaddons.ui.hud.HudRender;
import cn.xiaozhou233.juiceaddons.util.Lang;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The mod's only configuration and feature GUI.
 * <p>
 * Layout: one draggable column per {@link ModuleCategory}, a centered search bar and a
 * HUD editor mode. Everything is drawn immediately (no vanilla widgets) so the
 * flat dark styling stays consistent and scrolling can be clipped per column.
 */
@Environment(EnvType.CLIENT)
public class ClickGUIScreen extends Screen {
    private static final int TOP_OFFSET = 34;
    private static final int MODE_BUTTON_HEIGHT = 18;
    private static final int EDGE = 8;
    private static final String BRAND = "JuiceAddons";

    private final Screen parent;
    private final List<CategoryPanel> panels = new ArrayList<>();
    private final SearchBar search = new SearchBar();
    private final HudEditor hudEditor = new HudEditor();

    private boolean panelsBuilt;
    private boolean hudMode;
    private Module capturingModule;

    public ClickGUIScreen() {
        this(null);
    }

    public ClickGUIScreen(Screen parent) {
        super(Component.literal(Lang.tr("gui.title", "ClickGUI")));
        this.parent = parent;
    }

    @Override
    protected void init() {
        if (!this.panelsBuilt) {
            for (ModuleCategory category : ModuleCategory.values()) {
                this.panels.add(new CategoryPanel(category));
            }
            this.panelsBuilt = true;
        }

        this.search.layout(this.width);
        this.layoutPanels();
    }

    private void layoutPanels() {
        GuiConfig config = JuiceConfig.get().gui;
        int count = this.panels.size();
        int totalWidth = count * ClickGuiTheme.PANEL_WIDTH
                + Math.max(0, count - 1) * ClickGuiTheme.PANEL_GAP;
        int startX = Math.max(EDGE, (this.width - totalWidth) / 2);

        // Load saved positions first and remember where the saved layout ends.
        int nextFreeY = TOP_OFFSET;
        boolean anySaved = false;

        for (CategoryPanel panel : this.panels) {
            GuiConfig.PanelPosition position = config.panels.get(panel.getCategory().name());
            if (position == null) {
                continue;
            }

            panel.setPosition(position.x, position.y);
            panel.clamp(this.width, this.height);
            anySaved = true;
            nextFreeY = Math.max(nextFreeY, panel.getY() + panel.collapsedHeight());
        }

        if (anySaved) {
            nextFreeY += ClickGuiTheme.PANEL_GAP;
        }

        // Place new panels (for example a newly added category) after the saved
        // ones, wrapping into another row when the window is too narrow.
        int cursorX = startX;
        int rowY = nextFreeY;
        int rowHeight = 0;

        for (CategoryPanel panel : this.panels) {
            String name = panel.getCategory().name();
            if (config.panels.containsKey(name)) {
                continue;
            }

            if (cursorX + ClickGuiTheme.PANEL_WIDTH > this.width - EDGE && cursorX > startX) {
                cursorX = startX;
                rowY += rowHeight + ClickGuiTheme.PANEL_GAP;
                rowHeight = 0;
            }

            panel.setPosition(cursorX, rowY);
            panel.clamp(this.width, this.height);
            config.panels.put(name, new GuiConfig.PanelPosition(panel.getX(), panel.getY()));

            rowHeight = Math.max(rowHeight, panel.collapsedHeight());
            cursorX += ClickGuiTheme.PANEL_WIDTH + ClickGuiTheme.PANEL_GAP;
        }
    }

    private void refreshFilter() {
        for (CategoryPanel panel : this.panels) {
            panel.applyFilter(this.search::matches);
        }
    }

    private boolean routeEditorKey(KeyEvent event) {
        for (CategoryPanel panel : this.panels) {
            if (panel.keyPressed(event)) {
                return true;
            }
        }
        return false;
    }

    private boolean routeEditorChar(CharacterEvent event) {
        for (CategoryPanel panel : this.panels) {
            if (panel.charTyped(event)) {
                return true;
            }
        }
        return false;
    }

    private void commitEditors() {
        for (CategoryPanel panel : this.panels) {
            panel.commitEditors();
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        graphics.fill(0, 0, this.width, this.height, ClickGuiTheme.BACKDROP);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        Font font = this.font;
        this.refreshFilter();

        if (this.hudMode) {
            HudRender.setSuppressed(true);
            this.hudEditor.render(graphics, font, this.width, this.height);
            this.drawLanguageButton(graphics, font, mouseX, mouseY);
            this.drawModeButton(graphics, font, mouseX, mouseY);
            this.drawLanguageTooltip(graphics, font, mouseX, mouseY);
            return;
        }

        HudRender.setSuppressed(false);

        this.drawLanguageButton(graphics, font, mouseX, mouseY);
        this.drawBrand(graphics, font);
        this.search.render(graphics, font, mouseX, mouseY);

        for (CategoryPanel panel : this.panels) {
            if (panel.isFiltered()) {
                panel.render(graphics, font, mouseX, mouseY, this.width, this.height, this);
            }
        }

        this.drawAccountsButton(graphics, font, mouseX, mouseY);
        this.drawModeButton(graphics, font, mouseX, mouseY);
        this.drawLanguageTooltip(graphics, font, mouseX, mouseY);
        this.drawTooltip(graphics, font, mouseX, mouseY);
    }

    private void drawTooltip(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        if (this.capturingModule != null) {
            return;
        }

        List<Component> lines = null;

        for (int index = this.panels.size() - 1; index >= 0 && lines == null; index--) {
            CategoryPanel panel = this.panels.get(index);
            if (!panel.isFiltered()) {
                continue;
            }

            SettingWidget widget = panel.settingWidgetAt(mouseX, mouseY, this.height);
            if (widget != null) {
                if (widget.isEditing()) {
                    return;
                }

                Setting<?> setting = widget.setting();
                lines = new ArrayList<>();
                lines.add(Component.literal(setting.getDisplayName()));
                lines.add(Component.literal(Lang.tr("gui.tooltip.value", "Value: {}", setting.displayValue()))
                        .withStyle(ChatFormatting.GRAY));

                if (!setting.getDisplayDescription().isEmpty()) {
                    lines.add(Component.literal(setting.getDisplayDescription()).withStyle(ChatFormatting.GRAY));
                }
                break;
            }

            ModuleEntry hovered = panel.entryAt(mouseX, mouseY, this.height);
            if (hovered != null) {
                lines = new ArrayList<>();
                String description = hovered.getModule().getDisplayDescription();
                if (!description.isEmpty()) {
                    lines.add(Component.literal(description));
                }
                lines.add(Component.literal(Lang.tr("gui.tooltip.left_click", "Left click: toggle"))
                        .withStyle(ChatFormatting.GRAY));
                if (hovered.hasSettings()) {
                    lines.add(Component.literal(Lang.tr("gui.tooltip.right_click", "Right click: settings"))
                            .withStyle(ChatFormatting.GRAY));
                }
                break;
            }
        }

        if (lines != null) {
            graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
        }
    }

    private void drawLanguageTooltip(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        if (!this.languageButtonContains(mouseX, mouseY)) {
            return;
        }

        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(Lang.tr("gui.language.switch", "Switch Language")));
        lines.add(Component.literal(Lang.tr("gui.language.reset", "Right click: reset to default"))
                .withStyle(ChatFormatting.GRAY));
        graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
    }

    private String modeButtonLabel() {
        return Lang.tr(this.hudMode ? "gui.done" : "gui.hud_editor",
                this.hudMode ? "Done" : "HUD Editor");
    }

    private int modeButtonX(Font font) {
        return this.width - EDGE - font.width(this.modeButtonLabel()) - 12;
    }

    private boolean modeButtonContains(double mouseX, double mouseY) {
        int x = this.modeButtonX(this.font);
        return GuiText.inside(mouseX, mouseY, x, EDGE,
                this.font.width(this.modeButtonLabel()) + 12, MODE_BUTTON_HEIGHT);
    }

    private String accountsLabel() {
        return Lang.tr("gui.accounts", "Accounts");
    }

    private int accountsButtonX(Font font) {
        return this.modeButtonX(font) - 8 - font.width(this.accountsLabel()) - 12;
    }

    private boolean accountsButtonContains(double mouseX, double mouseY) {
        int x = this.accountsButtonX(this.font);
        return GuiText.inside(mouseX, mouseY, x, EDGE,
                this.font.width(this.accountsLabel()) + 12, MODE_BUTTON_HEIGHT);
    }

    private int languageButtonWidth(Font font) {
        return font.width(Lang.buttonLabel()) + 12;
    }

    private int languageButtonRight(Font font) {
        return EDGE + this.languageButtonWidth(font);
    }

    private boolean languageButtonContains(double mouseX, double mouseY) {
        return GuiText.inside(mouseX, mouseY, EDGE, EDGE,
                this.languageButtonWidth(this.font), MODE_BUTTON_HEIGHT);
    }

    private void drawBrand(GuiGraphicsExtractor graphics, Font font) {
        int x = this.languageButtonRight(font) + 8;
        // On very narrow windows the centered search bar would cover the brand.
        if (x + font.width(BRAND) + 8 > this.search.getX()) {
            return;
        }
        Render2D.text(graphics, font, BRAND, x, 10, ClickGuiTheme.TEXT_DIM, false);
    }

    private void drawLanguageButton(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        int width = this.languageButtonWidth(font);
        String label = Lang.buttonLabel();
        boolean hovered = this.languageButtonContains(mouseX, mouseY);

        Render2D.fillRect(graphics, EDGE, EDGE, width, MODE_BUTTON_HEIGHT,
                hovered ? ClickGuiTheme.HEADER_HOVER : ClickGuiTheme.SUBTLE);
        Render2D.outlineRect(graphics, EDGE, EDGE, width, MODE_BUTTON_HEIGHT, 1,
                hovered ? ClickGuiTheme.BORDER_LIGHT : ClickGuiTheme.PANEL_BORDER);
        Render2D.text(graphics, font, label,
                EDGE + (width - font.width(label)) / 2, EDGE + 5,
                ClickGuiTheme.TEXT, false);
    }

    private void drawAccountsButton(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        String label = this.accountsLabel();
        int x = this.accountsButtonX(font);
        int width = font.width(label) + 12;
        boolean hovered = this.accountsButtonContains(mouseX, mouseY);

        Render2D.fillRect(graphics, x, EDGE, width, MODE_BUTTON_HEIGHT,
                hovered ? ClickGuiTheme.HEADER_HOVER : ClickGuiTheme.SUBTLE);
        Render2D.outlineRect(graphics, x, EDGE, width, MODE_BUTTON_HEIGHT, 1,
                hovered ? ClickGuiTheme.BORDER_LIGHT : ClickGuiTheme.PANEL_BORDER);
        Render2D.text(graphics, font, label,
                x + (width - font.width(label)) / 2, EDGE + 5,
                ClickGuiTheme.TEXT, false);
    }

    private void drawModeButton(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        String label = this.modeButtonLabel();
        int x = this.modeButtonX(font);
        int width = font.width(label) + 12;
        boolean hovered = this.modeButtonContains(mouseX, mouseY);

        Render2D.fillRect(graphics, x, EDGE, width, MODE_BUTTON_HEIGHT,
                hovered ? ClickGuiTheme.HEADER_HOVER : ClickGuiTheme.SUBTLE);
        Render2D.outlineRect(graphics, x, EDGE, width, MODE_BUTTON_HEIGHT, 1,
                hovered ? ClickGuiTheme.BORDER_LIGHT : ClickGuiTheme.PANEL_BORDER);
        Render2D.text(graphics, font, label,
                x + (width - font.width(label)) / 2, EDGE + 5,
                ClickGuiTheme.TEXT, false);
    }

    public void startKeyCapture(Module module) {
        this.capturingModule = module;
        this.search.blur();
    }

    public boolean isCapturing(Module module) {
        return this.capturingModule == module;
    }

    private void setHudMode(boolean value) {
        this.commitEditors();

        if (!value) {
            this.hudEditor.mouseReleased();
        }

        this.hudMode = value;
        this.capturingModule = null;
        this.hudEditor.cancelDrag();
        this.search.blur();
        HudRender.setSuppressed(value);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();

        if (this.languageButtonContains(mouseX, mouseY)) {
            this.commitEditors();
            this.capturingModule = null;
            if (button == 1) {
                Lang.reset();
            } else {
                Lang.toggle();
            }
            return true;
        }

        if (!this.hudMode && this.accountsButtonContains(mouseX, mouseY)) {
            this.minecraft.gui.setScreen(new AccountSwitcherScreen(this));
            return true;
        }

        if (this.modeButtonContains(mouseX, mouseY)) {
            this.setHudMode(!this.hudMode);
            return true;
        }

        if (this.hudMode) {
            this.hudEditor.mouseClicked(mouseX, mouseY, button, this.font, this.width, this.height);
            return true;
        }

        this.commitEditors();
        this.capturingModule = null;

        if (this.search.mouseClicked(mouseX, mouseY)) {
            return true;
        }

        for (int index = this.panels.size() - 1; index >= 0; index--) {
            CategoryPanel panel = this.panels.get(index);
            if (!panel.isFiltered()) {
                continue;
            }

            if (panel.mouseClicked(mouseX, mouseY, button, this)) {
                this.panels.remove(panel);
                this.panels.add(panel);
                return true;
            }
        }

        return false;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        boolean moved = false;
        for (CategoryPanel panel : this.panels) {
            if (panel.mouseReleased()) {
                panel.savePosition();
                moved = true;
            }
        }

        if (this.hudEditor.mouseReleased()) {
            moved = true;
        }

        if (moved) {
            JuiceConfig.save();
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        if (this.hudMode) {
            this.hudEditor.mouseDragged(event.x(), event.y(), this.font, this.width, this.height);
            return true;
        }

        for (CategoryPanel panel : this.panels) {
            panel.mouseDragged(event.x(), event.y(), deltaX, deltaY, this.width, this.height);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.hudMode) {
            return false;
        }

        for (int index = this.panels.size() - 1; index >= 0; index--) {
            CategoryPanel panel = this.panels.get(index);
            if (!panel.isFiltered()) {
                continue;
            }

            if (panel.mouseScrolled(mouseX, mouseY, scrollY, this.height)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.capturingModule != null) {
            GuiConfig config = JuiceConfig.get().gui;
            String name = this.capturingModule.getName();

            if (event.isEscape()
                    || event.key() == GLFW.GLFW_KEY_BACKSPACE
                    || event.key() == GLFW.GLFW_KEY_DELETE) {
                config.setKeybind(name, -1);
            } else {
                config.setKeybind(name, event.key());
            }

            this.capturingModule = null;
            JuiceConfig.save();
            return true;
        }

        if (this.routeEditorKey(event)) {
            return true;
        }

        if (event.isEscape()) {
            if (this.search.isFocused()) {
                this.search.blur();
                return true;
            }
            if (this.hudMode) {
                this.setHudMode(false);
                return true;
            }

            this.onClose();
            return true;
        }

        if (this.search.isFocused()) {
            this.search.keyPressed(event);
            this.refreshFilter();
            return true;
        }

        if (event.key() == GLFW.GLFW_KEY_GRAVE_ACCENT) {
            this.onClose();
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (!this.hudMode) {
            if (this.routeEditorChar(event)) {
                return true;
            }

            if (this.search.isFocused()) {
                if (this.search.charTyped(event)) {
                    this.refreshFilter();
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public void removed() {
        HudRender.setSuppressed(false);
        this.capturingModule = null;

        this.commitEditors();
        for (CategoryPanel panel : this.panels) {
            panel.savePosition();
        }
        JuiceConfig.save();
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
