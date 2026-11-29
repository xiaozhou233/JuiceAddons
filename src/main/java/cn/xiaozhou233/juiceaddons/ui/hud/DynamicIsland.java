
package cn.xiaozhou233.juiceaddons.ui.hud;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.render.Render2D;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;

import java.awt.*;

public class DynamicIsland implements HudElement {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final int islandWidth = 140;
    private static final int islandHeight = 20;

    public static void register() {
        HudElementRegistry.addLast(
                JuiceAddons.id("juiceaddons.dynamicisland"),
                new DynamicIsland()
        );
    }

    public static void unregister() {
        HudElementRegistry.removeElement(
                JuiceAddons.id("juiceaddons.dynamicisland")
        );
    }

    @Override
    public void extractRenderState(
            GuiGraphicsExtractor graphics,
            DeltaTracker deltaTracker
    ) {
        int width = mc.getWindow().getGuiScaledWidth();

        int startX = (width - islandWidth) / 2;

        Render2D.fillRoundedRect(
                graphics,
                startX,
                10,
                islandWidth,
                islandHeight,
                5,
                new Color(40, 40, 40, 180).getRGB()
        );

        int ping = -1;
        LocalPlayer player = mc.player;
        if (player != null && mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection()
                    .getPlayerInfo(player.getUUID());

            if (info != null) {
                ping = info.getLatency();
            }
        }
        Render2D.textCentered(
                graphics,
                mc.font,
                "JuiceAddons | Ping " + ping,
                startX + islandWidth / 2,
                (10 + islandHeight / 2) - 4,
                new Color(255, 255, 255,255).getRGB()
        );
    }
}
