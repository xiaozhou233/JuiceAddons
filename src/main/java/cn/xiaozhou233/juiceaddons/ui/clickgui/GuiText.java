package cn.xiaozhou233.juiceaddons.ui.clickgui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.Font;

@Environment(EnvType.CLIENT)
public final class GuiText {
    private static final String ELLIPSIS = "...";

    private GuiText() {
    }

    /** Shortens {@code text} with ".." so it fits into {@code maxWidth}. */
    public static String trim(Font font, String text, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }

        int budget = maxWidth - font.width(ELLIPSIS);
        if (budget <= 0) {
            return "";
        }

        int end = text.length();
        while (end > 0 && font.width(text.substring(0, end)) > budget) {
            end--;
        }
        return text.substring(0, end) + ELLIPSIS;
    }

    /** Drops leading characters until the rest fits, so the end of the text stays visible. */
    public static String tail(Font font, String text, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }

        String result = text;
        while (!result.isEmpty() && font.width(result) > maxWidth) {
            result = result.substring(1);
        }
        return result;
    }

    public static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }
}
