package cn.xiaozhou233.juiceaddons.ui.hud;

import cn.xiaozhou233.juiceaddons.render.Render2D;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Shared drawing code for the HUD pills, used by the real HUD elements and by
 * the ClickGUI's HUD editor so the preview matches what is drawn in game.
 */
@Environment(EnvType.CLIENT)
public final class HudRender {
    public static final int ISLAND_WIDTH = 140;
    public static final int ISLAND_HEIGHT = 20;
    public static final int TIMER_HEIGHT = 14;

    private static final int PILL_BACKGROUND = 0xB4282828;
    private static final int TIMER_TEXT = 0xFFFFE066;

    /** Set while the ClickGUI HUD editor is open so the real HUD elements stay hidden. */
    private static boolean suppressed;

    private HudRender() {
    }

    public static boolean isSuppressed() {
        return suppressed;
    }

    public static void setSuppressed(boolean value) {
        suppressed = value;
    }

    /** Resolves a configured x; negative means "center horizontally". */
    public static int resolveX(int configuredX, int width, int screenWidth) {
        return configuredX < 0 ? (screenWidth - width) / 2 : configuredX;
    }

    public static void island(GuiGraphicsExtractor graphics, Font font, int x, int y, String text) {
        Render2D.fillRoundedRect(graphics, x, y, ISLAND_WIDTH, ISLAND_HEIGHT, 5, PILL_BACKGROUND);
        Render2D.textCentered(graphics, font, text,
                x + ISLAND_WIDTH / 2, y + ISLAND_HEIGHT / 2 - 4, 0xFFFFFFFF);
    }

    public static int timerWidth(Font font, String text) {
        return font.width(text) + 16;
    }

    public static void timer(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, String text) {
        Render2D.fillRoundedRect(graphics, x, y, width, TIMER_HEIGHT, 4, PILL_BACKGROUND);
        Render2D.textCentered(graphics, font, text, x + width / 2, y + 3, TIMER_TEXT);
    }
}
