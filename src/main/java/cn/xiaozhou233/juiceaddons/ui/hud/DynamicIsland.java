package cn.xiaozhou233.juiceaddons.ui.hud;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.GuiConfig;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;

public class DynamicIsland implements HudElement {

    private static final Minecraft mc = Minecraft.getInstance();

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
        if (HudRender.isSuppressed()) {
            return;
        }

        int width = mc.getWindow().getGuiScaledWidth();

        int ping = -1;
        LocalPlayer player = mc.player;
        if (player != null && mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection()
                    .getPlayerInfo(player.getUUID());

            if (info != null) {
                ping = info.getLatency();
            }
        }

        GuiConfig.HudPosition position = JuiceConfig.get().gui.dynamicIsland;
        int x = HudRender.resolveX(position.x, HudRender.ISLAND_WIDTH, width);

        HudRender.island(
                graphics,
                mc.font,
                x,
                position.y,
                "JuiceAddons | Ping " + ping
        );
    }
}
