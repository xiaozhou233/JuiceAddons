package cn.xiaozhou233.juiceaddons.network.listener;

import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoFish;
import cn.xiaozhou233.juiceaddons.module.modules.macro.AutoHOTM;
import cn.xiaozhou233.juiceaddons.module.modules.macro.Nuker;
import cn.xiaozhou233.juiceaddons.util.RotationUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerLookAtPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public class PlayerRotationListener {
  /**
   * Forced rotations smaller than this are treated as normal server-side correction and do not
   * count as an AntiCheck trigger.
   */
  private static final float ANTI_CHECK_MIN_ANGLE_DEGREES = 10.0f;

  private PlayerRotationListener() {}

  public static void onPlayerRotationPacket(ClientboundPlayerRotationPacket packet) {
    LocalPlayer player = Minecraft.getInstance().player;
    if (player == null) {
      return;
    }

    // Mirror how the vanilla handler applies the packet: relative angles
    // are added to the player's current rotation.
    float newYaw = packet.relativeY() ? player.getYRot() + packet.yRot() : packet.yRot();
    float newPitch = packet.relativeX() ? player.getXRot() + packet.xRot() : packet.xRot();
    if (angleDelta(player.getYRot(), player.getXRot(), newYaw, newPitch)
        <= ANTI_CHECK_MIN_ANGLE_DEGREES) {
      return;
    }

    AutoFish.onAntiCheck(AntiCheckTrigger.ROTATION);
    AutoHOTM.onAntiCheck(AntiCheckTrigger.ROTATION);
    Nuker.onAntiCheck(AntiCheckTrigger.ROTATION);
  }

  public static void onSetLookAt(ClientboundPlayerLookAtPacket packet) {
    Minecraft minecraft = Minecraft.getInstance();
    LocalPlayer player = minecraft.player;
    ClientLevel level = minecraft.level;
    if (player == null || level == null) {
      return;
    }

    Vec3 target = packet.getPosition(level);
    if (target == null) {
      return;
    }

    float[] targetAngles = RotationUtils.getRotation(packet.getFromAnchor().apply(player), target);
    if (angleDelta(player.getYRot(), player.getXRot(), targetAngles[0], targetAngles[1])
        <= ANTI_CHECK_MIN_ANGLE_DEGREES) {
      return;
    }

    AutoFish.onAntiCheck(AntiCheckTrigger.LOOK_AT);
    AutoHOTM.onAntiCheck(AntiCheckTrigger.LOOK_AT);
    Nuker.onAntiCheck(AntiCheckTrigger.LOOK_AT);
  }

  /** Shortest angular distance between the current view and a forced rotation, in degrees. */
  private static float angleDelta(float fromYaw, float fromPitch, float toYaw, float toPitch) {
    float yawDelta = Mth.wrapDegrees(toYaw - fromYaw);
    float pitchDelta = toPitch - fromPitch;
    return Mth.sqrt(yawDelta * yawDelta + pitchDelta * pitchDelta);
  }
}
