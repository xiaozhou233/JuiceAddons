package cn.xiaozhou233.juiceaddons.network.listener;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoFish;
import cn.xiaozhou233.juiceaddons.module.modules.macro.Nuker;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;

public class InventoryUpdateListener {
    private InventoryUpdateListener() {}


    public static void onContainerContent(ClientboundContainerSetContentPacket packet) {
        // Unused
    }


    public static void onContainerSetSlot(ClientboundContainerSetSlotPacket packet) {
        // Unused
    }

    public static void onSetHeldSlot(ClientboundSetHeldSlotPacket packet) {
        JuiceAddons.LOGGER.info("onSetHeldSlot");
        AutoFish.onAntiCheck(AntiCheckTrigger.HELD_SLOT);
        Nuker.onAntiCheck(AntiCheckTrigger.HELD_SLOT);
    }
}