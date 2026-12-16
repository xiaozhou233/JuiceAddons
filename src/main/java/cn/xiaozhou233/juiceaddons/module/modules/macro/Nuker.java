package cn.xiaozhou233.juiceaddons.module.modules.macro;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.mixin.MinecraftAccessor;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.module.setting.EnumDisplayName;
import cn.xiaozhou233.juiceaddons.module.setting.EnumSetting;
import cn.xiaozhou233.juiceaddons.module.setting.NumberSetting;
import cn.xiaozhou233.juiceaddons.network.listener.AntiCheckTrigger;
import cn.xiaozhou233.juiceaddons.util.BlockUtils;
import cn.xiaozhou233.juiceaddons.util.Lang;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import cn.xiaozhou233.juiceaddons.util.RotationManager;
import cn.xiaozhou233.juiceaddons.util.RotationUtils;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import lombok.Getter;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Auto-mines nearby matching blocks.
 *
 * <p>The module aims at a visible face with {@link RotationManager} and then drives vanilla's
 * held-left-click path, so block actions still go through {@link
 * net.minecraft.client.multiplayer.MultiPlayerGameMode} instead of hand-built packets. The attack
 * input stays held while rotating and between targets, hiding latency behind a continuous attack.
 * Container screens pause it; other screens do not.
 */
@Environment(EnvType.CLIENT)
public class Nuker extends Module {
  /** How many of the best-scored candidates are tested for visibility each tick. */
  private static final int MAX_CANDIDATES_PER_TICK = 32;

  /** Yaw offsets, in degrees, tried when looking for a direction off a bad block. */
  private static final int[] ESCAPE_YAW_STEPS = {0, 15, -15, 30, -30, 45, -45, 60, -60};

  /** Ray length used to decide whether a direction is empty at the crosshair. */
  private static final double ESCAPE_CLEAR_DISTANCE = 5.0D;

  /** Minimum delay between two escape attempts, so we do not thrash. */
  private static final long ESCAPE_COOLDOWN_MS = 150L;

  /** Minimum delay before re-aiming at a target that is still valid. */
  private static final long REAIM_COOLDOWN_MS = 200L;

  /** Keep random face samples away from edges, so diagonal-only blocks stay hidden. */
  private static final double FACE_INSET = 0.12D;

  /** Move the sample just outside the face so the ray hits that side. */
  private static final double FACE_EPSILON = 0.001D;

  /** Random samples tried on each potential visible face. */
  private static final int FACE_SAMPLES = 4;

  /** Score jitter, so equally good blocks are not always mined in the same order. */
  private static final double ANGLE_JITTER_DEGREES = 6.0D;

  /** Added to a block that was mined recently, so it is not picked again immediately. */
  private static final double RECENT_TARGET_PENALTY_DEGREES = 120.0D;

  /** How long a mined position keeps its penalty. */
  private static final long RECENT_TARGET_COOLDOWN_MS = 3000L;

  /** Safety cap for the recent-position map. */
  private static final int MAX_RECENT_TARGETS = 64;

  /** Briefly ignore the crosshair block after it changed or was mined. */
  private static final long CROSSHAIR_IGNORE_MS = 500L;

  /** Minimum delay between timeout notifications, so a stuck loop cannot spam chat. */
  private static final long TIMEOUT_NOTIFY_COOLDOWN_MS = 2000L;

  /** Lowercase server message that means the pickaxe ability is ready again. */
  private static final String BOOST_READY_MESSAGE = "mining speed boost is now available!";

  /** Random delay before the Mining Speed Boost right-click, to look less mechanical. */
  private static final long BOOST_MIN_DELAY_MS = 100L;

  private static final long BOOST_MAX_DELAY_MS = 300L;

  /** How long a pending Mining Speed Boost click may wait for the player to be able to use it. */
  private static final long BOOST_USE_WINDOW_MS = 5000L;

  /** How long an enable-triggered click may wait, so it survives configuring the module. */
  private static final long BOOST_ENABLE_WINDOW_MS = 30000L;

  /** Ignore duplicate "now available" messages within this window. */
  private static final long BOOST_CLICK_COOLDOWN_MS = 1000L;

  private static final int GLOW_COLOR = 0xFFFF00FF;

  private static final int GLOW_WIDTH = 3;

  /** Fixed rotation speed, as a fraction of {@link RotationManager}'s normal pace. */
  private static final float AIM_SPEED = 0.40f;

  /**
   * Every block the server uses for gemstones: glass and glass panes, in all dye colors. Built once,
   * because {@link #matches} runs for every block in the search radius.
   */
  private static final Set<Block> GEMSTONE_BLOCKS = buildGemstoneBlocks();

  private static Nuker instance;
  private final BooleanSetting autoDisabled =
      addSetting(
          new BooleanSetting(
              "autoDisabled",
              "Auto Disabled",
              "Disable the module when world change.",
              "Settings",
              true));
  private final BooleanSetting antiCheckEnabled =
      addSetting(
          new BooleanSetting(
              "antiCheckEnabled",
              "Enabled",
              "Master switch for AntiCheck packet detection.",
              "AntiCheck",
              true));
  private final BooleanSetting heldSlotSet =
      addSetting(
          new BooleanSetting(
              "heldSlotSet",
              "Held Slot Set",
              "Disable when the server sets the held slot while holding a pickaxe or drill.",
              "AntiCheck",
              true));
  private final BooleanSetting lookAtSet =
      addSetting(
          new BooleanSetting(
              "lookAtSet",
              "Look At Set",
              "Disable when the server forces a look-at rotation while holding a pickaxe or drill.",
              "AntiCheck",
              true));
  private final BooleanSetting rotationSet =
      addSetting(
          new BooleanSetting(
              "rotationSet",
              "Rotation Set",
              "Disable when the server sets the player rotation while holding a pickaxe or drill.",
              "AntiCheck",
              true));
  private final BooleanSetting onTeleport =
      addSetting(
          new BooleanSetting(
              "onTeleport",
              "On Teleport",
              "Disable when the server teleports the player while holding a pickaxe or drill.",
              "AntiCheck",
              true));
  private final EnumSetting<BlockType> blockType =
      addSetting(
          new EnumSetting<>(
              "BlockType",
              "Block Type",
              "Mined block",
              "Settings",
              BlockType.STONE,
              BlockType.class));
  private final NumberSetting range =
      addSetting(
          NumberSetting.integer(
              "range",
              "Range",
              "Radius in blocks to search for blocks to mine. The client's interaction range still"
                  + " limits what can be reached.",
              "Settings",
              4,
              1,
              8));
  private final NumberSetting targetTimeout =
      addSetting(
          NumberSetting.integer(
              "targetTimeout",
              "Target Timeout (ms)",
              "Give up on a block that has not disappeared after this long and mine the next one."
                  + " 0 disables.",
              "Settings",
              10000,
              0,
              60000));
  private final BooleanSetting targetTimeoutNotify =
      addSetting(
          new BooleanSetting(
              "targetTimeoutNotify",
              "Timeout Notify",
              "Show a message when a target times out and Nuker mines the next block.",
              "Settings",
              true));
  private final BooleanSetting useMiningSpeedBoost =
      addSetting(
          new BooleanSetting(
              "useMiningSpeedBoost",
              "Use Mining Speed Boost",
              "Right-click when the server announces \"Mining Speed Boost is now available!\", and"
                  + " once when Nuker is enabled. Only works while holding a pickaxe or a drill"
                  + " (prismarine shard).",
              "Settings",
              false));

  /** Recently mined positions -> timestamp, used as a soft selection penalty. */
  private final Map<BlockPos, Long> recentTargets = new HashMap<>();

  private BlockPos target;
  private BlockState targetState;
  private Vec3 aimPoint;
  private long lastAimAtMs;

  /**
   * When mining of the current target actually started, or 0 while the crosshair has not reached it
   * yet. Used by the target timeout, so the time spent rotating does not count as mining time.
   */
  private long targetStartMs;

  /**
   * When the target started waiting for the aim to land on it, or 0 while not stalling. The clock
   * only starts after the aim has stopped with the crosshair on neither the target nor another
   * mineable block, so a point the crosshair can never reach is abandoned instead of re-aimed at
   * forever.
   */
  private long targetStallMs;

  private BlockPos ignoredCrosshair;
  private long ignoreCrosshairUntilMs;
  private boolean drivingMining;

  /** Set when the next aim is an escape and should not wait for humanization. */
  private boolean urgentReaim;

  /** Last time the crosshair was pushed off an unmineable block. */
  private long lastEscapeAtMs;

  /** Last time the target timeout message was shown. */
  private long lastTimeoutNotifyMs;

  /** When the pending Mining Speed Boost right-click is due, or 0 when none is pending. */
  private long boostUseAtMs;

  /** Deadline for the pending right-click, so a blocked click is not fired much later. */
  private long boostWindowEndMs;

  /** Last time a boost right-click was scheduled, used to ignore duplicate messages. */
  private long lastBoostScheduledMs;

  public Nuker() {
    super("Nuker", "Automatically mines nearby matching blocks.", ModuleCategory.MACRO, false);
    instance = this;

    // Glow must be submitted while the gizmo collector is open, otherwise
    // Gizmos throws and the outline never shows up.
    LevelRenderEvents.BEFORE_GIZMOS.register(context -> this.renderTargetGlow());

    ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register(
        ((client, level) -> {
          if (isEnabled() && autoDisabled.get()) {
            if (client.player != null) {
              client.player.sendSystemMessage(
                  Component.literal(
                          Prefix.PREFIX
                              + Lang.tr(
                                  "msg.nuker.world_change",
                                  "[Nuker] World Change! Disabled Nuker."))
                      .withStyle(ChatFormatting.RED));
            }
            setEnabled(false);
          }
        }));

    // Chat and action bar messages tell us when the pickaxe ability is ready.
    ClientReceiveMessageEvents.GAME.register(Nuker::onGameMessage);
  }

  /**
   * True while Nuker owns an active destroy. Vanilla calls {@code continueAttack(false)} every tick
   * when the attack key is not held; the mixin uses this flag to stop that call from aborting auto
   * mining.
   */
  public static boolean shouldKeepMining() {
    return instance != null && instance.drivingMining;
  }

  /**
   * Enables Nuker with the Mithril + Titanium block type.
   *
   * @return true when this call enabled Nuker, false when it was already enabled
   */
  public boolean startMithrilTitaniumMining() {
    this.blockType.set(BlockType.MITHRILWITHTITANIUM);

    if (this.isEnabled()) {
      return false;
    }

    this.setEnabled(true);
    return true;
  }

  /** Called by the network listeners when a server correction packet arrives. */
  public static void onAntiCheck(AntiCheckTrigger trigger) {
    Nuker module = instance;
    if (module == null) {
      return;
    }

    try {
      module.handleAntiCheck(trigger);
    } catch (RuntimeException exception) {
      JuiceAddons.LOGGER.error("[Nuker] failed to handle AntiCheck packet", exception);
    }
  }

  /** Called by {@link ClientReceiveMessageEvents#GAME} for chat and action bar messages. */
  public static void onGameMessage(Component message, boolean overlay) {
    Nuker module = instance;
    if (module == null) {
      return;
    }

    try {
      module.handleGameMessage(message);
    } catch (RuntimeException exception) {
      JuiceAddons.LOGGER.error("[Nuker] failed to inspect chat message", exception);
    }
  }

  private void handleGameMessage(Component message) {
    if (!this.isEnabled() || !this.useMiningSpeedBoost.get()) {
      return;
    }

    String text = ChatFormatting.stripFormatting(message.getString()).toLowerCase(Locale.ROOT);
    if (!text.contains(BOOST_READY_MESSAGE)) {
      return;
    }

    this.scheduleMiningSpeedBoost(Util.getMillis(), BOOST_USE_WINDOW_MS);
  }

  /**
   * Schedules one pickaxe ability right-click if the player is holding a pickaxe or a drill. Used
   * both by the "now available" message and by enabling Nuker.
   */
  private void scheduleMiningSpeedBoost(long now, long windowMs) {
    if (this.boostUseAtMs > 0L
        || now - this.lastBoostScheduledMs < BOOST_CLICK_COOLDOWN_MS) {
      return;
    }

    LocalPlayer player = this.mc().player;
    if (player == null || !isPickaxeOrDrill(player.getMainHandItem())) {
      return;
    }

    this.lastBoostScheduledMs = now;
    this.boostUseAtMs =
        now + ThreadLocalRandom.current().nextLong(BOOST_MIN_DELAY_MS, BOOST_MAX_DELAY_MS + 1L);
    this.boostWindowEndMs = now + windowMs;
  }

  /**
   * Performs a scheduled Mining Speed Boost right-click once it is due. The click waits for a moment
   * when a screen is open or the player is busy, but gives up after {@link #BOOST_USE_WINDOW_MS} so
   * it cannot fire long after the server announced the ability.
   */
  private void tickMiningSpeedBoost(Minecraft minecraft) {
    if (this.boostUseAtMs == 0L) {
      return;
    }

    long now = Util.getMillis();
    if (now < this.boostUseAtMs) {
      return;
    }

    if (now > this.boostWindowEndMs) {
      this.boostUseAtMs = 0L;
      return;
    }

    LocalPlayer player = minecraft.player;
    if (player == null
        || minecraft.gameMode == null
        || minecraft.gui.screen() != null
        || player.isUsingItem()
        || player.isHandsBusy()
        || !isPickaxeOrDrill(player.getMainHandItem())) {
      return;
    }

    this.boostUseAtMs = 0L;
    ((MinecraftAccessor) minecraft).juiceaddons$startUseItem();
    JuiceAddons.LOGGER.debug("[Nuker] Used Mining Speed Boost");
  }

  private static Vec3 pointOnFace(BlockPos pos, Direction face, double u, double v) {
    double x = pos.getX();
    double y = pos.getY();
    double z = pos.getZ();

    return switch (face) {
      case DOWN -> new Vec3(x + u, y - FACE_EPSILON, z + v);
      case UP -> new Vec3(x + u, y + 1.0D + FACE_EPSILON, z + v);
      case NORTH -> new Vec3(x + u, y + v, z - FACE_EPSILON);
      case SOUTH -> new Vec3(x + u, y + v, z + 1.0D + FACE_EPSILON);
      case WEST -> new Vec3(x - FACE_EPSILON, y + u, z + v);
      case EAST -> new Vec3(x + 1.0D + FACE_EPSILON, y + u, z + v);
    };
  }

  private static Vec3 faceCenter(BlockPos pos, Direction face) {
    return Vec3.atCenterOf(pos)
        .add(face.getStepX() * 0.5D, face.getStepY() * 0.5D, face.getStepZ() * 0.5D);
  }

  /** Pickaxes exist in vanilla, drills are prismarine shards on this server. */
  private static boolean isPickaxeOrDrill(ItemStack stack) {
    return stack.is(ItemTags.PICKAXES) || stack.is(Items.PRISMARINE_SHARD);
  }

  /**
   * Glass blocks and glass panes in every dye color, which is how gemstones appear on this server.
   * The {@code impermeable} block tag only covers glass blocks, so panes have to be listed by hand.
   */
  private static Set<Block> buildGemstoneBlocks() {
    Set<Block> blocks = new HashSet<>();
    blocks.add(Blocks.GLASS);
    blocks.add(Blocks.GLASS_PANE);
    blocks.addAll(Blocks.STAINED_GLASS.asList());
    blocks.addAll(Blocks.STAINED_GLASS_PANE.asList());
    return Set.copyOf(blocks);
  }

  private void handleAntiCheck(AntiCheckTrigger trigger) {
    if (!this.isEnabled() || !this.antiCheckEnabled.get()) {
      return;
    }

    boolean triggerEnabled =
        switch (trigger) {
          case HELD_SLOT -> this.heldSlotSet.get();
          case LOOK_AT -> this.lookAtSet.get();
          case ROTATION -> this.rotationSet.get();
          case TELEPORT -> this.onTeleport.get();
        };
    if (!triggerEnabled) {
      return;
    }

    LocalPlayer player = this.mc().player;
    if (player == null) {
      return;
    }

    ItemStack held = player.getMainHandItem();
    if (!isPickaxeOrDrill(held)) {
      return;
    }

    JuiceAddons.LOGGER.info("[Nuker] AntiCheck triggered by {}", trigger);
    Component message =
        Component.literal(
                Prefix.PREFIX
                    + Lang.tr(
                        "msg.nuker.anti_check",
                        "[Nuker] AntiCheck detected — Nuker has been disabled to avoid "
                            + "server checks. If this is a false positive, please report it."))
            .withStyle(ChatFormatting.RED);
    for (int i = 0; i < 5; i++) {
      player.sendSystemMessage(message);
      player.sendSystemMessage(Component.literal(trigger.name()).withStyle(ChatFormatting.GREEN));
    }
    this.setEnabled(false);
  }

  @Override
  public void onEnable() {
    mc().player
        .sendSystemMessage(
            Component.literal(Prefix.PREFIX + Lang.tr("msg.nuker.enabled", "[Nuker] Enabled."))
                .withStyle(ChatFormatting.GREEN));

    // Use the ability once when the module starts, in case it is already ready.
    if (this.useMiningSpeedBoost.get()) {
      this.scheduleMiningSpeedBoost(Util.getMillis(), BOOST_ENABLE_WINDOW_MS);
    }
  }

  @Override
  public void tick() {
    Minecraft minecraft = this.mc();

    if (!this.isEnabled()) {
      this.stopMining(minecraft);
      this.stopAiming();
      return;
    }

    LocalPlayer player = minecraft.player;
    ClientLevel level = minecraft.level;
    RotationManager rotation = JuiceAddons.getRotationManager();

    if (player == null
        || level == null
        || minecraft.gameMode == null
        || player.isUsingItem()
        || player.isHandsBusy()) {
      this.stopMining(minecraft);
      this.stopAiming();
      return;
    }

    Screen screen = minecraft.gui.screen();
    if (RotationManager.isContainerScreen(screen)) {
      this.stopMining(minecraft);
      this.stopAiming();
      return;
    }

    // A scheduled pickaxe ability right-click has its own guards and must run
    // before the mining logic touches the attack input.
    this.tickMiningSpeedBoost(minecraft);

    // When vanilla already handles the held left click, let it own the
    // destroy state so we never call continueAttack twice in one tick.
    boolean vanillaControls =
        screen == null
            && minecraft.mouseHandler.isMouseGrabbed()
            && minecraft.options.keyAttack.isDown();
    if (vanillaControls) {
      this.drivingMining = false;
    } else {
      // Keep the attack input held for the whole mining sequence,
      // including while rotating and between blocks. This hides the
      // client/server latency behind a continuous attack.
      this.driveMining(minecraft);
    }

    BlockHitResult crosshair =
        minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
            ? hit
            : null;
    BlockPos crosshairPos = crosshair != null ? crosshair.getBlockPos() : null;
    long now = Util.getMillis();

    // Servers often replace the mined block with another block instead of
    // air. Treat any state change as "this position is done" and move on.
    if (this.target != null && this.targetState != null) {
      BlockState current = level.getBlockState(this.target);
      if (current.getBlock() != this.targetState.getBlock()) {
        this.rememberTarget(this.target);
        if (rotation.isRotating()) {
          rotation.stop();
        }

        this.ignoredCrosshair = this.target;
        this.ignoreCrosshairUntilMs = now + CROSSHAIR_IGNORE_MS;
        this.target = null;
        this.aimPoint = null;
        this.targetState = null;
        this.targetStartMs = 0L;
        this.targetStallMs = 0L;
        // Leave for the next block right away instead of waiting for a
        // humanized reaction delay, while the held attack sits on the
        // block that was just replaced.
        this.urgentReaim = true;
      }
    }

    boolean crosshairIgnored =
        crosshairPos != null
            && crosshairPos.equals(this.ignoredCrosshair)
            && now < this.ignoreCrosshairUntilMs;
    boolean crosshairValid =
        crosshairPos != null && !crosshairIgnored && this.isSelectable(level, player, crosshairPos);

    // The aim has stopped but the crosshair is still not on the target and not
    // on another mineable block: the aim point cannot be hit, for example
    // because it is just out of the client's interaction range. Track that
    // time so the target can be abandoned instead of re-aimed at forever.
    if (this.target == null || this.targetStartMs > 0L || crosshairValid) {
      this.targetStallMs = 0L;
    } else if (this.targetStallMs == 0L && !rotation.isRotating()) {
      // Start the clock once the aim has settled for the first time. The
      // re-aims that follow belong to the same stalled attempt, so they must
      // not reset it.
      this.targetStallMs = now;
    }

    // Give up on a target that does not disappear in time. The same timeout
    // also covers aiming at a point the crosshair never lands on.
    long targetTimeoutMs = Math.round(this.targetTimeout.get());
    if (this.target != null && targetTimeoutMs > 0L) {
      boolean miningTimedOut =
          this.targetStartMs > 0L && now - this.targetStartMs >= targetTimeoutMs;
      boolean aimTimedOut =
          this.targetStallMs > 0L && now - this.targetStallMs >= targetTimeoutMs;
      if (miningTimedOut || aimTimedOut) {
        BlockPos timedOut = this.target;
        this.giveUpTarget(timedOut, now);
        // The crosshair may still be on the block; do not let the branch below
        // re-select it in the same tick.
        crosshairValid = false;
        this.notifyTargetTimeout(timedOut, now);
      }
    }

    // Do not reselect while an aim is still running: every tick would restart
    // the rotation and it would never reach the target.
    if (rotation.isRotating()) {
      return;
    }

    // The aim can settle on a block that cannot be mined, most commonly the
    // bedrock a mined stone was just replaced with. If we stayed on the old
    // target we would keep re-aiming at a point whose line of sight is now
    // blocked, while the held attack keeps hitting that block. Give up on
    // the target so the crosshair is free to move on.
    if (this.target != null && crosshairPos != null && !crosshairPos.equals(this.target)) {
      BlockState crosshairState = level.getBlockState(crosshairPos);
      if (!crosshairState.isAir() && !this.matches(crosshairState)) {
        this.rememberTarget(this.target);
        this.urgentReaim = true;
        this.target = null;
        this.aimPoint = null;
        this.targetState = null;
        this.targetStartMs = 0L;
        this.targetStallMs = 0L;
      }
    }

    if (crosshairValid) {
      if (this.target == null || !this.target.equals(crosshairPos)) {
        if (this.target != null) {
          this.rememberIfBroken(level, this.target);
        }
        this.target = crosshairPos.immutable();
        this.targetState = level.getBlockState(crosshairPos);
        this.targetStartMs = now;
        this.targetStallMs = 0L;
      } else if (this.targetState == null) {
        this.targetState = level.getBlockState(crosshairPos);
      } else if (this.targetStartMs == 0L) {
        // The aim just settled on the target: start counting the mining
        // time now, so the rotation delay is not part of the timeout.
        this.targetStartMs = now;
      }

      this.aimPoint = crosshair.getLocation();
      this.urgentReaim = false;
      return;
    }

    if (this.target != null) {
      if (this.isStillValid(level, player, this.target, this.aimPoint)) {
        if (now - this.lastAimAtMs >= REAIM_COOLDOWN_MS) {
          this.aimAt(rotation, player, this.aimPoint);
        }
        return;
      }

      this.rememberIfBroken(level, this.target);
      this.target = null;
      this.aimPoint = null;
      this.targetState = null;
      this.targetStartMs = 0L;
      this.targetStallMs = 0L;
    }

    AimTarget next = this.findTarget(level, player);
    if (next == null) {
      // Nothing to mine. If the crosshair is resting on a block we cannot
      // mine the held attack would keep hitting it, so push the view to
      // the nearest empty direction.
      this.escapeUnmineableCrosshair(rotation, level, player, crosshairPos, now);
      return;
    }

    this.target = next.pos();
    this.targetState = level.getBlockState(next.pos());
    this.aimPoint = next.point();
    // Do not start the timeout yet: it begins when the crosshair reaches
    // the block and the destroy actually starts.
    this.targetStartMs = 0L;
    this.targetStallMs = 0L;
    this.aimAt(rotation, player, next.point());
  }

  /** Outlines the block Nuker is currently aiming at, refreshed every frame. */
  private void renderTargetGlow() {
    BlockPos current = this.target;
    if (!this.isEnabled() || current == null) {
      return;
    }

    try {
      BlockUtils.renderGlow(Collections.singleton(current), GLOW_COLOR, GLOW_WIDTH);
    } catch (Exception exception) {
      JuiceAddons.LOGGER.error("Nuker failed to submit gizmos", exception);
    }
  }

  @Override
  protected void onDisable() {
    mc().player
        .sendSystemMessage(
            Component.literal(Prefix.PREFIX + Lang.tr("msg.nuker.disabled", "[Nuker] Disabled."))
                .withStyle(ChatFormatting.RED));
    this.stopMining(this.mc());
    this.stopAiming();
    this.boostUseAtMs = 0L;
  }

  private void driveMining(Minecraft minecraft) {
    MinecraftAccessor accessor = (MinecraftAccessor) minecraft;
    this.drivingMining = true;
    // Vanilla sets missTime to 10000 whenever a screen is open, which would
    // make continueAttack return immediately.
    accessor.juiceaddons$setMissTime(0);
    accessor.juiceaddons$continueAttack(true);
  }

  private void stopMining(Minecraft minecraft) {
    if (!this.drivingMining) {
      return;
    }

    // Clear the flag first so the mixin lets this explicit stop through.
    this.drivingMining = false;
    if (minecraft.player == null || minecraft.gameMode == null) {
      return;
    }
    ((MinecraftAccessor) minecraft).juiceaddons$continueAttack(false);
  }

  private void aimAt(RotationManager rotation, LocalPlayer player, Vec3 point) {
    float[] angles = RotationUtils.getRotation(player.getEyePosition(), point);
    if (this.urgentReaim) {
      this.urgentReaim = false;
      rotation.rotateToUrgent(angles[0], angles[1], AIM_SPEED);
    } else {
      rotation.rotateTo(angles[0], angles[1], AIM_SPEED);
    }
    this.lastAimAtMs = Util.getMillis();
  }

  private void stopAiming() {
    if (this.target != null && JuiceAddons.getRotationManager().isRotating()) {
      JuiceAddons.getRotationManager().stop();
    }

    this.target = null;
    this.aimPoint = null;
    this.targetState = null;
    this.targetStartMs = 0L;
    this.targetStallMs = 0L;
    this.urgentReaim = false;
  }

  /**
   * Stops working on {@code pos} because it did not disappear in time, and briefly ignores the
   * crosshair on it so the next target selection can pick another block. The position also goes on
   * the recent list, so it is not chosen again immediately.
   */
  private void giveUpTarget(BlockPos pos, long now) {
    this.rememberTarget(pos);
    if (JuiceAddons.getRotationManager().isRotating()) {
      JuiceAddons.getRotationManager().stop();
    }

    this.ignoredCrosshair = pos;
    this.ignoreCrosshairUntilMs = now + CROSSHAIR_IGNORE_MS;
    this.target = null;
    this.aimPoint = null;
    this.targetState = null;
    this.targetStartMs = 0L;
    this.targetStallMs = 0L;
    this.urgentReaim = true;
  }

  /** Tells the player that a target was skipped, in the action bar and in chat. */
  private void notifyTargetTimeout(BlockPos pos, long now) {
    if (!this.targetTimeoutNotify.get()
        || now - this.lastTimeoutNotifyMs < TIMEOUT_NOTIFY_COOLDOWN_MS) {
      return;
    }

    LocalPlayer player = this.mc().player;
    if (player == null) {
      return;
    }

    this.lastTimeoutNotifyMs = now;
    String coords = pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    Component message =
        Component.literal(
                Prefix.PREFIX
                    + Lang.tr(
                        "msg.nuker.target_timeout",
                        "[Nuker] Target ({}) timed out, mining the next block.",
                        coords))
            .withStyle(ChatFormatting.YELLOW);
    player.sendOverlayMessage(message);
    player.sendSystemMessage(message);
  }

  /**
   * Pushes the crosshair off a block that cannot be mined.
   *
   * <p>When no target is available the attack input is still held, so vanilla keeps sending destroy
   * packets at whatever the crosshair points at. After a mined block turns into bedrock that would
   * keep hitting the bedrock until something else comes into view. This flicks the view to the
   * closest direction that ends in empty space instead.
   */
  private void escapeUnmineableCrosshair(
      RotationManager rotation,
      ClientLevel level,
      LocalPlayer player,
      BlockPos crosshairPos,
      long now) {
    if (crosshairPos == null) {
      return;
    }

    BlockState state = level.getBlockState(crosshairPos);
    if (state.isAir() || this.matches(state)) {
      return;
    }

    if (now - this.lastEscapeAtMs < ESCAPE_COOLDOWN_MS) {
      return;
    }

    Vec3 eye = player.getEyePosition();
    float baseYaw = player.getYRot();
    float basePitch = player.getXRot();

    float bestYaw = baseYaw;
    float bestPitch = -89.0f;
    double bestAngle = Double.MAX_VALUE;
    boolean found = false;

    // Sweep up first, then a little to the sides. Keep whichever direction
    // changes the view the least.
    for (int pitchUp = 0; pitchUp <= 90; pitchUp += 15) {
      float pitch = Mth.clamp(basePitch - pitchUp, -90.0f, 90.0f);
      for (int yawStep : ESCAPE_YAW_STEPS) {
        float yaw = baseYaw + yawStep;
        Vec3 direction = Vec3.directionFromRotation(pitch, yaw);
        Vec3 end = eye.add(direction.scale(ESCAPE_CLEAR_DISTANCE));
        if (this.clip(level, player, eye, end).getType() == HitResult.Type.BLOCK) {
          continue;
        }

        double delta = Math.abs(Mth.wrapDegrees(yaw - baseYaw)) + Math.abs(pitch - basePitch);
        if (delta < bestAngle) {
          bestAngle = delta;
          bestYaw = yaw;
          bestPitch = pitch;
          found = true;
        }
      }
    }

    if (!found) {
      // Boxed in on every side. Look straight up so the crosshair at least
      // leaves the block we can no longer mine.
      bestYaw = baseYaw;
      bestPitch = -89.0f;
    }

    this.lastEscapeAtMs = now;
    this.urgentReaim = false;
    JuiceAddons.LOGGER.debug("[Nuker] Escaping unmineable block at {}", crosshairPos);
    rotation.rotateToUrgent(bestYaw, bestPitch, AIM_SPEED);
  }

  private boolean isSelectable(ClientLevel level, LocalPlayer player, BlockPos pos) {
    return this.matches(level.getBlockState(pos))
        && player.isWithinBlockInteractionRange(pos, 0.0D);
  }

  private boolean isStillValid(ClientLevel level, LocalPlayer player, BlockPos pos, Vec3 point) {
    if (point == null || !this.isSelectable(level, player, pos)) {
      return false;
    }

    return this.isVisible(level, player, pos, point);
  }

  private void rememberIfBroken(ClientLevel level, BlockPos pos) {
    if (pos != null && !this.matches(level.getBlockState(pos))) {
      this.rememberTarget(pos);
    }
  }

  private void rememberTarget(BlockPos pos) {
    if (pos == null) {
      return;
    }

    long now = Util.getMillis();
    this.recentTargets.put(pos.immutable(), now);
    if (this.recentTargets.size() > MAX_RECENT_TARGETS) {
      this.recentTargets
          .entrySet()
          .removeIf(entry -> now - entry.getValue() >= RECENT_TARGET_COOLDOWN_MS);
    }
  }

  private boolean isRecentTarget(BlockPos pos) {
    Long time = this.recentTargets.get(pos);
    if (time == null) {
      return false;
    }

    if (Util.getMillis() - time >= RECENT_TARGET_COOLDOWN_MS) {
      this.recentTargets.remove(pos);
      return false;
    }

    return true;
  }

  private boolean matches(BlockState state) {
    Block mithrilA =
        BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:cyan_terracotta"));
    Block mithrilB = BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:gray_wool"));
    Block mithrilC =
        BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:dark_prismarine"));
    Block mithrilD =
        BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:prismarine_bricks"));
    Block mithrilE = BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:prismarine"));
    Block mithrilF =
        BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:light_blue_wool"));
    Block titanium =
        BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:polished_diorite"));
    return switch (this.blockType.get()) {
      case STONE -> state.is(Blocks.STONE);
      case STONEWITHCOBBLESTONE -> state.is(Blocks.STONE) || state.is(Blocks.COBBLESTONE);
      case MITHRIL ->
          state.is(mithrilA)
              || state.is(mithrilB)
              || state.is(mithrilC)
              || state.is(mithrilD)
              || state.is(mithrilE)
              || state.is(mithrilF);
      case MITHRILWITHTITANIUM ->
          state.is(mithrilA)
              || state.is(mithrilB)
              || state.is(mithrilC)
              || state.is(mithrilD)
              || state.is(mithrilE)
              || state.is(mithrilF)
              || state.is(titanium);
      case COALBLOCK -> state.is(Blocks.COAL_BLOCK);
      case IRONBLOCK -> state.is(Blocks.IRON_BLOCK);
      case GOLDBLOCK -> state.is(Blocks.GOLD_BLOCK);
      case DIAMONDBLOCK -> state.is(Blocks.DIAMOND_BLOCK);
      case EMERALDBLOCK -> state.is(Blocks.EMERALD_BLOCK);
      case REDSTONEBLOCK -> state.is(Blocks.REDSTONE_BLOCK);
      case LAPISBLOCK -> state.is(Blocks.LAPIS_BLOCK);
      case GEMSTONE -> GEMSTONE_BLOCKS.contains(state.getBlock());
    };
  }

  private AimTarget findTarget(ClientLevel level, LocalPlayer player) {
    Vec3 eye = player.getEyePosition();
    BlockPos center = BlockPos.containing(eye);
    int radius = Mth.ceil(this.range.get());

    List<Candidate> candidates = new ArrayList<>();
    BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    for (int dx = -radius; dx <= radius; dx++) {
      for (int dy = -radius; dy <= radius; dy++) {
        for (int dz = -radius; dz <= radius; dz++) {
          cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
          if (!level.isLoaded(cursor) || !this.isSelectable(level, player, cursor)) {
            continue;
          }

          float[] angles = RotationUtils.getRotation(eye, Vec3.atCenterOf(cursor));
          double yawDelta = Mth.wrapDegrees(angles[0] - player.getYRot());
          double pitchDelta = angles[1] - player.getXRot();
          double angle = Math.sqrt(yawDelta * yawDelta + pitchDelta * pitchDelta);

          // A little jitter breaks ties between equally good blocks.
          // Blocks mined recently get a soft penalty, so even if the
          // server keeps or regenerates them we do not repeat the
          // exact same order.
          double score =
              angle
                  + ThreadLocalRandom.current()
                      .nextDouble(-ANGLE_JITTER_DEGREES, ANGLE_JITTER_DEGREES);
          if (this.isRecentTarget(cursor)) {
            score += RECENT_TARGET_PENALTY_DEGREES;
          }

          candidates.add(new Candidate(cursor.immutable(), score, cursor.distToCenterSqr(eye)));
        }
      }
    }

    // Prefer the smallest view change over raw distance. Otherwise the next
    // block after a break could be a slightly closer one behind the player,
    // forcing a full spin instead of mining the block next to the old one.
    candidates.sort(
        Comparator.comparingDouble(Candidate::score).thenComparingDouble(Candidate::distanceSqr));

    int checked = Math.min(candidates.size(), MAX_CANDIDATES_PER_TICK);
    for (int index = 0; index < checked; index++) {
      Candidate candidate = candidates.get(index);
      Vec3 point = this.findVisiblePoint(level, player, candidate.pos(), eye);
      if (point != null) {
        return new AimTarget(candidate.pos(), point);
      }
    }

    return null;
  }

  /**
   * Finds a point on a face that the eye can actually see. Only points inside a face are sampled: a
   * block that is only visible through a diagonal seam between its neighbours has no such point and
   * is skipped.
   */
  private Vec3 findVisiblePoint(ClientLevel level, LocalPlayer player, BlockPos pos, Vec3 eye) {
    Vec3 center = Vec3.atCenterOf(pos);
    BlockHitResult centerHit = this.clip(level, player, eye, center);

    if (centerHit.getType() == HitResult.Type.BLOCK
        && centerHit.getBlockPos().equals(pos)
        && this.inReach(player, eye, centerHit.getLocation())) {
      return this.randomPointOnVisibleFace(
          level, player, pos, eye, centerHit.getDirection(), centerHit.getLocation());
    }

    for (Direction face : Direction.values()) {
      Vec3 faceCenter = faceCenter(pos, face);
      Vec3 toEye = eye.subtract(faceCenter);
      double facing =
          toEye.x * face.getStepX() + toEye.y * face.getStepY() + toEye.z * face.getStepZ();
      if (facing <= 0.0D) {
        continue;
      }

      Vec3 faceMiddle = pointOnFace(pos, face, 0.5D, 0.5D);
      if (this.isVisible(level, player, pos, faceMiddle)) {
        return this.randomPointOnVisibleFace(level, player, pos, eye, face, faceMiddle);
      }

      for (int sample = 0; sample < FACE_SAMPLES; sample++) {
        Vec3 point = this.randomPointOnFace(pos, face);
        if (this.isVisible(level, player, pos, point)) {
          return point;
        }
      }
    }

    return null;
  }

  private Vec3 randomPointOnVisibleFace(
      ClientLevel level,
      LocalPlayer player,
      BlockPos pos,
      Vec3 eye,
      Direction face,
      Vec3 fallback) {
    for (int sample = 0; sample < FACE_SAMPLES; sample++) {
      Vec3 point = this.randomPointOnFace(pos, face);
      if (this.isVisible(level, player, pos, point)) {
        return point;
      }
    }

    return fallback;
  }

  private boolean isVisible(ClientLevel level, LocalPlayer player, BlockPos pos, Vec3 point) {
    Vec3 eye = player.getEyePosition();
    if (!this.inReach(player, eye, point)) {
      return false;
    }

    BlockHitResult hit = this.clip(level, player, eye, point);
    return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos);
  }

  /**
   * True when the crosshair can actually reach {@code point}. Vanilla filters its pick result by
   * {@code blockInteractionRange}, so a point beyond that can never be under the crosshair even
   * though an unrestricted ray trace would see it.
   */
  private boolean inReach(LocalPlayer player, Vec3 eye, Vec3 point) {
    return point.closerThan(eye, player.blockInteractionRange());
  }

  private BlockHitResult clip(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 to) {
    return level.clip(
        new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
  }

  private Vec3 randomPointOnFace(BlockPos pos, Direction face) {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    double u = FACE_INSET + random.nextDouble() * (1.0D - FACE_INSET * 2.0D);
    double v = FACE_INSET + random.nextDouble() * (1.0D - FACE_INSET * 2.0D);
    return pointOnFace(pos, face, u, v);
  }

  enum BlockType implements EnumDisplayName {
    STONE("Stone"),
    STONEWITHCOBBLESTONE("Stone With Cobblestone"),
    MITHRIL("Mithril"),
    MITHRILWITHTITANIUM("Mithril With Titanium"),
    COALBLOCK("Coal Block"),
    IRONBLOCK("Iron Block"),
    GOLDBLOCK("Gold Block"),
    DIAMONDBLOCK("Diamond Block"),
    EMERALDBLOCK("Emerald Block"),
    REDSTONEBLOCK("Redstone Block"),
    LAPISBLOCK("Lapis Block"),
    GEMSTONE("Gemstone");

    @Getter private final String name;

    BlockType(String name) {
      this.name = name;
    }

    @Override
    public String displayName() {
      return this.name;
    }
  }

  private record Candidate(BlockPos pos, double score, double distanceSqr) {}

  private record AimTarget(BlockPos pos, Vec3 point) {}
}
