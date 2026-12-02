package cn.xiaozhou233.juiceaddons.util;

import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * Drives the player's view the way a hand moves a mouse, instead of tweening
 * straight from A to B.
 *
 * <p>A single aim is built from the pieces a real movement has:
 * <ul>
 *     <li>a short reaction delay before anything moves,</li>
 *     <li>a ballistic part that accelerates, sometimes overshoots a little and
 *         then decelerates,</li>
 *     <li>a corrective part that settles back onto the target,</li>
 *     <li>low frequency tremor whose amplitude dies out at both ends.</li>
 * </ul>
 * The shape parameters (duration, overshoot, ease, tremor) are resampled for
 * every aim, so two identical aims never look identical.
 *
 * <p>Every frame the wanted angle delta is converted into a whole number of
 * mouse counts and applied through
 * {@link net.minecraft.world.entity.Entity#turn(double, double)}, which is the
 * same path real mouse input takes. The produced deltas therefore sit on the
 * sensitivity grid ({@code sensitivity^3 * 1.2} degrees per count) instead of
 * being arbitrary floats.
 *
 * <p>The aim also keeps running while a GUI is open, except for container
 * screens; see {@link #setScreenFilter(Predicate)}.
 */
public class RotationManager {

    /** Anything below this (in degrees) is treated as already aimed. */
    private static final float MIN_MOVEMENT = 0.05f;

    /** {@code Entity#turn} scales its input by this factor. */
    private static final double TURN_SCALE = 0.15;

    private float startYaw;
    private float startPitch;

    @Getter
    private float targetYaw;

    @Getter
    private float targetPitch;

    private float yawDiff;
    private float pitchDiff;

    private long startNanos;
    private long lastFrameNanos;

    @Getter
    private long duration;

    private long minDuration = 180;
    private long maxDuration = 1200;
    private float durationFactor = 12.0f;

    /** Shorter timing used by {@link #rotateToUrgent} for fast corrections. */
    private static final float URGENT_DURATION_FACTOR = 5.0f;
    private static final float MIN_URGENT_DURATION = 60.0f;
    private static final float MAX_URGENT_DURATION = 320.0f;

    /** 0 = plain tween, 1 = full reaction delay / overshoot / tremor. */
    private float humanization = 1.0f;

    /** Snap every delta onto the sensitivity grid, like real mouse input. */
    private boolean gridSnap = true;

    /**
     * Screens that suspend the aim. By default every container screen (chest,
     * barrel, hopper, furnace, the player inventory, ...) blocks it; other
     * screens such as chat or a custom click GUI do not.
     */
    private Predicate<Screen> screenFilter = RotationManager::isContainerScreen;

    // Shape sampled once per aim.
    private float reactionFraction;
    private float primaryFraction;
    private float easePower;
    private float easeBlend;
    private float overshoot;
    private float settleAmplitude;
    private float settleCycles;
    private float wobbleAmplitude;
    private float wobbleFreqYaw;
    private float wobbleFreqPitch;
    private float wobblePhaseYaw;
    private float wobblePhasePitch;

    @Getter
    private RotationState state = RotationState.IDLE;

    /**
     * Starts an aim towards the given angles.
     *
     * @param yaw   absolute yaw in degrees
     * @param pitch absolute pitch in degrees, clamped to the vanilla range
     */
    public void rotateTo(float yaw, float pitch) {
        this.rotateTo(yaw, pitch, false, 1.0f);
    }

    /**
     * Like {@link #rotateTo(float, float)}, but speeds the whole movement up or
     * down.
     *
     * @param speedScale 1.0 is the normal pace, 0.5 takes twice as long, 2.0
     *                   takes half as long
     */
    public void rotateTo(float yaw, float pitch, float speedScale) {
        this.rotateTo(yaw, pitch, false, speedScale);
    }

    /**
     * Like {@link #rotateTo(float, float)}, but starts moving immediately and
     * finishes sooner. Used for short "get off this block" corrections, where
     * waiting for the humanized reaction delay would leave the held attack on a
     * block that can no longer be mined (bedrock replacing a mined block, for
     * example).
     */
    public void rotateToUrgent(float yaw, float pitch) {
        this.rotateTo(yaw, pitch, true, 1.0f);
    }

    /** Like {@link #rotateToUrgent(float, float)}, scaled by {@code speedScale}. */
    public void rotateToUrgent(float yaw, float pitch, float speedScale) {
        this.rotateTo(yaw, pitch, true, speedScale);
    }

    private void rotateTo(float yaw, float pitch, boolean urgent, float speedScale) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;

        if (player == null) return;

        startYaw = player.getYRot();
        startPitch = player.getXRot();

        yawDiff = Mth.wrapDegrees(yaw - startYaw);

        targetYaw = startYaw + yawDiff;
        targetPitch = Mth.clamp(pitch, -90.0f, 90.0f);
        pitchDiff = targetPitch - startPitch;

        float distance = (float) Math.sqrt(yawDiff * yawDiff + pitchDiff * pitchDiff);

        if (distance < MIN_MOVEMENT) {
            duration = 0;
            state = RotationState.COMPLETED;
            return;
        }

        ThreadLocalRandom random = ThreadLocalRandom.current();

        // Lower speed means a longer duration. Keep the factor bounded so a
        // bad setting cannot make a single aim take forever or turn instantly.
        float speed = Mth.clamp(speedScale, 0.05f, 10.0f);

        if (urgent) {
            // No reaction delay, overshoot or tremor: go straight there, and
            // much faster than a normal aim.
            reactionFraction = 0.0f;
            primaryFraction = 0.9f;
            easePower = 2.0f;
            easeBlend = 1.0f;
            overshoot = 1.0f;
            settleAmplitude = 0.0f;
            settleCycles = 1.0f;
            wobbleAmplitude = 0.0f;
            wobbleFreqYaw = 1.0f;
            wobbleFreqPitch = 1.0f;
            wobblePhaseYaw = 0.0f;
            wobblePhasePitch = 0.0f;

            duration = (long) Math.clamp(
                    distance * URGENT_DURATION_FACTOR / speed,
                    MIN_URGENT_DURATION / speed,
                    MAX_URGENT_DURATION / speed
            );

            startNanos = System.nanoTime();
            lastFrameNanos = startNanos;
            state = RotationState.ROTATING;
            return;
        }

        float human = Mth.clamp(humanization, 0.0f, 1.0f);

        // Same distance should not always take exactly the same time.
        float jitter = 1.0f + (random.nextFloat() - 0.5f) * 0.34f * human;

        duration = (long) Math.clamp(
                distance * durationFactor * jitter / speed,
                (float) minDuration / speed,
                (float) maxDuration / speed
        );

        reactionFraction = (0.02f + random.nextFloat() * 0.14f) * human;
        primaryFraction = 0.72f + random.nextFloat() * 0.16f;
        easePower = 2.3f + random.nextFloat() * 1.3f;
        easeBlend = 0.25f + random.nextFloat() * 0.5f;

        // Overshoot and tremor only make sense once the move is big enough to
        // be a flick; small corrections stay precise.
        boolean flick = distance > 2.5f;

        overshoot = flick ? 1.0f + random.nextFloat() * 0.035f * human : 1.0f;
        settleAmplitude = flick ? random.nextFloat() * 0.012f * human : 0.0f;
        settleCycles = 1.0f + random.nextFloat() * 1.5f;

        wobbleAmplitude = human * (0.0015f + random.nextFloat() * 0.0035f);
        wobbleFreqYaw = 1.5f + random.nextFloat() * 2.5f;
        wobbleFreqPitch = 1.5f + random.nextFloat() * 2.5f;
        wobblePhaseYaw = random.nextFloat() * (float) (Math.PI * 2.0);
        wobblePhasePitch = random.nextFloat() * (float) (Math.PI * 2.0);

        startNanos = System.nanoTime();
        lastFrameNanos = startNanos;
        state = RotationState.ROTATING;
    }

    /**
     * Advances the aim by one frame. Call this once per rendered frame so the
     * movement is smooth instead of stepping at 20 Hz.
     */
    public void frame() {
        if (state != RotationState.ROTATING) return;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;

        if (player == null || mc.level == null) {
            stop();
            return;
        }

        long now = System.nanoTime();
        long delta = now - lastFrameNanos;
        lastFrameNanos = now;

        // An open container hides the cursor and the player cannot look around
        // in vanilla, so turning there would be obvious. Every other screen is
        // fine: the aim keeps running while the GUI is up.
        Screen screen = mc.gui.screen();
        if (screen != null && screenFilter.test(screen)) {
            startNanos += delta;
            return;
        }

        float t = Mth.clamp(
                (float) (now - startNanos) / (duration * 1_000_000.0f),
                0.0f,
                1.0f
        );

        double yawProgress = progress(t, wobblePhaseYaw, wobbleFreqYaw);
        double pitchProgress = progress(t, wobblePhasePitch, wobbleFreqPitch);

        float desiredYaw = startYaw + (float) (yawDiff * yawProgress);
        float desiredPitch = Mth.clamp(
                startPitch + (float) (pitchDiff * pitchProgress),
                -90.0f,
                90.0f
        );

        applyDelta(
                player,
                mc,
                Mth.wrapDegrees(desiredYaw - player.getYRot()),
                desiredPitch - player.getXRot()
        );

        if (t >= 1.0f) {
            state = RotationState.COMPLETED;
        }
    }

    /** Kept for callers that only have a tick hook; safe to call every tick. */
    public void tick() {
        frame();
    }

    public void stop() {
        if (state == RotationState.ROTATING) {
            state = RotationState.CANCELLED;
        }
    }

    public void reset() {
        state = RotationState.IDLE;
    }

    public boolean isRotating() {
        return state == RotationState.ROTATING;
    }

    public boolean isFinished() {
        return state == RotationState.COMPLETED;
    }

    public boolean isCancelled() {
        return state == RotationState.CANCELLED;
    }

    public void setDurationRange(long min, long max) {
        minDuration = Math.max(1, min);
        maxDuration = Math.max(minDuration, max);
    }

    public void setDurationFactor(float factor) {
        durationFactor = Math.max(0.1f, factor);
    }

    /**
     * Scales all humanizing details: reaction delay, overshoot and tremor.
     * 0 gives a clean tween, 1 is the default full amount.
     */
    public void setHumanization(float amount) {
        humanization = Mth.clamp(amount, 0.0f, 1.0f);
    }

    /**
     * When enabled, rotation deltas are rounded to whole mouse counts for the
     * current sensitivity, which is what real input looks like. Disable it if
     * an aim needs to land exactly on a requested angle.
     */
    public void setGridSnap(boolean enabled) {
        gridSnap = enabled;
    }

    /**
     * Replaces the rule that decides which screens suspend the aim. Pass
     * {@code null} to keep aiming in every screen, or e.g.
     * {@link #isChestScreen} to only pause for chests.
     */
    public void setScreenFilter(Predicate<Screen> filter) {
        screenFilter = filter != null ? filter : screen -> false;
    }

    /** Chests, barrels and ender chests. */
    public static boolean isChestScreen(Screen screen) {
        return screen instanceof ContainerScreen;
    }

    /** Every container screen: chests, furnaces, hoppers, the inventory, ... */
    public static boolean isContainerScreen(Screen screen) {
        return screen instanceof AbstractContainerScreen<?>;
    }

    /**
     * Position along the movement as a fraction of the total angle, in [0, 1],
     * including this axis' tremor.
     */
    private double progress(float t, float phase, float freq) {
        if (t <= reactionFraction) return 0.0;

        // Ease the tremor in after the reaction delay instead of starting with
        // a jump.
        float gate = Mth.clamp((t - reactionFraction) / 0.08f, 0.0f, 1.0f);

        return path(t) + wobble(t, phase, freq) * wobbleAmplitude * gate;
    }

    /**
     * Position along the movement as a fraction of the total angle, in [0, 1].
     */
    private double path(float t) {
        if (t <= reactionFraction) return 0.0;

        if (t < primaryFraction) {
            float u = (t - reactionFraction) / (primaryFraction - reactionFraction);
            return ballistic(u) * overshoot;
        }

        float v = (t - primaryFraction) / (1.0f - primaryFraction);

        // Drop back from the overshoot, with a wobble that dies out at the end.
        double settle = (1.0 - overshoot) * (1.0 - Math.pow(1.0 - v, 3.0));
        double tremor = settleAmplitude
                * Math.sin(v * settleCycles * Math.PI * 2.0)
                * (1.0 - v) * (1.0 - v);

        return overshoot + settle + tremor;
    }

    /**
     * Blends two velocity profiles: a fast flick that peaks early and a smooth
     * launch that accelerates first.
     */
    private double ballistic(float u) {
        double minJerk = u * u * u * (10.0 - 15.0 * u + 6.0 * u * u);
        double power = 1.0 - Math.pow(1.0 - u, easePower);
        return easeBlend * power + (1.0 - easeBlend) * minJerk;
    }

    /**
     * Smooth tremor. The {@code sin(pi * t)} envelope pins it to zero at both
     * ends so it never stops the aim from reaching the target.
     */
    private float wobble(float t, float phase, float freq) {
        if (wobbleAmplitude <= 0.0f) return 0.0f;

        float envelope = (float) Math.sin(Math.PI * t);
        float wave = (float) Math.sin(t * freq * Math.PI * 2.0 + phase);
        return wave * envelope;
    }

    private void applyDelta(LocalPlayer player, Minecraft mc, float yawDelta, float pitchDelta) {
        if (yawDelta == 0.0f && pitchDelta == 0.0f) return;

        if (gridSnap) {
            double step = mouseStep(mc, player);
            if (step > 1.0e-4) {
                yawDelta = (float) (Math.round(yawDelta / step) * step);
                pitchDelta = (float) (Math.round(pitchDelta / step) * step);
            }
        }

        if (yawDelta == 0.0f && pitchDelta == 0.0f) return;

        // Entity#turn multiplies by 0.15 itself, so undo that here.
        player.turn(yawDelta / TURN_SCALE, pitchDelta / TURN_SCALE);
    }

    /**
     * Degrees of rotation produced by one mouse count at the current
     * sensitivity, matching {@code MouseHandler#turnPlayer}.
     */
    private double mouseStep(Minecraft mc, LocalPlayer player) {
        double f = mc.options.sensitivity().get() * 0.6 + 0.2;
        double modifier = f * f * f;

        // Normal input goes through turn(dx * modifier * 8), scoping through
        // turn(dx * modifier); turn then scales both by 0.15.
        return player.isScoping() ? modifier * TURN_SCALE : modifier * 1.2;
    }
}