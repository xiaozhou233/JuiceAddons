package cn.xiaozhou233.juiceaddons.network.listener;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoFish;
import cn.xiaozhou233.juiceaddons.module.modules.macro.Nuker;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;

public class PlayerTeleportListener {
    public static void onPlayerTeleportPacket(ClientboundPlayerPositionPacket packet) {
        JuiceAddons.LOGGER.info("onPlayerTeleportPacket");
        AutoFish.onAntiCheck(AntiCheckTrigger.TELEPORT);
        Nuker.onAntiCheck(AntiCheckTrigger.TELEPORT);
    }
}