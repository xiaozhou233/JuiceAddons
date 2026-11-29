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
    private static boolean registered;
    private static boolean visible = true;

    /**
     * Adds the element to the HUD list once. Fabric marks removed layers instead
     * of deleting them and refuses duplicate ids, so "unregister" below only
     * hides the element; it stays in the registry and can be shown again.
     */
    public static void register() {
        if (!registered) {
            HudElementRegistry.addLast(
                    JuiceAddons.id("juiceaddons.dynamicisland"),
                    new DynamicIsland()
            );
            registered = true;
        }

        visible = true;
    }

    public static void unregister() {
        visible = false;
    }

    @Override
    public void extractRenderState(
            GuiGraphicsExtractor graphics,
            DeltaTracker deltaTracker
    ) {
        if (HudRender.isSuppressed() || !visible) {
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
