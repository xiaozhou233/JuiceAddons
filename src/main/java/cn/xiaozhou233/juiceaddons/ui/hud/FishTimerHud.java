package cn.xiaozhou233.juiceaddons.ui.hud;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.Fishing;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.modules.AutoFish;
import cn.xiaozhou233.juiceaddons.render.Render2D;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Small centered pill that mirrors the SkyBlock fishing timer hologram.
 * <p>
 * It is registered once and decides every frame whether it should draw, so
 * toggling the option in the config screen takes effect immediately.
 */
public final class FishTimerHud implements HudElement {
    private static final int Y = 34;
    private static final int HEIGHT = 14;
    private static final int BACKGROUND = 0xB4282828;
    private static final int TEXT_COLOR = 0xFFFFE066;

    public static void register() {
        HudElementRegistry.addLast(JuiceAddons.id("juiceaddons.fish_timer"), new FishTimerHud());
    }

    private FishTimerHud() {
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Fishing cfg = JuiceConfig.get().fishing;
        if (!cfg.showFishTimerHud) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        String text = AutoFish.getTimerText();
        if (text == null || text.isEmpty()) {
            return;
        }

        int screenWidth = minecraft.getWindow().getGuiScaledWidth();
        int boxWidth = minecraft.font.width(text) + 16;
        int x = (screenWidth - boxWidth) / 2;

        Render2D.fillRoundedRect(graphics, x, Y, boxWidth, HEIGHT, 4, BACKGROUND);
        Render2D.textCentered(graphics, minecraft.font, text, screenWidth / 2, Y + 3, TEXT_COLOR);
    }
}
