package cn.xiaozhou233.juiceaddons.module.modules.macro;

import cn.xiaozhou233.juiceaddons.mixin.MinecraftAccessor;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.module.setting.NumberSetting;
import cn.xiaozhou233.juiceaddons.util.Lang;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import cn.xiaozhou233.juiceaddons.util.RotationManager;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Automatically right-clicks a chest while the crosshair is resting on it.
 *
 * <p>The module never moves the view. It only recognizes ordinary chests, trapped chests and ender
 * chests; other chest-like blocks such as copper chests, barrels and shulker boxes are ignored.
 * Both halves of a double chest are treated as the same chest.
 *
 * <p>Each continuous aim produces at most one click. Once handled, the chest stays blocked until
 * the crosshair leaves it, so closing the chest screen does not immediately reopen the chest. After
 * looking away and back, the same chest must also wait out the configured cooldown.
 */
@Environment(EnvType.CLIENT)
public class ChestClicker extends Module {
  /** How long a module click waits for its chest screen before it is no longer matched to one. */
  private static final long SCREEN_OPEN_TIMEOUT_MS = 1000L;

  private final NumberSetting clickDelay =
      addSetting(
          NumberSetting.integer(
              "clickDelay",
              "Click Delay (ms)",
              "How long the crosshair must stay on a chest before right-clicking.",
              "Settings",
              100,
              0,
              1000));
  private final NumberSetting sameChestCooldown =
      addSetting(
          NumberSetting.integer(
              "sameChestCooldown",
              "Same Chest Cooldown (ms)",
              "Minimum delay before the same chest can be clicked again after looking away and"
                  + " back.",
              "Settings",
              300,
              0,
              5000));
  private final BooleanSetting autoDisabled =
      addSetting(
          new BooleanSetting(
              "autoDisabled",
              "Auto Disabled",
              "Disable the module when world change.",
              "Settings",
              true));

  private ClientLevel lastLevel;

  /** Canonical position of the chest under the crosshair on the last tick without a screen. */
  private BlockPos viewedChest;

  /** Chest currently being timed for a click. */
  private BlockPos aimedChest;

  private long aimStartedAtMs;

  /** Chest that has been handled and must be looked away from before it can be clicked again. */
  private BlockPos handledChest;

  /** Chest and deadline for the per-chest cooldown after looking away and back. */
  private BlockPos cooldownChest;

  private long cooldownUntilMs;

  /** Chest clicked by the module that has not produced its screen yet. */
  private BlockPos pendingOpenChest;

  private long pendingOpenUntilMs;

  private boolean inChestScreen;

  public ChestClicker() {
    super(
        "Chest Clicker",
        "Automatically right-clicks when the crosshair is on a chest.",
        ModuleCategory.MACRO,
        false);

    ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register(
        ((client, level) -> {
          if (isEnabled() && autoDisabled.get()) {
            if (client.player != null) {
              client.player.sendSystemMessage(
                  Component.literal(
                          Prefix.PREFIX
                              + Lang.tr(
                                  "msg.chest_clicker.world_change",
                                  "[ChestClicker] World Change! Disabled ChestClicker."))
                      .withStyle(ChatFormatting.RED));
            }
            setEnabled(false);
          }
        }));
  }

  @Override
  protected void onEnable() {
    this.clearRuntime();
    this.notifyToggle(true);
  }

  @Override
  protected void onDisable() {
    this.clearRuntime();
    this.notifyToggle(false);
  }

  private void notifyToggle(boolean enabled) {
    LocalPlayer player = this.mc().player;
    if (player == null) {
      return;
    }

    player.sendSystemMessage(
        Component.literal(
                Prefix.PREFIX
                    + Lang.tr(
                        enabled ? "msg.chest_clicker.enabled" : "msg.chest_clicker.disabled",
                        enabled ? "[ChestClicker] Enabled." : "[ChestClicker] Disabled."))
            .withStyle(enabled ? ChatFormatting.GREEN : ChatFormatting.RED));
  }

  @Override
  public void tick() {
    Minecraft minecraft = this.mc();
    LocalPlayer player = minecraft.player;
    ClientLevel level = minecraft.level;

    if (!this.isEnabled() || player == null || level == null) {
      this.clearRuntime();
      return;
    }

    if (level != this.lastLevel) {
      this.clearRuntime();
      this.lastLevel = level;
    }

    long now = Util.getMillis();
    Screen screen = minecraft.gui.screen();
    if (screen != null) {
      boolean chestScreen = RotationManager.isChestScreen(screen);
      if (chestScreen && !this.inChestScreen) {
        BlockPos opened =
            this.pendingOpenChest != null && now <= this.pendingOpenUntilMs
                ? this.pendingOpenChest
                : this.viewedChest;
        this.clearPendingOpen();
        if (opened != null) {
          this.markHandled(opened, now);
        }
      } else if (!chestScreen) {
        this.viewedChest = null;
        this.clearPendingOpen();
      }

      this.inChestScreen = chestScreen;
      this.clearAim();
      return;
    }

    this.inChestScreen = false;
    if (this.pendingOpenChest != null && now > this.pendingOpenUntilMs) {
      this.clearPendingOpen();
    }

    BlockPos target = this.findCrosshairChest(minecraft, level, player);
    this.viewedChest = target;

    if (target == null) {
      this.clearAim();
      this.handledChest = null;
      return;
    }

    // Manual right-click takes precedence. Treat the chest as handled so closing the screen (or
    // releasing the key) while still looking at it does not trigger an automatic reopen.
    if (minecraft.options.keyUse.isDown()) {
      this.markHandled(target, now);
      return;
    }

    if (this.handledChest != null && !this.handledChest.equals(target)) {
      this.handledChest = null;
    }
    if (this.handledChest != null) {
      this.clearAim();
      return;
    }

    if (!this.canAutoClick(minecraft, player)) {
      this.clearAim();
      return;
    }

    if (!target.equals(this.aimedChest)) {
      this.aimedChest = target;
      this.aimStartedAtMs = now;
    }

    if (this.cooldownChest != null
        && this.cooldownChest.equals(target)
        && now < this.cooldownUntilMs) {
      return;
    }

    if (now - this.aimStartedAtMs < Math.round(this.clickDelay.get())) {
      return;
    }

    this.pendingOpenChest = target;
    this.pendingOpenUntilMs = now + SCREEN_OPEN_TIMEOUT_MS;
    ((MinecraftAccessor) minecraft).juiceaddons$startUseItem();
    this.markHandled(target, now);
  }

  /** Returns the canonical chest position under the crosshair, or null when it is not a target. */
  private BlockPos findCrosshairChest(
      Minecraft minecraft, ClientLevel level, LocalPlayer player) {
    if (!(minecraft.hitResult instanceof BlockHitResult hit)
        || hit.getType() != HitResult.Type.BLOCK) {
      return null;
    }

    BlockPos pos = hit.getBlockPos();
    if (!player.isWithinBlockInteractionRange(pos, 0.0D)) {
      return null;
    }

    BlockState state = level.getBlockState(pos);
    Block block = state.getBlock();

    if (block == Blocks.ENDER_CHEST) {
      return pos.immutable();
    }
    if (block != Blocks.CHEST && block != Blocks.TRAPPED_CHEST) {
      return null;
    }

    return canonicalChestPos(pos, state);
  }

  /** Both halves of a double chest resolve to the same position. */
  private static BlockPos canonicalChestPos(BlockPos pos, BlockState state) {
    if (state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
      return pos.immutable();
    }

    Direction connected = ChestBlock.getConnectedDirection(state);
    BlockPos other = pos.relative(connected);
    return pos.asLong() <= other.asLong() ? pos.immutable() : other.immutable();
  }

  private boolean canAutoClick(Minecraft minecraft, LocalPlayer player) {
    return minecraft.gameMode != null
        && !minecraft.gameMode.isDestroying()
        && minecraft.mouseHandler.isMouseGrabbed()
        && !player.isUsingItem()
        && !player.isHandsBusy()
        && !player.isSpectator()
        && !player.isSecondaryUseActive();
  }

  private void markHandled(BlockPos chest, long now) {
    BlockPos key = chest.immutable();
    this.handledChest = key;
    this.cooldownChest = key;
    this.cooldownUntilMs = now + Math.round(this.sameChestCooldown.get());
    this.clearAim();
  }

  private void clearAim() {
    this.aimedChest = null;
    this.aimStartedAtMs = 0L;
  }

  private void clearPendingOpen() {
    this.pendingOpenChest = null;
    this.pendingOpenUntilMs = 0L;
  }

  private void clearRuntime() {
    this.lastLevel = null;
    this.viewedChest = null;
    this.handledChest = null;
    this.cooldownChest = null;
    this.cooldownUntilMs = 0L;
    this.inChestScreen = false;
    this.clearAim();
    this.clearPendingOpen();
  }
}
