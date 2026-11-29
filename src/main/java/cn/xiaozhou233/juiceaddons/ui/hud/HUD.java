package cn.xiaozhou233.juiceaddons.ui.hud;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class HUD implements HudElement {
    public static void register() {
        HudElementRegistry.addLast(JuiceAddons.id("juiceaddons.hud"), new HUD());
    }

    public static void unregister() {
        HudElementRegistry.removeElement(JuiceAddons.id("juiceaddons.hud"));
    }
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {

    }
}
