package cn.xiaozhou233.juiceaddons.module.modules.macro;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.mixin.KeyMappingAccessor;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.module.setting.EnumDisplayName;
import cn.xiaozhou233.juiceaddons.module.setting.EnumSetting;
import cn.xiaozhou233.juiceaddons.module.setting.NumberSetting;
import cn.xiaozhou233.juiceaddons.util.Clock;
import cn.xiaozhou233.juiceaddons.util.Lang;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import cn.xiaozhou233.juiceaddons.util.RotationManager;
import cn.xiaozhou233.juiceaddons.util.RotationUtils;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.phys.Vec3;

/**
 * Deflects the Shulker bullets fired by Hideonleaf critters.
 *
 * <p>Clicks are injected through the same {@link KeyMapping} path the mouse handler uses, so
 * vanilla input handling (crosshair checks, {@code startUseItem}, swing packets) still runs exactly
 * like a manual right-click instead of a hand-built packet.
 *
 * <p>The module aims at the shulker that fired the bullet, or at the bullet itself, and then queues
 * a right-click. The click does not depend on the crosshair selecting an entity: vanilla's use-item
 * path falls through to {@code gameMode.useItem} when no interaction consumes it. A bullet must be
 * flying towards the player and, when aiming at the shulker, must already have left it, otherwise
 * the reflection can phase through the shulker or be sent before it is even visible. A cooldown
 * stops the same bullet from being hit every tick as it travels back. The default aim target is the
 * shulker.
 */
@Environment(EnvType.CLIENT)
public class HideonleafCatch extends Module {
  /** How far from the bullet a shulker may be when the owner is not known. */
  private static final double SHULKER_SEARCH_RADIUS = 16.0D;
  private final RotationManager rotationManager = JuiceAddons.getRotationManager();
  private final Clock attackClock = new Clock();
  private final NumberSetting checkDistance =
      addSetting(
          NumberSetting.decimal(
              "checkDistance",
              "Check Distance",
              "Only reflect bullets this close to the player.",
              "Settings",
              4.0D,
              0.5D,
              8.0D,
              0.1D));
  private final NumberSetting minThrowDistance =
      addSetting(
          NumberSetting.decimal(
              "minThrowDistance",
              "Min Throw Distance",
              "Wait until the bullet is this far from the shulker before reflecting it.",
              "Settings",
              0.8D,
              0.0D,
              5.0D,
              0.1D));
  private final EnumSetting<AimTarget> aimTarget =
      addSetting(
          new EnumSetting<>(
              "aimTarget",
              "Aim Target",
              "Aim at the shulker that fired the bullet, or at the bullet itself.",
              "Settings",
              AimTarget.SHULKER,
              AimTarget.class));
  private final NumberSetting aimSpeed =
      addSetting(
          NumberSetting.decimal(
              "aimSpeed",
              "Aim Speed",
              "Turn speed multiplier. 1.0 is the normal urgent aim speed; lower is slower.",
              "Settings",
              0.6D,
              0.1D,
              5.0D,
              0.1D));
  private final NumberSetting aimPitchOffset =
      addSetting(
          NumberSetting.decimal(
              "aimPitchOffset",
              "Aim Pitch Offset (°)",
              "Positive values aim lower, negative values aim higher.",
              "Settings",
              5.0D,
              -15.0D,
              15.0D,
              0.5D));
  private final NumberSetting attackCooldown =
      addSetting(
          NumberSetting.integer(
              "attackCooldown",
              "Attack Cooldown (ms)",
              "Minimum delay between two reflections.",
              "Settings",
              250,
              0,
              2000));
  private final BooleanSetting autoDisabled =
      addSetting(
          new BooleanSetting(
              "autoDisabled",
              "Auto Disabled",
              "Disable the module when the world changes.",
              "Settings",
              true));
  public HideonleafCatch() {
    super(
        "HideonleafCatch",
        "Auto reflect the Hideonleaf's Shulker bullets",
        ModuleCategory.MACRO,
        false);

    ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> {
      if (this.isEnabled() && this.autoDisabled.get()) {
        if (client.player != null) {
          client.player.sendSystemMessage(
              Component.literal(
                      Prefix.PREFIX
                          + Lang.tr(
                              "msg.hideonleafcatch.world_change",
                              "[HideonleafCatch] World Change! Disabled HideonleafCatch."))
                  .withStyle(ChatFormatting.RED));
        }
        this.setEnabled(false);
      }
    });
  }

  @Override
  protected void onEnable() {
    LocalPlayer player = this.mc().player;
    if (player != null) {
      player.sendSystemMessage(
          Component.literal(
                  Prefix.PREFIX
                      + Lang.tr("msg.hideonleafcatch.enabled", "[HideonleafCatch] Enabled."))
              .withStyle(ChatFormatting.GREEN));
    }
  }

  @Override
  protected void onDisable() {
    LocalPlayer player = this.mc().player;
    if (player != null) {
      player.sendSystemMessage(
          Component.literal(
                  Prefix.PREFIX
                      + Lang.tr("msg.hideonleafcatch.disabled", "[HideonleafCatch] Disabled."))
              .withStyle(ChatFormatting.RED));
    }
  }

  @Override
  public void tick() {
    if (!this.isEnabled()) {
      return;
    }

    Minecraft minecraft = this.mc();
    LocalPlayer player = minecraft.player;
    ClientLevel level = minecraft.level;
    if (player == null || level == null || minecraft.gameMode == null) {
      return;
    }

    if (player.isUsingItem() || player.isHandsBusy()) {
      return;
    }

    // Never send attacks while any GUI is open (inventory, chat, click GUI).
    if (minecraft.gui.screen() != null) {
      return;
    }

    if (!this.attackClock.ended(Math.round(this.attackCooldown.get()))) {
      return;
    }

    ShulkerBullet bullet = this.findIncomingBullet(level, player);
    if (bullet == null) {
      return;
    }

    Vec3 aimPoint;
    if (this.aimTarget.get() == AimTarget.SHULKER) {
      Shulker shulker = this.findShulker(level, bullet);
      if (shulker == null || bullet.distanceTo(shulker) < this.minThrowDistance.get()) {
        return;
      }
      aimPoint = shulker.getBoundingBox().getCenter();
    } else {
      aimPoint = bullet.getBoundingBox().getCenter();
    }

    // Right-click does not need the crosshair to select the target:
    // vanilla's startUseItem falls through to gameMode.useItem when no
    // entity/block interaction consumes the click.
    if (!this.rotationManager.isRotating()) {
      float[] rotation = RotationUtils.getRotation(player.getEyePosition(), aimPoint);
      float pitch = Mth.clamp(rotation[1] + this.aimPitchOffset.get().floatValue(), -90.0f, 90.0f);
      this.rotationManager.rotateToUrgent(rotation[0], pitch, this.aimSpeed.get().floatValue());
    }

    this.simulateClick(minecraft.options.keyUse);
    this.attackClock.update();
  }

  /**
   * Feeds a single right-click through the same {@link KeyMapping} entry point the mouse handler
   * uses. Vanilla then runs its own {@code startUseItem} logic on the next tick.
   */
  private void simulateClick(KeyMapping mapping) {
    InputConstants.Key key = ((KeyMappingAccessor) mapping).juiceaddons$getKey();
    boolean wasDown = mapping.isDown();

    KeyMapping.set(key, true);
    KeyMapping.click(key);
    KeyMapping.set(key, wasDown);
  }

  /**
   * Nearest bullet that is inside the check radius and flying towards the player. After a
   * successful reflection the bullet moves away, so the same projectile is ignored until the
   * shulker sends it back.
   */
  private ShulkerBullet findIncomingBullet(ClientLevel level, LocalPlayer player) {
    double maxDistance = this.checkDistance.get();
    double maxDistanceSqr = maxDistance * maxDistance;
    Vec3 eye = player.getEyePosition();

    ShulkerBullet best = null;
    double bestDistanceSqr = Double.MAX_VALUE;

    for (Entity entity : level.entitiesForRendering()) {
      if (!(entity instanceof ShulkerBullet bullet) || bullet.isRemoved() || !bullet.isAlive()) {
        continue;
      }

      double distanceSqr = bullet.distanceToSqr(eye);
      if (distanceSqr > maxDistanceSqr || distanceSqr >= bestDistanceSqr) {
        continue;
      }

      Vec3 toPlayer = eye.subtract(bullet.position());
      if (bullet.getDeltaMovement().dot(toPlayer) <= 0.0D) {
        continue;
      }

      best = bullet;
      bestDistanceSqr = distanceSqr;
    }

    return best;
  }

  private Shulker findShulker(ClientLevel level, ShulkerBullet bullet) {
    if (bullet.getOwner() instanceof Shulker owner && !owner.isRemoved() && owner.isAlive()) {
      return owner;
    }

    Shulker best = null;
    double bestDistanceSqr = SHULKER_SEARCH_RADIUS * SHULKER_SEARCH_RADIUS;
    Vec3 origin = bullet.position();

    for (Entity entity : level.entitiesForRendering()) {
      if (!(entity instanceof Shulker shulker) || shulker.isRemoved() || !shulker.isAlive()) {
        continue;
      }

      double distanceSqr = shulker.distanceToSqr(origin);
      if (distanceSqr <= bestDistanceSqr) {
        bestDistanceSqr = distanceSqr;
        best = shulker;
      }
    }

    return best;
  }

  public enum AimTarget implements EnumDisplayName {
    SHULKER("Shulker"),
    BULLET("Shulker Bullet");

    private final String name;

    AimTarget(String name) {
      this.name = name;
    }

    @Override
    public String displayName() {
      return this.name;
    }
  }
}
