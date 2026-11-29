package cn.xiaozhou233.juiceaddons.ui.clickgui;

import cn.xiaozhou233.juiceaddons.render.Render2D;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class ClickGUIScreen extends Screen {
    public ClickGUIScreen() {
        super(Component.literal("ClickGUI"));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        // transparent background
        graphics.fill(0, 0, this.width, this.height, 0x00000000);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {

    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
