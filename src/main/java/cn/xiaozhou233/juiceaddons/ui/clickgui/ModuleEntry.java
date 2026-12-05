package cn.xiaozhou233.juiceaddons.ui.clickgui;

import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.setting.Setting;
import cn.xiaozhou233.juiceaddons.render.Render2D;
import cn.xiaozhou233.juiceaddons.ui.clickgui.widget.SettingWidget;
import cn.xiaozhou233.juiceaddons.ui.clickgui.widget.SettingWidgets;
import cn.xiaozhou233.juiceaddons.util.Lang;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One module row plus its animated settings body.
 */
@Environment(EnvType.CLIENT)
public final class ModuleEntry {
    private static final int ANIMATION_MS = 130;
    private static final int GROUP_HEADER_COLOR = ClickGuiTheme.TEXT_MUTED;

    private final Module module;
    private final List<SettingWidget> widgets = new ArrayList<>();

    private boolean filtered = true;
    private boolean expanded;
    private float expandProgress;
    private long lastAnimationUpdate = Util.getMillis();

    public ModuleEntry(Module module) {
        this.module = module;
        for (Setting<?> setting : module.getSettings()) {
            this.widgets.add(SettingWidgets.create(setting));
        }
    }

    public Module getModule() {
        return this.module;
    }

    public boolean isFiltered() {
        return this.filtered;
    }

    public void setFiltered(boolean filtered) {
        this.filtered = filtered;
    }

    public boolean hasSettings() {
        return !this.widgets.isEmpty();
    }

    public int layoutHeight() {
        if (this.widgets.isEmpty()) {
            return ClickGuiTheme.ROW_HEIGHT;
        }
        return ClickGuiTheme.ROW_HEIGHT
                + Math.round(this.settingsHeight() * ease(this.expandProgress));
    }

    public int settingsHeight() {
        if (this.widgets.isEmpty()) {
            return 0;
        }

        int height = 1;
        String lastGroup = "";
        for (SettingWidget widget : this.widgets) {
            String group = widget.setting().getDisplayGroup();
            if (!group.isEmpty() && !group.equals(lastGroup)) {
                height += ClickGuiTheme.GROUP_HEIGHT;
                lastGroup = group;
            }
            height += widget.height();
        }
        return height;
    }

    private int keybind() {
        return JuiceConfig.get().gui.keybind(this.module.getName());
    }

    private String keybindLabel(boolean capturing) {
        if (capturing) {
            return "...";
        }

        int key = this.keybind();
        if (key < 0) {
            return Lang.tr("gui.keybind.none", "NONE");
        }
        return InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
    }

    private int chipWidth(Font font, boolean capturing) {
        return Math.max(20, Math.min(58, font.width(this.keybindLabel(capturing)) + 8));
    }

    private int chipX(int x, int width, Font font, boolean capturing) {
        return x + width - 13 - this.chipWidth(font, capturing);
    }

    /** True when the mouse is over the keybind chip of this row. */
    public boolean hitKeyChip(double mouseX, double mouseY, int x, int y, int width) {
        if (!this.filtered) {
            return false;
        }

        Font font = Minecraft.getInstance().font;
        int chipX = this.chipX(x, width, font, false);
        int chipW = this.chipWidth(font, false);
        return GuiText.inside(mouseX, mouseY, chipX, y + 3, chipW, 10);
    }

    public void toggleExpanded() {
        if (!this.hasSettings()) {
            return;
        }

        this.expanded = !this.expanded;
        this.lastAnimationUpdate = Util.getMillis();
    }

    public void render(GuiGraphicsExtractor graphics, Font font,
                       int x, int y, int width, int mouseX, int mouseY,
                       boolean capturing) {
        this.updateAnimation();

        boolean enabled = this.module.isEnabled();
        boolean hovered = GuiText.inside(mouseX, mouseY, x, y, width, ClickGuiTheme.ROW_HEIGHT);

        if (enabled) {
            Render2D.fillRect(graphics, x, y, width, ClickGuiTheme.ROW_HEIGHT, ClickGuiTheme.ROW_ENABLED);
            Render2D.fillRect(graphics, x, y, 2, ClickGuiTheme.ROW_HEIGHT, ClickGuiTheme.ACCENT);
        } else if (hovered) {
            Render2D.fillRect(graphics, x, y, width, ClickGuiTheme.ROW_HEIGHT, ClickGuiTheme.ROW_HOVER);
        }

        int chipX = this.chipX(x, width, font, capturing);
        int chipW = this.chipWidth(font, capturing);
        int nameMaxWidth = chipX - x - 14;

        Render2D.text(graphics, font,
                GuiText.trim(font, this.module.getDisplayName(), nameMaxWidth),
                x + 8, y + 4,
                enabled ? ClickGuiTheme.TEXT : ClickGuiTheme.TEXT_DIM, false);

        if (this.hasSettings()) {
            Render2D.text(graphics, font, this.expanded ? "v" : ">",
                    chipX - 10, y + 4, ClickGuiTheme.TEXT_MUTED, false);
        }

        String label = this.keybindLabel(capturing);
        boolean conflict = !capturing && JuiceConfig.get().gui.isConflicting(this.module.getName());

        Render2D.fillRect(graphics, chipX, y + 3, chipW, 10,
                capturing ? ClickGuiTheme.ACCENT : ClickGuiTheme.SUBTLE);

        String trimmed = GuiText.trim(font, label, chipW - 6);
        Render2D.text(graphics, font, trimmed,
                chipX + (chipW - font.width(trimmed)) / 2, y + 4,
                capturing ? 0xFF000000
                        : (conflict ? ClickGuiTheme.CONFLICT : ClickGuiTheme.TEXT_DIM), false);

        if (!this.expanded && this.expandProgress <= 0.001F) {
            return;
        }

        int bodyHeight = this.settingsHeight();
        int visible = Math.round(bodyHeight * ease(this.expandProgress));
        if (visible <= 0) {
            return;
        }

        int bodyTop = y + ClickGuiTheme.ROW_HEIGHT;

        graphics.enableScissor(x, bodyTop, x + width, bodyTop + visible);
        int cursorY = bodyTop + 1;
        String lastGroup = "";
        for (SettingWidget widget : this.widgets) {
            String group = widget.setting().getDisplayGroup();
            if (!group.isEmpty() && !group.equals(lastGroup)) {
                Render2D.text(graphics, font, group.toUpperCase(Locale.ROOT),
                        x + ClickGuiTheme.SETTING_INDENT, cursorY + 1, GROUP_HEADER_COLOR, false);
                cursorY += ClickGuiTheme.GROUP_HEIGHT;
                lastGroup = group;
            }

            widget.render(graphics, font, x, cursorY, width, mouseX, mouseY);
            cursorY += widget.height();
        }
        graphics.disableScissor();
    }

    /**
     * Handles clicks inside this entry (the keybind chip is handled by the
     * screen so it can start key capture).
     */
    public boolean mouseClicked(double mouseX, double mouseY, int button, int x, int y, int width) {
        if (!this.filtered || !GuiText.inside(mouseX, mouseY, x, y, width, this.layoutHeight())) {
            return false;
        }

        if (mouseY < y + ClickGuiTheme.ROW_HEIGHT) {
            Font font = Minecraft.getInstance().font;
            int chevronX = this.chipX(x, width, font, false) - 12;

            if (button == 0 && this.hasSettings()
                    && GuiText.inside(mouseX, mouseY, chevronX, y, 12, ClickGuiTheme.ROW_HEIGHT)) {
                this.toggleExpanded();
                return true;
            }

            if (button == 0) {
                this.module.toggle();
                return true;
            }

            if (button == 1) {
                this.toggleExpanded();
                return true;
            }

            return true;
        }

        if (!this.expanded) {
            return false;
        }

        int cursorY = y + ClickGuiTheme.ROW_HEIGHT + 1;
        String lastGroup = "";
        for (SettingWidget widget : this.widgets) {
            String group = widget.setting().getDisplayGroup();
            if (!group.isEmpty() && !group.equals(lastGroup)) {
                if (GuiText.inside(mouseX, mouseY, x, cursorY, width, ClickGuiTheme.GROUP_HEIGHT)) {
                    return true;
                }
                cursorY += ClickGuiTheme.GROUP_HEIGHT;
                lastGroup = group;
            }

            if (widget.mouseClicked(mouseX, mouseY, button, x, cursorY, width)) {
                return true;
            }
            cursorY += widget.height();
        }

        return false;
    }

    public void mouseDragged(double mouseX, double mouseY, int x, int y, int width) {
        if (!this.expanded) {
            return;
        }

        int cursorY = y + ClickGuiTheme.ROW_HEIGHT + 1;
        String lastGroup = "";
        for (SettingWidget widget : this.widgets) {
            String group = widget.setting().getDisplayGroup();
            if (!group.isEmpty() && !group.equals(lastGroup)) {
                cursorY += ClickGuiTheme.GROUP_HEIGHT;
                lastGroup = group;
            }

            widget.mouseDragged(mouseX, mouseY, x, cursorY, width);
            cursorY += widget.height();
        }
    }

    public void mouseReleased() {
        for (SettingWidget widget : this.widgets) {
            widget.mouseReleased();
        }
    }

    /** Setting row under the mouse; used for the full name/description tooltip. */
    public SettingWidget settingWidgetAt(double mouseX, double mouseY, int x, int y, int width) {
        if (!this.filtered || !this.expanded) {
            return null;
        }

        if (!GuiText.inside(mouseX, mouseY, x, y, width, this.layoutHeight())) {
            return null;
        }

        int cursorY = y + ClickGuiTheme.ROW_HEIGHT + 1;
        String lastGroup = "";
        for (SettingWidget widget : this.widgets) {
            String group = widget.setting().getDisplayGroup();
            if (!group.isEmpty() && !group.equals(lastGroup)) {
                cursorY += ClickGuiTheme.GROUP_HEIGHT;
                lastGroup = group;
            }

            if (GuiText.inside(mouseX, mouseY, x, cursorY, width, widget.height())) {
                return widget;
            }
            cursorY += widget.height();
        }

        return null;
    }

    public boolean isEditing() {
        for (SettingWidget widget : this.widgets) {
            if (widget.isEditing()) {
                return true;
            }
        }
        return false;
    }

    /** Routes typing to an active text field; returns false when nothing is edited. */
    public boolean keyPressed(KeyEvent event) {
        if (!this.expanded) {
            return false;
        }

        for (SettingWidget widget : this.widgets) {
            if (widget.keyPressed(event)) {
                return true;
            }
        }
        return false;
    }

    public boolean charTyped(CharacterEvent event) {
        if (!this.expanded) {
            return false;
        }

        for (SettingWidget widget : this.widgets) {
            if (widget.charTyped(event)) {
                return true;
            }
        }
        return false;
    }

    /** Applies any text field that is still being edited. */
    public void commitEditors() {
        for (SettingWidget widget : this.widgets) {
            widget.commitEditing();
        }
    }

    private void updateAnimation() {
        long now = Util.getMillis();
        long delta = Math.min(100L, now - this.lastAnimationUpdate);
        this.lastAnimationUpdate = now;

        float target = this.expanded ? 1.0F : 0.0F;
        float step = delta / (float) ANIMATION_MS;
        if (this.expandProgress < target) {
            this.expandProgress = Math.min(target, this.expandProgress + step);
        } else if (this.expandProgress > target) {
            this.expandProgress = Math.max(target, this.expandProgress - step);
        }
    }

    private static float ease(float value) {
        float inverse = 1.0F - Math.max(0.0F, Math.min(1.0F, value));
        return 1.0F - inverse * inverse * inverse;
    }
}
