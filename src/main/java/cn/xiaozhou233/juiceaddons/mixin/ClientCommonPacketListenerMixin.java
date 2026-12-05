package cn.xiaozhou233.juiceaddons.mixin;

import cn.xiaozhou233.juiceaddons.module.modules.misc.IRC;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Handles client-only click actions. Vanilla sends custom click events to the
 * server, but the IRC hint button only changes a local setting, so it must
 * never reach the server.
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public class ClientCommonPacketListenerMixin {
    @Inject(method = "send", at = @At("HEAD"), cancellable = true)
    private void juiceaddons$handleLocalClickAction(Packet<?> packet, CallbackInfo ci) {
        if (packet instanceof ServerboundCustomClickActionPacket click
                && IRC.HINT_DISMISS_ID.equals(click.id())) {
            Minecraft.getInstance().execute(IRC::dismissSendHint);
            ci.cancel();
        }
    }
}
