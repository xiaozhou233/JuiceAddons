package cn.xiaozhou233.juiceaddons.ui.hud;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.Fishing;
import cn.xiaozhou233.juiceaddons.config.GuiConfig;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.modules.AutoFish;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Small centered pill that mirrors the SkyBlock fishing timer hologram.
 * <p>
 * Registration is driven by the Auto Fish "Show Fish Timer HUD" setting, so the
 * element is only present in the HUD list while it is actually wanted. Its
 * position is stored in {@link GuiConfig} and can be dragged in the ClickGUI HUD
 * editor.
 */
public final class FishTimerHud implements HudElement {
    private static boolean registered;
    private static boolean visible = true;

    /**
     * Adds the element to the HUD list once. Fabric marks removed layers instead
     * of deleting them and refuses duplicate ids, so "unregister" below only
     * hides the element; it stays in the registry and can be shown again.
     */
    public static void register() {
        if (!registered) {
            HudElementRegistry.addLast(JuiceAddons.id("juiceaddons.fish_timer"), new FishTimerHud());
            registered = true;
        }

        visible = true;
    }

    public static void unregister() {
        visible = false;
    }

    /** Registers or unregisters the element to match the config option. */
    public static void sync(boolean shouldShow) {
        if (shouldShow) {
            register();
        } else {
            unregister();
        }
    }

    private FishTimerHud() {
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        if (HudRender.isSuppressed() || !visible) {
            return;
        }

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
        int boxWidth = HudRender.timerWidth(minecraft.font, text);

        GuiConfig.HudPosition position = JuiceConfig.get().gui.fishTimer;
        int x = HudRender.resolveX(position.x, boxWidth, screenWidth);

        HudRender.timer(graphics, minecraft.font, x, position.y, boxWidth, text);
    }
}
