package cn.xiaozhou233.juiceaddons.network.listener;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoFish;
import cn.xiaozhou233.juiceaddons.module.modules.macro.Nuker;
import net.minecraft.network.protocol.game.ClientboundPlayerLookAtPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;

public class PlayerRotationListener {
    public static void onPlayerRotationPacket(ClientboundPlayerRotationPacket packet) {
        JuiceAddons.LOGGER.info("onPlayerRotationPacket");
        AutoFish.onAntiCheck(AntiCheckTrigger.ROTATION);
        Nuker.onAntiCheck(AntiCheckTrigger.ROTATION);
    }

    public static void onSetLookAt(ClientboundPlayerLookAtPacket packet) {
        JuiceAddons.LOGGER.info("onSetLookAt");
        AutoFish.onAntiCheck(AntiCheckTrigger.LOOK_AT);
        Nuker.onAntiCheck(AntiCheckTrigger.LOOK_AT);
    }
}