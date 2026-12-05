package cn.xiaozhou233.juiceaddons.ui.clickgui;

import cn.xiaozhou233.juiceaddons.config.GuiConfig;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoFish;
import cn.xiaozhou233.juiceaddons.render.Render2D;
import cn.xiaozhou233.juiceaddons.ui.hud.HudRender;
import cn.xiaozhou233.juiceaddons.util.Lang;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * ClickGUI sub-mode where the HUD pills can be dragged into place.
 */
@Environment(EnvType.CLIENT)
public final class HudEditor {
    private static final int DEFAULT_ISLAND_Y = 10;
    private static final int DEFAULT_TIMER_Y = 34;

    private boolean draggingIsland;
    private boolean draggingTimer;
    private int grabOffsetX;
    private int grabOffsetY;

    public void cancelDrag() {
        this.draggingIsland = false;
        this.draggingTimer = false;
    }

    public void render(GuiGraphicsExtractor graphics, Font font, int screenWidth, int screenHeight) {
        GuiConfig config = JuiceConfig.get().gui;

        // ---- DynamicIsland ------------------------------------------------
        int islandWidth = HudRender.ISLAND_WIDTH;
        int islandX = HudRender.resolveX(config.dynamicIsland.x, islandWidth, screenWidth);
        int islandY = config.dynamicIsland.y;

        HudRender.island(graphics, font, islandX, islandY,
                Lang.tr("hud.island", "JuiceAddons | {}", Lang.tr("hud.ping", "Ping {}", 0)));
        this.drawFrame(graphics, font, islandX, islandY, islandWidth,
                HudRender.ISLAND_HEIGHT, Lang.tr("hud.editor.dynamic_island", "DynamicIsland"));

        // ---- FishTimer ----------------------------------------------------
        String timerText = AutoFish.getTimerText();
        if (timerText == null || timerText.isEmpty()) {
            timerText = "0.0s";
        }

        int timerWidth = HudRender.timerWidth(font, timerText);
        int timerX = HudRender.resolveX(config.fishTimer.x, timerWidth, screenWidth);
        int timerY = config.fishTimer.y;

        HudRender.timer(graphics, font, timerX, timerY, timerWidth, timerText);
        this.drawFrame(graphics, font, timerX, timerY, timerWidth,
                HudRender.TIMER_HEIGHT, Lang.tr("hud.editor.fish_timer", "FishTimer"));

        String hint = Lang.tr("hud.editor.hint", "Drag HUD elements  |  Right click: reset");
        Render2D.text(graphics, font, hint,
                (screenWidth - font.width(hint)) / 2, screenHeight - 16,
                ClickGuiTheme.TEXT_DIM, false);
    }

    private void drawFrame(GuiGraphicsExtractor graphics, Font font,
                           int x, int y, int width, int height, String label) {
        Render2D.outlineRect(graphics, x - 1, y - 1, width + 2, height + 2, 1, ClickGuiTheme.ACCENT);

        int labelY = y - 11;
        if (labelY < 0) {
            labelY = y + height + 3;
        }
        Render2D.text(graphics, font, label, x, labelY, ClickGuiTheme.TEXT, false);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button,
                                Font font, int screenWidth, int screenHeight) {
        GuiConfig config = JuiceConfig.get().gui;

        int islandX = HudRender.resolveX(config.dynamicIsland.x, HudRender.ISLAND_WIDTH, screenWidth);
        int islandY = config.dynamicIsland.y;

        if (GuiText.inside(mouseX, mouseY, islandX, islandY,
                HudRender.ISLAND_WIDTH, HudRender.ISLAND_HEIGHT)) {
            if (button == 1) {
                config.dynamicIsland.x = -1;
                config.dynamicIsland.y = DEFAULT_ISLAND_Y;
                JuiceConfig.save();
                return true;
            }

            if (button == 0) {
                this.draggingIsland = true;
                this.grabOffsetX = (int) Math.round(mouseX - islandX);
                this.grabOffsetY = (int) Math.round(mouseY - islandY);
                return true;
            }
        }

        String timerText = AutoFish.getTimerText();
        if (timerText == null || timerText.isEmpty()) {
            timerText = "0.0s";
        }

        int timerWidth = HudRender.timerWidth(font, timerText);
        int timerX = HudRender.resolveX(config.fishTimer.x, timerWidth, screenWidth);
        int timerY = config.fishTimer.y;

        if (GuiText.inside(mouseX, mouseY, timerX, timerY, timerWidth, HudRender.TIMER_HEIGHT)) {
            if (button == 1) {
                config.fishTimer.x = -1;
                config.fishTimer.y = DEFAULT_TIMER_Y;
                JuiceConfig.save();
                return true;
            }

            if (button == 0) {
                this.draggingTimer = true;
                this.grabOffsetX = (int) Math.round(mouseX - timerX);
                this.grabOffsetY = (int) Math.round(mouseY - timerY);
                return true;
            }
        }

        return true;
    }

    public boolean mouseDragged(double mouseX, double mouseY,
                                Font font, int screenWidth, int screenHeight) {
        GuiConfig config = JuiceConfig.get().gui;

        if (this.draggingIsland) {
            config.dynamicIsland.x = clamp((int) Math.round(mouseX) - this.grabOffsetX, screenWidth,
                    HudRender.ISLAND_WIDTH);
            config.dynamicIsland.y = clamp((int) Math.round(mouseY) - this.grabOffsetY, screenHeight,
                    HudRender.ISLAND_HEIGHT);
            return true;
        }

        if (this.draggingTimer) {
            String timerText = AutoFish.getTimerText();
            if (timerText == null || timerText.isEmpty()) {
                timerText = "0.0s";
            }

            int width = HudRender.timerWidth(font, timerText);
            config.fishTimer.x = clamp((int) Math.round(mouseX) - this.grabOffsetX, screenWidth, width);
            config.fishTimer.y = clamp((int) Math.round(mouseY) - this.grabOffsetY, screenHeight,
                    HudRender.TIMER_HEIGHT);
            return true;
        }

        return false;
    }

    public boolean mouseReleased() {
        boolean dragged = this.draggingIsland || this.draggingTimer;
        this.draggingIsland = false;
        this.draggingTimer = false;

        if (dragged) {
            JuiceConfig.save();
        }
        return dragged;
    }

    private static int clamp(int value, int screenSize, int elementSize) {
        return Math.max(0, Math.min(Math.max(0, screenSize - elementSize), value));
    }
}
