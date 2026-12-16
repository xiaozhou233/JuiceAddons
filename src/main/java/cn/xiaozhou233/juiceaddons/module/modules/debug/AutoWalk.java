package cn.xiaozhou233.juiceaddons.module.modules.debug;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.ModuleManager;
import cn.xiaozhou233.juiceaddons.module.modules.debug.PathFinding;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.module.setting.NumberSetting;
import cn.xiaozhou233.juiceaddons.pathfinding.PathPlanner;
import cn.xiaozhou233.juiceaddons.pathfinding.PathRequest;
import cn.xiaozhou233.juiceaddons.pathfinding.PathResult;
import cn.xiaozhou233.juiceaddons.pathfinding.PathSettings;
import cn.xiaozhou233.juiceaddons.pathfinding.PathStatus;
import cn.xiaozhou233.juiceaddons.pathfinding.Pathfinding;
import cn.xiaozhou233.juiceaddons.util.Lang;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import cn.xiaozhou233.juiceaddons.util.RotationManager;
import cn.xiaozhou233.juiceaddons.util.RotationUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Follows a path produced by the public pathfinding API.
 *
 * <p>The module drives the vanilla forward/jump/sprint key states and steers the view through {@link
 * RotationManager}. It only follows the known part of a path; a {@link PathStatus#PARTIAL} result is
 * followed up to its frontier (or the closest reachable node) and then paused until the path
 * extends.
 */
@Environment(EnvType.CLIENT)
public class AutoWalk extends Module {

  /** Public walker state for other modules. */
  public enum State {
    IDLE,
    SEARCHING,
    WALKING,
    WAITING,
    PAUSED,
    ARRIVED,
    NO_PATH,
    CANCELLED
  }

  /** Immutable snapshot returned by {@link #status()}. */
  public record Status(
      State state,
      BlockPos target,
      BlockPos goal,
      double remainingDistance,
      String detail) {}

  /** Receives a callback whenever the public state or target changes. */
  @FunctionalInterface
  public interface StatusListener {
    void onStatusChanged(Status status);
  }

  private static final long NO_PATH_MESSAGE_COOLDOWN_MS = 5_000L;
  private static final double PROGRESS_EPSILON_SQR = 0.01D;
  private static final int MAX_STUCK_ATTEMPTS = 3;
  private static final float AIM_DEADZONE_DEGREES = 4.0F;
  private static final float AIM_RETARGET_DEGREES = 10.0F;
  private static final float AIM_LARGE_ERROR_DEGREES = 30.0F;
  private static final float AIM_HUMANIZED_DEGREES = 20.0F;
  private static final long AIM_INTERVAL_MS = 120L;
  private static final long AIM_INTERVAL_JITTER_MS = 40L;
  private static final float AIM_SNAP_DEGREES = 70.0F;
  private static final float AIM_MAX_PITCH_DEGREES = 60.0F;
  private static final double STRAFE_START_DISTANCE = 0.35D;
  private static final double STRAFE_STOP_DISTANCE = 0.2D;
  private static final float SPRINT_START_DEGREES = 7.0F;
  private static final float SPRINT_STOP_DEGREES = 13.0F;

  private static AutoWalk instance;

  private final RotationManager rotationManager = JuiceAddons.getRotationManager();

  private BlockPos target;
  private PathRequest request;
  private PathSettings requestSettings;
  private PathResult lastResult;
  private final List<StatusListener> listeners = new ArrayList<>();
  private State notifiedState;
  private BlockPos notifiedTarget;

  private boolean arrived;
  private boolean cancelled;
  private boolean waiting;
  private boolean waitNotified;
  private boolean worldChangeDisable;
  private boolean inputOwned;
  private boolean previousUp;
  private boolean previousJump;
  private boolean previousSprint;
  private boolean previousLeft;
  private boolean previousRight;
  private boolean rotationOwned;
  private boolean sprintActive;
  private boolean hasCommandedAim;
  private float commandedYaw;
  private float commandedPitch;
  private int strafe;
  private long lastAimAt;

  private int jumpTicks;
  private int stuckAttempts;
  private Vec3 lastProgressPos;
  private long lastProgressAt;
  private long lastRequestCreatedAt;
  private long lastNoPathMessageAt;

  private final NumberSetting lookAhead =
      addSetting(
          NumberSetting.decimal(
              "lookAhead",
              "Look Ahead",
              "Distance ahead on the path used as the aiming point.",
              "Movement",
              3.0D,
              1.0D,
              4.0D,
              0.1D));

  private final NumberSetting arriveDistance =
      addSetting(
          NumberSetting.decimal(
              "arriveDistance",
              "Arrive Distance",
              "Stop when the target is this close.",
              "Movement",
              0.8D,
              0.3D,
              2.0D,
              0.1D));

  private final NumberSetting rotationSpeed =
      addSetting(
          NumberSetting.decimal(
              "rotationSpeed",
              "Rotation Speed",
              "RotationManager speed multiplier.",
              "Movement",
              1.0D,
              0.2D,
              3.0D,
              0.1D));

  private final BooleanSetting smoothRotation =
      addSetting(
          new BooleanSetting(
              "smoothRotation",
              "Aim Smoothing",
              "Filter the aim target to reduce camera jitter.",
              "Movement",
              true));

  private final NumberSetting yawTolerance =
      addSetting(
          NumberSetting.decimal(
              "yawTolerance",
              "Yaw Tolerance",
              "Move only when the view is within this many degrees of the path.",
              "Movement",
              35.0D,
              10.0D,
              60.0D,
              5.0D));

  private final BooleanSetting sprint =
      addSetting(
          new BooleanSetting(
              "sprint",
              "Sprint",
              "Sprint when the path is straight and aligned.",
              "Movement",
              true));

  private final BooleanSetting jump =
      addSetting(
          new BooleanSetting(
              "jump", "Jump", "Jump when the path steps up.", "Movement", true));

  private final BooleanSetting cancelOnManualInput =
      addSetting(
          new BooleanSetting(
              "cancelOnManualInput",
              "Cancel On Manual Input",
              "Stop auto-walking when S or sneak is pressed.",
              "Safety",
              true));

  private final BooleanSetting syncRenderer =
      addSetting(
          new BooleanSetting(
              "syncRenderer",
              "Sync Path Renderer",
              "Show the AutoWalk target in the PathFinding renderer.",
              "Display",
              true));

  private final BooleanSetting autoDisabled =
      addSetting(
          new BooleanSetting(
              "autoDisabled",
              "Auto Disabled",
              "Disable the module when the world changes.",
              "Safety",
              true));

  private final NumberSetting stuckTimeout =
      addSetting(
          NumberSetting.integer(
              "stuckTimeout",
              "Stuck Timeout",
              "Milliseconds without progress before trying to recover.",
              "Safety",
              1000,
              200,
              5000));

  private final NumberSetting terrainRefresh =
      addSetting(
          NumberSetting.integer(
              "terrainRefresh",
              "Terrain Refresh",
              "Rebuild the path request every N ms to pick up block changes. 0 disables.",
              "Safety",
              0,
              0,
              10000));

  public AutoWalk() {
    super(
        "AutoWalk",
        "Walks along a computed path to a target using RotationManager.",
        ModuleCategory.DEBUG,
        false);

    instance = this;

    ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> this.onWorldChange());
  }

  public static AutoWalk get() {
    return instance;
  }

  /**
   * Starts walking to {@code target} and enables the module. Must be called on the client thread.
   * When {@code Sync Path Renderer} is enabled, the target is also given to the PathFinding
   * renderer.
   */
  public void start(BlockPos target) {
    this.setTarget(target);
    this.setEnabled(true);

    if (this.target != null && this.syncRenderer.get()) {
      PathPlanner.get().setTarget(this.target);
      ModuleManager.setEnabled(PathFinding.class, true);
    }
  }

  /** Clears the target and stops moving, leaving the module enabled. */
  public void clearTarget() {
    this.target = null;
    this.arrived = false;
    this.cancelled = false;
    this.waiting = false;
    this.lastResult = null;
    this.stopWalking();

    if (this.syncRenderer.get()) {
      PathPlanner.get().clearTarget();
    }
  }

  /** Clears the target and disables the module. */
  public void stop() {
    this.clearTarget();
    this.setEnabled(false);
  }

  /** Replaces the target of an already running walker without emitting another enable message. */
  private void setTarget(BlockPos target) {
    this.target = target == null ? null : target.immutable();
    this.arrived = false;
    this.cancelled = false;
    this.waiting = false;
    this.waitNotified = false;
    this.stuckAttempts = 0;
    this.lastResult = null;
    this.lastProgressPos = null;
    this.lastProgressAt = System.currentTimeMillis();
    this.stopWalking();
  }

  public BlockPos getTarget() {
    return this.target;
  }

  /** True while a target is set and the walker has not arrived or been cancelled. */
  public boolean isActive() {
    return this.isEnabled() && this.target != null && !this.arrived && !this.cancelled;
  }

  /** Immutable snapshot of the public walker state. */
  public Status status() {
    State state;
    String detail = "";

    if (!this.isEnabled() || this.target == null) {
      state = State.IDLE;
    } else if (this.arrived) {
      state = State.ARRIVED;
    } else if (this.cancelled) {
      state = State.CANCELLED;
    } else if (this.request == null) {
      state = State.SEARCHING;
    } else {
      PathStatus pathStatus = this.request.getStatus();
      detail = pathStatus.name();

      if (pathStatus == PathStatus.NO_PATH
          || pathStatus == PathStatus.NO_TARGET
          || pathStatus == PathStatus.OUTSIDE
          || pathStatus == PathStatus.TOO_FAR) {
        state = State.NO_PATH;
      } else if (pathStatus == PathStatus.SEARCHING || pathStatus == PathStatus.IDLE) {
        state = State.SEARCHING;
      } else if (this.inputOwned) {
        state = State.WALKING;
      } else if (this.waiting) {
        state = State.WAITING;
      } else {
        state = State.PAUSED;
      }
    }

    BlockPos goal = this.lastResult != null ? this.lastResult.goal() : this.target;
    double remainingDistance = Double.NaN;
    LocalPlayer player = this.mc().player;

    if (player != null) {
      if (this.lastResult != null && !this.lastResult.waypoints().isEmpty()) {
        List<Vec3> waypoints = this.lastResult.waypoints();
        remainingDistance = player.position().distanceTo(waypoints.get(waypoints.size() - 1));
      } else if (this.target != null) {
        remainingDistance = player.position().distanceTo(Vec3.atBottomCenterOf(this.target));
      }
    }

    return new Status(state, this.target, goal, remainingDistance, detail);
  }

  /** Adds a listener notified when the public state or target changes. */
  public void addStatusListener(StatusListener listener) {
    if (listener != null && !this.listeners.contains(listener)) {
      this.listeners.add(listener);

      try {
        listener.onStatusChanged(this.status());
      } catch (Exception exception) {
        JuiceAddons.LOGGER.error("AutoWalk status listener threw", exception);
      }
    }
  }

  public void removeStatusListener(StatusListener listener) {
    this.listeners.remove(listener);
  }

  private void publishStatus() {
    Status status = this.status();

    if (status.state() == this.notifiedState
        && Objects.equals(status.target(), this.notifiedTarget)) {
      return;
    }

    this.notifiedState = status.state();
    this.notifiedTarget = status.target();

    for (StatusListener listener : List.copyOf(this.listeners)) {
      try {
        listener.onStatusChanged(status);
      } catch (Exception exception) {
        JuiceAddons.LOGGER.error("AutoWalk status listener threw", exception);
      }
    }
  }

  @Override
  public void tick() {
    this.tickInternal();
    this.publishStatus();
  }

  private void tickInternal() {
    if (!this.isEnabled()) {
      this.releaseInput();
      return;
    }

    Minecraft minecraft = this.mc();
    LocalPlayer player = minecraft.player;

    if (player == null || minecraft.level == null || minecraft.gameMode == null) {
      this.stopWalking();
      return;
    }

    if (RotationManager.isContainerScreen(minecraft.gui.screen())) {
      this.pauseWalking();
      return;
    }

    if (player.isPassenger()
        || player.getAbilities().flying
        || player.isFallFlying()
        || player.isDeadOrDying()
        || player.isSleeping()
        || player.isSpectator()
        || player.isInWater()
        || player.isInLava()) {
      this.pauseWalking();
      return;
    }

    if (this.target == null || this.cancelled || this.arrived) {
      this.releaseInput();
      this.closeRequest();
      return;
    }

    if (this.cancelOnManualInput.get() && this.hasManualMovementInput()) {
      this.cancelled = true;
      this.stopWalking();
      this.sendMessage(
          "msg.autowalk.manual_input", "[AutoWalk] Manual input detected; stopped.");
      return;
    }

    PathSettings settings = this.pathSettings();
    long now = System.currentTimeMillis();

    if (this.request == null
        || !settings.equals(this.requestSettings)
        || !this.target.equals(this.request.getTarget())) {
      this.recreateRequest(settings, now);
    }

    if (this.request == null) {
      return;
    }

    int refreshMs = (int) Math.round(this.terrainRefresh.get());
    if (refreshMs > 0 && now - this.lastRequestCreatedAt >= refreshMs) {
      this.recreateRequest(settings, now);
      if (this.request == null) {
        return;
      }
    }

    PathResult result = this.request.tick();
    this.lastResult = result;
    if (!this.handleResult(player, result, now)) {
      return;
    }

    AimTarget aim = this.computeAimTarget(player, result.waypoints());
    if (aim == null) {
      this.pauseWalking();
      return;
    }

    Vec3 eye = player.getEyePosition();
    float desiredYaw = (float) Math.toDegrees(Math.atan2(-aim.tangentX(), aim.tangentZ()));
    float[] lookRotation =
        RotationUtils.getRotation(eye, aim.point().add(0.0D, 1.5D, 0.0D));
    float desiredPitch =
        Mth.clamp(lookRotation[1], -AIM_MAX_PITCH_DEGREES, AIM_MAX_PITCH_DEGREES);

    if (!this.hasCommandedAim) {
      this.commandedYaw = player.getYRot();
      this.commandedPitch = player.getXRot();
      this.hasCommandedAim = true;
    }

    // Command a rate-limited angle instead of the raw path angle. The view
    // follows the path tangent smoothly and never chases the player's lateral
    // offset, which is corrected by strafing below.
    float turnGain = this.smoothRotation.get() ? 0.3F : 0.5F;
    float maxTurnStep = this.smoothRotation.get() ? 4.0F : 6.0F;
    float maxPitchStep = this.smoothRotation.get() ? 2.0F : 3.0F;

    float desiredDelta = Mth.wrapDegrees(desiredYaw - this.commandedYaw);
    if (Math.abs(desiredDelta) >= AIM_SNAP_DEGREES) {
      this.commandedYaw = desiredYaw;
    } else {
      this.commandedYaw =
          Mth.wrapDegrees(
              this.commandedYaw
                  + Mth.clamp(desiredDelta * turnGain, -maxTurnStep, maxTurnStep));
    }

    this.commandedPitch =
        Mth.clamp(
            this.commandedPitch
                + Mth.clamp(
                    (desiredPitch - this.commandedPitch) * turnGain,
                    -maxPitchStep,
                    maxPitchStep),
            -90.0F,
            90.0F);

    float aimError = Math.abs(Mth.wrapDegrees(this.commandedYaw - player.getYRot()));
    boolean largeError = aimError > AIM_LARGE_ERROR_DEGREES;
    long interval =
        AIM_INTERVAL_MS
            + (long) (ThreadLocalRandom.current().nextDouble() * AIM_INTERVAL_JITTER_MS);
    boolean due = largeError || now - this.lastAimAt >= interval;

    if (aimError > AIM_DEADZONE_DEGREES
        && due
        && (!this.rotationManager.isRotating()
            || Math.abs(Mth.wrapDegrees(this.commandedYaw - this.rotationManager.getTargetYaw()))
                > AIM_RETARGET_DEGREES)) {
      float speed = this.rotationSpeed.get().floatValue();

      if (aimError <= AIM_HUMANIZED_DEGREES) {
        // Small corrections use the humanized aim: a short reaction delay and
        // a tiny tremor make the view look hand-driven instead of a locked
        // tween. Larger corrections stay urgent so corners are not sluggish.
        this.rotationManager.rotateTo(this.commandedYaw, this.commandedPitch, speed);
      } else {
        this.rotationManager.rotateToUrgent(this.commandedYaw, this.commandedPitch, speed);
      }

      this.lastAimAt = now;
      this.rotationOwned = true;
    }

    if (this.rotationOwned && !this.rotationManager.isRotating()) {
      this.rotationOwned = false;
    }

    float pathError = Math.abs(Mth.wrapDegrees(desiredYaw - player.getYRot()));

    if (pathError > this.yawTolerance.get()) {
      this.releaseInput();
      this.lastProgressPos = player.position();
      this.lastProgressAt = now;
      return;
    }

    // Correct a lateral offset with A/D while the view keeps following the
    // path. Steer by yawing towards a converging point would cross the path
    // and oscillate left/right.
    double lateral = aim.lateral();

    if (lateral > STRAFE_START_DISTANCE) {
      this.strafe = 1;
    } else if (lateral < -STRAFE_START_DISTANCE) {
      this.strafe = -1;
    } else if (Math.abs(lateral) < STRAFE_STOP_DISTANCE) {
      this.strafe = 0;
    }

    boolean wantsSprint = this.sprint.get() && this.shouldSprint(player, result);

    if (this.sprintActive) {
      if (!wantsSprint || pathError > SPRINT_STOP_DEGREES) {
        this.sprintActive = false;
      }
    } else if (wantsSprint && pathError < SPRINT_START_DEGREES) {
      this.sprintActive = true;
    }

    if (this.jump.get()
        && player.onGround()
        && this.jumpTicks <= 0
        && this.needsJump(player, result.waypoints())) {
      this.jumpTicks = 2;
    }

    boolean jumping = this.jumpTicks > 0;
    if (this.jumpTicks > 0) {
      this.jumpTicks--;
    }

    this.pressKeys(
        true, jumping, this.sprintActive, this.strafe < 0, this.strafe > 0);
    this.trackProgress(player, now);
  }

  @Override
  protected void onEnable() {
    this.arrived = false;
    this.cancelled = false;
    this.stuckAttempts = 0;
    this.lastProgressPos = null;
    this.lastProgressAt = System.currentTimeMillis();
    this.closeRequest();

    if (this.target == null) {
      this.sendMessage("msg.autowalk.no_target", "[AutoWalk] No target. Use /ja walk <x> <y> <z>.");
    } else {
      this.sendMessage("msg.autowalk.enabled", "[AutoWalk] Enabled.");
    }
  }

  @Override
  protected void onDisable() {
    this.stopWalking();

    if (this.worldChangeDisable) {
      this.sendMessage("msg.autowalk.world_change", "[AutoWalk] World changed; disabled.");
    } else {
      this.sendMessage("msg.autowalk.disabled", "[AutoWalk] Disabled.");
    }
  }

  private void onWorldChange() {
    this.stopWalking();
    this.target = null;
    this.arrived = false;
    this.cancelled = false;

    if (this.isEnabled() && this.autoDisabled.get()) {
      this.worldChangeDisable = true;
      try {
        this.setEnabled(false);
      } finally {
        this.worldChangeDisable = false;
      }
    } else if (this.isEnabled()) {
      this.sendMessage(
          "msg.autowalk.world_change_cleared", "[AutoWalk] World changed; target cleared.");
    }
  }

  private PathSettings pathSettings() {
    PathFinding pathFinding = ModuleManager.getModule(PathFinding.class);
    return pathFinding == null ? PathSettings.defaults() : pathFinding.settingsSnapshot();
  }

  private void recreateRequest(PathSettings settings, long now) {
    if (this.target == null) {
      this.closeRequest();
      return;
    }

    this.closeRequest();
    this.request = Pathfinding.request(this.target, settings);
    this.requestSettings = settings;
    this.lastRequestCreatedAt = now;
    this.waiting = false;
    this.waitNotified = false;
    this.lastResult = null;
    this.lastProgressPos = null;
    this.lastProgressAt = now;
  }

  private void closeRequest() {
    if (this.request != null) {
      this.request.close();
      this.request = null;
    }

    this.requestSettings = null;
  }

  private boolean handleResult(LocalPlayer player, PathResult result, long now) {
    PathStatus status = result.status();

    if (status == PathStatus.READY && this.atGoal(player, result)) {
      this.arrived = true;
      this.stopWalking();
      this.sendMessage("msg.autowalk.arrived", "[AutoWalk] Arrived.");
      return false;
    }

    if (status == PathStatus.NO_PATH
        || status == PathStatus.NO_TARGET
        || status == PathStatus.OUTSIDE
        || status == PathStatus.TOO_FAR) {
      this.pauseWalking();
      this.maybeNoPathMessage(status, now);
      return false;
    }

    if (!result.hasPath()) {
      this.pauseWalking();
      return false;
    }

    if ((status == PathStatus.PARTIAL || status == PathStatus.SEARCHING)
        && this.atLastWaypoint(player, result)) {
      // The known part ends here. Keep the request alive so chunks can load
      // (or the best-effort search can make progress) and extend the path.
      this.waiting = true;

      if (!this.waitNotified) {
        this.waitNotified = true;
        this.sendMessage(
            "msg.autowalk.waiting",
            "[AutoWalk] Path ends at the closest known point; waiting for it to extend.");
      }
      this.pauseWalking();
      return false;
    }

    this.waiting = false;
    this.waitNotified = false;
    return true;
  }

  private void maybeNoPathMessage(PathStatus status, long now) {
    if (now - this.lastNoPathMessageAt < NO_PATH_MESSAGE_COOLDOWN_MS) {
      return;
    }

    this.lastNoPathMessageAt = now;

    switch (status) {
      case NO_PATH -> this.sendMessage("msg.autowalk.no_path", "[AutoWalk] No path found.");
      case TOO_FAR -> this.sendMessage("msg.autowalk.too_far", "[AutoWalk] Target is too far.");
      default ->
          this.sendMessage(
              "msg.autowalk.target_invalid", "[AutoWalk] Target is not reachable.");
    }
  }

  /**
   * Projects the player onto the path and walks {@code lookAhead} blocks along it. Starting from
   * the projection instead of {@code waypoints[0]} keeps the aim point stable while the planner's
   * start node (and Theta* shortcuts) change every tick.
   */
  /**
   * Finds the path projection and the tangent {@code lookAhead} blocks along the path.
   *
   * <p>The camera follows the tangent, not the direction from the player to a point on the path.
   * Those differ when the player is slightly off-path: steering at a converging point makes the
   * player cross the path and oscillate, while the tangent keeps the view stable and lets the
   * strafe correction handle the lateral offset.
   */
  private AimTarget computeAimTarget(LocalPlayer player, List<Vec3> waypoints) {
    if (waypoints.size() < 2) {
      return null;
    }

    Vec3 playerPos = player.position();
    double look = Math.max(0.1D, this.lookAhead.get());

    int bestSegment = 0;
    double bestDistance = Double.MAX_VALUE;
    Vec3 projection = waypoints.get(0);

    for (int index = 0; index + 1 < waypoints.size(); index++) {
      Vec3 from = waypoints.get(index);
      Vec3 to = waypoints.get(index + 1);
      double dx = to.x - from.x;
      double dz = to.z - from.z;
      double lengthSqr = dx * dx + dz * dz;
      double t =
          lengthSqr <= 1.0E-6D
              ? 0.0D
              : Math.max(
                  0.0D,
                  Math.min(
                      1.0D,
                      ((playerPos.x - from.x) * dx + (playerPos.z - from.z) * dz) / lengthSqr));
      Vec3 point = new Vec3(from.x + dx * t, from.y + (to.y - from.y) * t, from.z + dz * t);

      double offsetX = point.x - playerPos.x;
      double offsetY = point.y - playerPos.y;
      double offsetZ = point.z - playerPos.z;
      double distance = offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ;

      if (distance < bestDistance) {
        bestDistance = distance;
        bestSegment = index;
        projection = point;
      }
    }

    double remaining = look;
    Vec3 previous = projection;
    Vec3 aim = null;

    for (int index = bestSegment + 1; index < waypoints.size(); index++) {
      Vec3 next = waypoints.get(index);
      double segment = horizontalDistance(previous, next);

      if (segment <= 1.0E-6D) {
        previous = next;
        continue;
      }

      if (segment >= remaining) {
        aim = previous.add(next.subtract(previous).scale(remaining / segment));
        break;
      }

      remaining -= segment;
      previous = next;
    }

    if (aim == null) {
      aim = previous;
    }

    double tangentX = aim.x - projection.x;
    double tangentZ = aim.z - projection.z;
    double length = Math.sqrt(tangentX * tangentX + tangentZ * tangentZ);

    if (length <= 1.0E-4D) {
      Vec3 from = waypoints.get(bestSegment);
      Vec3 to = waypoints.get(Math.min(bestSegment + 1, waypoints.size() - 1));
      tangentX = to.x - from.x;
      tangentZ = to.z - from.z;
      length = Math.sqrt(tangentX * tangentX + tangentZ * tangentZ);

      if (length <= 1.0E-4D) {
        return null;
      }
    }

    tangentX /= length;
    tangentZ /= length;

    double leftX = tangentZ;
    double leftZ = -tangentX;
    double offsetX = playerPos.x - projection.x;
    double offsetZ = playerPos.z - projection.z;
    double lateral = offsetX * leftX + offsetZ * leftZ;

    return new AimTarget(aim, tangentX, tangentZ, lateral);
  }

  private record AimTarget(Vec3 point, double tangentX, double tangentZ, double lateral) {}

  private static double horizontalDistance(Vec3 from, Vec3 to) {
    double dx = to.x - from.x;
    double dz = to.z - from.z;
    return Math.sqrt(dx * dx + dz * dz);
  }

  private boolean atGoal(LocalPlayer player, PathResult result) {
    if (!result.waypoints().isEmpty()) {
      Vec3 last = result.waypoints().get(result.waypoints().size() - 1);
      return player.position().distanceToSqr(last) <= squared(this.arriveDistance.get());
    }

    BlockPos goal = result.goal();
    if (goal == null) {
      return false;
    }

    return player.position().distanceToSqr(Vec3.atBottomCenterOf(goal))
        <= squared(this.arriveDistance.get());
  }

  private boolean atLastWaypoint(LocalPlayer player, PathResult result) {
    if (result.waypoints().isEmpty()) {
      return false;
    }

    Vec3 last = result.waypoints().get(result.waypoints().size() - 1);
    return player.position().distanceToSqr(last) <= squared(this.arriveDistance.get());
  }

  private boolean shouldSprint(LocalPlayer player, PathResult result) {
    if (player.horizontalCollision || result.waypoints().size() < 2) {
      return false;
    }

    Vec3 last = result.waypoints().get(result.waypoints().size() - 1);
    return player.position().distanceToSqr(last) > 9.0D;
  }

  private boolean needsJump(LocalPlayer player, List<Vec3> waypoints) {
    for (Vec3 point : waypoints) {
      double dx = point.x - player.getX();
      double dz = point.z - player.getZ();

      if (dx * dx + dz * dz > 3.24D) {
        continue;
      }

      if (point.y > player.getY() + 0.6D) {
        return true;
      }
    }

    return false;
  }

  private void trackProgress(LocalPlayer player, long now) {
    Vec3 position = player.position();

    if (this.lastProgressPos == null) {
      this.lastProgressPos = position;
      this.lastProgressAt = now;
      return;
    }

    double dx = position.x - this.lastProgressPos.x;
    double dz = position.z - this.lastProgressPos.z;

    if (dx * dx + dz * dz > PROGRESS_EPSILON_SQR) {
      this.lastProgressPos = position;
      this.lastProgressAt = now;
      this.stuckAttempts = 0;
      return;
    }

    if (now - this.lastProgressAt < Math.round(this.stuckTimeout.get())) {
      return;
    }

    this.handleStuck(player, now);
  }

  private void handleStuck(LocalPlayer player, long now) {
    int attempts = this.stuckAttempts;

    if (this.jump.get() && attempts == 0 && player.onGround() && this.jumpTicks <= 0) {
      // The planned jump can miss on a corner. Try one manual jump first,
      // then fall back to replanning instead of bunny-hopping forever.
      this.stuckAttempts = 1;
      this.jumpTicks = 2;
      this.lastProgressAt = now;
      this.lastProgressPos = player.position();
      return;
    }

    if (attempts < MAX_STUCK_ATTEMPTS) {
      this.stuckAttempts = attempts + 1;
      PathSettings settings =
          this.requestSettings == null ? this.pathSettings() : this.requestSettings;
      this.recreateRequest(settings, now);
      this.lastProgressAt = now;
      this.lastProgressPos = player.position();
      return;
    }

    this.cancelled = true;
    this.stopWalking();
    this.sendMessage("msg.autowalk.stuck", "[AutoWalk] Stuck; stopped.");
  }

  private boolean hasManualMovementInput() {
    Options options = this.mc().options;

    // Left/right are injected for lateral correction, so only S and sneak
    // count as manual movement input here.
    return options.keyDown.isDown() || options.keyShift.isDown();
  }

  private void pressKeys(
      boolean forward, boolean jump, boolean sprint, boolean left, boolean right) {
    Options options = this.mc().options;

    if (!this.inputOwned) {
      this.previousUp = options.keyUp.isDown();
      this.previousJump = options.keyJump.isDown();
      this.previousSprint = options.keySprint.isDown();
      this.previousLeft = options.keyLeft.isDown();
      this.previousRight = options.keyRight.isDown();
      this.inputOwned = true;
    }

    options.keyUp.setDown(forward);
    options.keyJump.setDown(jump);
    options.keySprint.setDown(sprint);
    options.keyLeft.setDown(left);
    options.keyRight.setDown(right);
  }

  private void releaseInput() {
    if (!this.inputOwned) {
      return;
    }

    Options options = this.mc().options;
    options.keyUp.setDown(this.previousUp);
    options.keyJump.setDown(this.previousJump);
    options.keySprint.setDown(this.previousSprint);
    options.keyLeft.setDown(this.previousLeft);
    options.keyRight.setDown(this.previousRight);
    this.inputOwned = false;
  }

  private void pauseWalking() {
    this.releaseInput();

    if (this.rotationOwned) {
      if (this.rotationManager.isRotating()) {
        this.rotationManager.stop();
      }
      this.rotationOwned = false;
    }

    this.jumpTicks = 0;
    this.sprintActive = false;
    this.hasCommandedAim = false;
    this.strafe = 0;
    this.lastAimAt = 0L;
    this.lastProgressPos = null;
    this.lastProgressAt = System.currentTimeMillis();
  }

  private void stopWalking() {
    this.pauseWalking();
    this.closeRequest();
    this.stuckAttempts = 0;
    this.waiting = false;
    this.waitNotified = false;
    this.lastResult = null;
    this.lastProgressPos = null;
    this.lastProgressAt = System.currentTimeMillis();
  }

  private void sendMessage(String key, String fallback) {
    LocalPlayer player = this.mc().player;
    if (player == null) {
      return;
    }

    player.sendSystemMessage(Component.literal(Prefix.PREFIX + Lang.tr(key, fallback)));
  }

  private static double squared(double value) {
    return value * value;
  }
}
