package cn.xiaozhou233.juiceaddons.module.modules.macro;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.ModuleManager;
import cn.xiaozhou233.juiceaddons.module.modules.debug.PathFinding;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.module.setting.NumberSetting;
import cn.xiaozhou233.juiceaddons.pathfinding.PathRequest;
import cn.xiaozhou233.juiceaddons.pathfinding.PathResult;
import cn.xiaozhou233.juiceaddons.pathfinding.PathSettings;
import cn.xiaozhou233.juiceaddons.pathfinding.PathStatus;
import cn.xiaozhou233.juiceaddons.pathfinding.Pathfinding;
import cn.xiaozhou233.juiceaddons.util.Lang;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import cn.xiaozhou233.juiceaddons.util.RotationManager;
import cn.xiaozhou233.juiceaddons.util.RotationUtils;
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

import java.util.List;

/**
 * Follows a path produced by the public pathfinding API.
 *
 * <p>The module sets the vanilla forward/jump/sprint key states while active
 * and drives the view through {@link RotationManager}. It only follows the
 * known, loaded part of a path; a PARTIAL result is followed up to its frontier
 * and then paused until chunks load and the path extends.</p>
 */
@Environment(EnvType.CLIENT)
public class PathWalker extends Module {

    private static final long NO_PATH_MESSAGE_COOLDOWN_MS = 5_000L;
    private static final double PROGRESS_EPSILON_SQR = 0.01D;
    private static final float AIM_DEADZONE_DEGREES = 4.0F;
    private static final float AIM_RETARGET_DEGREES = 12.0F;
    private static final float AIM_NORMAL_SMOOTHING = 0.6F;
    private static final float AIM_EXTRA_SMOOTHING = 0.3F;
    private static final float AIM_SHARP_TURN_DEGREES = 45.0F;
    private static final float AIM_PITCH_SMOOTHING = 0.35F;
    private static final float SPRINT_START_DEGREES = 7.0F;
    private static final float SPRINT_STOP_DEGREES = 13.0F;

    private static PathWalker instance;

    private final RotationManager rotationManager = JuiceAddons.getRotationManager();

    private BlockPos target;
    private PathRequest request;
    private PathSettings requestSettings;

    private boolean arrived;
    private boolean cancelled;
    private boolean worldChangeDisable;
    private boolean inputOwned;
    private boolean previousUp;
    private boolean previousJump;
    private boolean previousSprint;
    private boolean rotationOwned;
    private boolean sprintActive;
    private boolean hasSmoothedAim;
    private float smoothedYaw;
    private float smoothedPitch;

    private int jumpTicks;
    private int stuckAttempts;
    private Vec3 lastProgressPos;
    private long lastProgressAt;
    private long lastRequestCreatedAt;
    private long lastNoPathMessageAt;

    private final NumberSetting lookAhead = addSetting(NumberSetting.decimal(
            "lookAhead",
            "Look Ahead",
            "Distance ahead on the path used as the aiming point.",
            "Movement",
            2.0D,
            1.0D,
            4.0D,
            0.1D
    ));

    private final NumberSetting arriveDistance = addSetting(NumberSetting.decimal(
            "arriveDistance",
            "Arrive Distance",
            "Stop when the target is this close.",
            "Movement",
            0.8D,
            0.3D,
            2.0D,
            0.1D
    ));

    private final NumberSetting rotationSpeed = addSetting(NumberSetting.decimal(
            "rotationSpeed",
            "Rotation Speed",
            "RotationManager speed multiplier.",
            "Movement",
            1.0D,
            0.2D,
            3.0D,
            0.1D
    ));

    private final BooleanSetting smoothRotation = addSetting(new BooleanSetting(
            "smoothRotation",
            "Aim Smoothing",
            "Filter the aim target to reduce camera jitter.",
            "Movement",
            false
    ));

    private final NumberSetting yawTolerance = addSetting(NumberSetting.decimal(
            "yawTolerance",
            "Yaw Tolerance",
            "Move only when the view is within this many degrees of the path.",
            "Movement",
            30.0D,
            10.0D,
            60.0D,
            5.0D
    ));

    private final BooleanSetting sprint = addSetting(new BooleanSetting(
            "sprint",
            "Sprint",
            "Sprint when the path is straight and aligned.",
            "Movement",
            true
    ));

    private final BooleanSetting jump = addSetting(new BooleanSetting(
            "jump",
            "Jump",
            "Jump when the path steps up.",
            "Movement",
            true
    ));

    private final BooleanSetting cancelOnManualInput = addSetting(new BooleanSetting(
            "cancelOnManualInput",
            "Cancel On Manual Input",
            "Stop auto-walking when S/A/D/Shift is pressed.",
            "Safety",
            true
    ));

    private final BooleanSetting autoDisabled = addSetting(new BooleanSetting(
            "autoDisabled",
            "Auto Disabled",
            "Disable the module when the world changes.",
            "Safety",
            true
    ));

    private final NumberSetting stuckTimeout = addSetting(NumberSetting.integer(
            "stuckTimeout",
            "Stuck Timeout",
            "Milliseconds without progress before trying to recover.",
            "Safety",
            1000,
            200,
            5000
    ));

    private final NumberSetting terrainRefresh = addSetting(NumberSetting.integer(
            "terrainRefresh",
            "Terrain Refresh",
            "Rebuild the path request every N ms to pick up block changes. 0 disables.",
            "Safety",
            0,
            0,
            10000
    ));

    public PathWalker() {
        super("PathWalker",
                "Walks along the path to a target using RotationManager.",
                ModuleCategory.MACRO,
                false);

        instance = this;

        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register(
                (client, level) -> this.onWorldChange()
        );
    }

    public static PathWalker get() {
        return instance;
    }

    public void setTarget(BlockPos target) {
        this.target = target == null ? null : target.immutable();
        this.arrived = false;
        this.cancelled = false;
        this.stuckAttempts = 0;
        this.lastProgressPos = null;
        this.lastProgressAt = System.currentTimeMillis();
        this.stopWalking();
    }

    public void clearTarget() {
        this.target = null;
        this.arrived = false;
        this.cancelled = false;
        this.stopWalking();
    }

    public BlockPos getTarget() {
        return this.target;
    }

    @Override
    public void tick() {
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

        if (minecraft.gui.screen() != null) {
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
            this.sendMessage("msg.pathwalker.manual_input",
                    "[Walker] Manual input detected; stopped.");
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
        if (!this.handleResult(player, result, now)) {
            return;
        }

        Vec3 aim = this.computeLookAhead(result.waypoints());
        if (aim == null) {
            this.pauseWalking();
            return;
        }

        Vec3 aimPoint = aim.add(0.0D, 0.8D, 0.0D);
        float[] rotation = RotationUtils.getRotation(player.getEyePosition(), aimPoint);
        float desiredYaw = rotation[0];
        float desiredPitch = rotation[1];

        if (!this.hasSmoothedAim) {
            this.smoothedYaw = desiredYaw;
            this.smoothedPitch = desiredPitch;
            this.hasSmoothedAim = true;
        } else {
            float yawDelta = Mth.wrapDegrees(desiredYaw - this.smoothedYaw);

            if (Math.abs(yawDelta) >= AIM_SHARP_TURN_DEGREES) {
                this.smoothedYaw = desiredYaw;
            } else {
                float smoothing = this.smoothRotation.get()
                        ? AIM_EXTRA_SMOOTHING
                        : AIM_NORMAL_SMOOTHING;
                this.smoothedYaw = Mth.wrapDegrees(this.smoothedYaw + yawDelta * smoothing);
            }

            this.smoothedPitch += (desiredPitch - this.smoothedPitch) * AIM_PITCH_SMOOTHING;
        }

        float targetYaw = this.smoothedYaw;
        float targetPitch = this.smoothedPitch;
        float aimError = Math.abs(Mth.wrapDegrees(targetYaw - player.getYRot()));

        if (aimError > AIM_DEADZONE_DEGREES
                && (!this.rotationManager.isRotating()
                || Math.abs(Mth.wrapDegrees(targetYaw - this.rotationManager.getTargetYaw()))
                > AIM_RETARGET_DEGREES)) {
            // Always use urgent aiming here. The humanized rotateTo() path adds
            // overshoot and tremor, which looks like camera shake while walking.
            this.rotationManager.rotateToUrgent(
                    targetYaw,
                    targetPitch,
                    this.rotationSpeed.get().floatValue()
            );
            this.rotationOwned = true;
        }

        float yawError = Math.abs(Mth.wrapDegrees(desiredYaw - player.getYRot()));

        if (yawError > this.yawTolerance.get()) {
            this.releaseInput();
            this.lastProgressPos = player.position();
            this.lastProgressAt = now;
            return;
        }

        boolean wantsSprint = this.sprint.get() && this.shouldSprint(player, result);

        if (this.sprintActive) {
            if (!wantsSprint || yawError > SPRINT_STOP_DEGREES) {
                this.sprintActive = false;
            }
        } else if (wantsSprint && yawError < SPRINT_START_DEGREES) {
            this.sprintActive = true;
        }

        boolean sprinting = this.sprintActive;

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

        this.pressKeys(true, jumping, sprinting);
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
            this.sendMessage("msg.pathwalker.no_target",
                    "[Walker] No target. Use /ja walk <x> <y> <z>.");
        } else {
            this.sendMessage("msg.pathwalker.enabled", "[Walker] Enabled.");
        }
    }

    @Override
    protected void onDisable() {
        this.stopWalking();

        if (this.worldChangeDisable) {
            this.sendMessage("msg.pathwalker.world_change",
                    "[Walker] World changed; disabled.");
        } else {
            this.sendMessage("msg.pathwalker.disabled", "[Walker] Disabled.");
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
            this.sendMessage("msg.pathwalker.world_change_cleared",
                    "[Walker] World changed; target cleared.");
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
            this.sendMessage("msg.pathwalker.arrived", "[Walker] Arrived.");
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
            // The known part ends here. Keep the request alive so chunks can
            // load and the path can extend; do not follow the dashed line or
            // an exhausted stale path.
            this.pauseWalking();
            return false;
        }

        return true;
    }

    private void maybeNoPathMessage(PathStatus status, long now) {
        if (now - this.lastNoPathMessageAt < NO_PATH_MESSAGE_COOLDOWN_MS) {
            return;
        }

        this.lastNoPathMessageAt = now;

        switch (status) {
            case NO_PATH -> this.sendMessage("msg.pathwalker.no_path",
                    "[Walker] No path found.");
            case TOO_FAR -> this.sendMessage("msg.pathwalker.too_far",
                    "[Walker] Target is too far.");
            default -> this.sendMessage("msg.pathwalker.target_invalid",
                    "[Walker] Target is not reachable.");
        }
    }

    private Vec3 computeLookAhead(List<Vec3> waypoints) {
        if (waypoints.isEmpty()) {
            return null;
        }

        double remaining = Math.max(0.1D, this.lookAhead.get());
        Vec3 previous = waypoints.get(0);

        for (int index = 1; index < waypoints.size(); index++) {
            Vec3 next = waypoints.get(index);
            double segment = previous.distanceTo(next);

            if (segment <= 1.0E-6D) {
                previous = next;
                continue;
            }

            if (segment >= remaining) {
                return previous.add(next.subtract(previous).scale(remaining / segment));
            }

            remaining -= segment;
            previous = next;
        }

        return previous;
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
            // First sample after (re)starting; this is not real progress, so keep
            // any recovery attempts accumulated so far.
            this.lastProgressPos = position;
            this.lastProgressAt = now;
            return;
        }

        if (position.distanceToSqr(this.lastProgressPos) > PROGRESS_EPSILON_SQR) {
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

        if (attempts < 3) {
            this.stuckAttempts = attempts + 1;
            PathSettings settings = this.requestSettings == null
                    ? this.pathSettings()
                    : this.requestSettings;
            this.recreateRequest(settings, now);
            this.lastProgressAt = now;
            this.lastProgressPos = player.position();
            return;
        }

        this.cancelled = true;
        this.stopWalking();
        this.sendMessage("msg.pathwalker.stuck", "[Walker] Stuck; stopped.");
    }

    private boolean hasManualMovementInput() {
        Options options = this.mc().options;

        return options.keyDown.isDown()
                || options.keyLeft.isDown()
                || options.keyRight.isDown()
                || options.keyShift.isDown();
    }

    private void pressKeys(boolean forward, boolean jump, boolean sprint) {
        Options options = this.mc().options;

        if (!this.inputOwned) {
            this.previousUp = options.keyUp.isDown();
            this.previousJump = options.keyJump.isDown();
            this.previousSprint = options.keySprint.isDown();
            this.inputOwned = true;
        }

        options.keyUp.setDown(forward);
        options.keyJump.setDown(jump);
        options.keySprint.setDown(sprint);
    }

    private void releaseInput() {
        if (!this.inputOwned) {
            return;
        }

        Options options = this.mc().options;
        options.keyUp.setDown(this.previousUp);
        options.keyJump.setDown(this.previousJump);
        options.keySprint.setDown(this.previousSprint);
        this.inputOwned = false;
    }

    private void pauseWalking() {
        this.releaseInput();

        if (this.rotationOwned) {
            this.rotationManager.stop();
            this.rotationOwned = false;
        }

        this.jumpTicks = 0;
        this.sprintActive = false;
        this.hasSmoothedAim = false;
        this.lastProgressPos = null;
        this.lastProgressAt = System.currentTimeMillis();
    }

    private void stopWalking() {
        this.pauseWalking();
        this.closeRequest();
        this.stuckAttempts = 0;
        this.lastProgressPos = null;
        this.lastProgressAt = System.currentTimeMillis();
    }

    private void sendMessage(String key, String fallback) {
        LocalPlayer player = this.mc().player;
        if (player == null) {
            return;
        }

        player.sendSystemMessage(Component.literal(
                Prefix.PREFIX + Lang.tr(key, fallback)
        ));
    }

    private static double squared(double value) {
        return value * value;
    }
}
