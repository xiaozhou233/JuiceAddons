package cn.xiaozhou233.juiceaddons.mixin;

import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoFish;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Observes positional sounds sent by the server.
 * <p>
 * Reading the packet instead of a {@code SoundInstance} is important: a
 * {@code SoundInstance}'s pitch/volume are only valid after the sound engine
 * has resolved it, which happens after {@code SoundManager.play} returns.
 * The packet also carries exactly the values the server asked for.
 */
@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {
    @Inject(method = "handleSoundEvent", at = @At("HEAD"))
    private void juiceaddons$onSoundPacket(ClientboundSoundPacket packet, CallbackInfo ci) {
        AutoFish.onSound(packet);
    }
}
