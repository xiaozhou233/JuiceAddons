package cn.xiaozhou233.juiceaddons.mixin;

import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoFish;
import cn.xiaozhou233.juiceaddons.network.listener.InventoryUpdateListener;
import cn.xiaozhou233.juiceaddons.network.listener.PlayerRotationListener;
import cn.xiaozhou233.juiceaddons.network.listener.PlayerTeleportListener;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Observes positional sounds sent by the server.
 *
 * <p>Reading the packet instead of a {@code SoundInstance} is important: a {@code SoundInstance}'s
 * pitch/volume are only valid after the sound engine has resolved it, which happens after {@code
 * SoundManager.play} returns. The packet also carries exactly the values the server asked for.
 */
@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {
  @Inject(method = "handleSoundEvent", at = @At("HEAD"))
  private void juiceaddons$onSoundPacket(ClientboundSoundPacket packet, CallbackInfo ci) {
    AutoFish.onSound(packet);
  }

  @Inject(method = "handleMovePlayer", at = @At("HEAD"))
  private void juiceaddons$onPlayerTeleportPacket(
      ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
    PlayerTeleportListener.onPlayerTeleportPacket(packet);
  }

  @Inject(method = "handleRotatePlayer", at = @At("HEAD"))
  private void juiceaddons$onPlayerRotationPacket(
      ClientboundPlayerRotationPacket packet, CallbackInfo ci) {
    PlayerRotationListener.onPlayerRotationPacket(packet);
  }

  @Inject(method = "handleContainerContent", at = @At("HEAD"))
  private void juiceaddons$onContainerContent(
      ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
    InventoryUpdateListener.onContainerContent(packet);
  }

  @Inject(method = "handleContainerSetSlot", at = @At("HEAD"))
  private void juiceaddons$onContainerSetSlot(
      ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
    InventoryUpdateListener.onContainerSetSlot(packet);
  }

  @Inject(method = "handleSetHeldSlot", at = @At("HEAD"))
  private void juiceaddons$onSetHeldSlot(ClientboundSetHeldSlotPacket packet, CallbackInfo ci) {
    InventoryUpdateListener.onSetHeldSlot(packet);
  }

  @Inject(method = "handleLookAt", at = @At("HEAD"))
  private void juiceaddons$onSetLookAt(ClientboundPlayerLookAtPacket packet, CallbackInfo ci) {
    PlayerRotationListener.onSetLookAt(packet);
  }
}
