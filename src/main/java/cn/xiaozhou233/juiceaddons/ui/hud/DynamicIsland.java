
package cn.xiaozhou233.juiceaddons.ui.hud;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.GuiConfig;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.util.Lang;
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

    /**
     * Gets the current server ping.
     *
     * @return ping in milliseconds, or -1 if unavailable
     */
    private static int getPing() {
        LocalPlayer player = mc.player;

        if (player == null) {
            return -1;
        }

        if (mc.getConnection() == null) {
            return -1;
        }

        if (!mc.getConnection().getConnection().isConnected()) {
            return -1;
        }

        PlayerInfo info = mc.getConnection()
                .getPlayerInfo(player.getUUID());

        if (info == null) {
            return -1;
        }

        int latency = info.getLatency();

        return latency >= 0 ? latency : -1;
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

        int ping = getPing();

        String pingText = ping < 0
                ? Lang.tr("hud.ping.unknown", "Ping --")
                : Lang.tr("hud.ping", "Ping {}", ping);

        GuiConfig.HudPosition position =
                JuiceConfig.get().gui.dynamicIsland;

        int x = HudRender.resolveX(
                position.x,
                HudRender.ISLAND_WIDTH,
                width
        );

        HudRender.island(
                graphics,
                mc.font,
                x,
                position.y,
                Lang.tr("hud.island", "JuiceAddons | {}", pingText)
        );
    }
}
