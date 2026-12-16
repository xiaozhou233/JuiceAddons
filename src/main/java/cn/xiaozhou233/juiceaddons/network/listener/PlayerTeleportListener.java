package cn.xiaozhou233.juiceaddons.network.listener;

import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoFish;
import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoHOTM;
import cn.xiaozhou233.juiceaddons.module.modules.macro.Nuker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.PositionMoveRotation;

public class PlayerTeleportListener {
  /**
   * Teleports shorter than this are treated as normal server-side correction and do not count as an
   * AntiCheck trigger.
   */
  private static final double ANTI_CHECK_MIN_TELEPORT_DISTANCE = 1.0D;

  private PlayerTeleportListener() {}

  public static void onPlayerTeleportPacket(ClientboundPlayerPositionPacket packet) {
    LocalPlayer player = Minecraft.getInstance().player;
    if (player == null) {
      return;
    }

    // Mirror how the vanilla handler resolves the absolute position:
    // relative components are added to the player's current position.
    PositionMoveRotation target =
        PositionMoveRotation.calculateAbsolute(
            PositionMoveRotation.of(player), packet.change(), packet.relatives());
    if (player.position().distanceTo(target.position()) <= ANTI_CHECK_MIN_TELEPORT_DISTANCE) {
      return;
    }

    AutoFish.onAntiCheck(AntiCheckTrigger.TELEPORT);
    AutoHOTM.onAntiCheck(AntiCheckTrigger.TELEPORT);
    Nuker.onAntiCheck(AntiCheckTrigger.TELEPORT);
  }
}
