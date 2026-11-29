package cn.xiaozhou233.juiceaddons.module.modules;

import cn.xiaozhou233.juiceaddons.config.Fishing;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

import java.util.Random;

/**
 * Small "human-like" rotation offsets applied after every catch.
 * <p>
 * The offsets are accumulated and applied as a delta, so the player's own
 * mouse movement is never overwritten. All work happens on the client thread;
 * writing rotations from another thread is unsafe with 26.2's input handling.
 */
@Environment(EnvType.CLIENT)
final class AutoFishAntiAfk {
    private static final Random RANDOM = new Random();

    private static Rotation active;
    private static float appliedYaw;
    private static float appliedPitch;

    private AutoFishAntiAfk() {
    }

    /** Starts a random offset rotation. */
    static void trigger() {
        Fishing cfg = JuiceConfig.get().fishing;
        if (!cfg.antiAfk) {
            return;
        }

        float yaw = (RANDOM.nextFloat() * 2.0F - 1.0F) * (float) cfg.antiAfkRotationYaw;
        float pitch = (RANDOM.nextFloat() * 2.0F - 1.0F) * (float) cfg.antiAfkRotationPitch;
        start(yaw, pitch);
    }

    /**
     * Cancels an in-flight rotation.
     *
     * @param rotateBack whether to smoothly rotate the accumulated offset back to zero
     */
    static void reset(boolean rotateBack) {
        if (rotateBack) {
            start(0.0F, 0.0F);
        } else {
            active = null;
            // The next rotation treats the current facing as its baseline.
            appliedYaw = 0.0F;
            appliedPitch = 0.0F;
        }
    }

    /** Advances the current rotation. Called once per client tick. */
    static void tick(LocalPlayer player) {
        Rotation rotation = active;
        if (rotation == null) {
            return;
        }

        long now = System.currentTimeMillis();
        float progress = Mth.clamp(
                (float) (now - rotation.begin) / (float) rotation.duration,
                0.0F, 1.0F);

        float currentYaw = Mth.lerp(progress, rotation.beginYaw, rotation.targetYaw);
        float currentPitch = Mth.lerp(progress, rotation.beginPitch, rotation.targetPitch);

        player.setYRot(Mth.wrapDegrees(player.getYRot() + currentYaw - appliedYaw));
        player.setXRot(Mth.clamp(player.getXRot() + currentPitch - appliedPitch, -90.0F, 90.0F));

        appliedYaw = currentYaw;
        appliedPitch = currentPitch;

        if (progress >= 1.0F) {
            active = null;
        }
    }

    private static void start(float targetYaw, float targetPitch) {
        int duration = Math.max(1, JuiceConfig.get().fishing.antiAfkRotationTime);
        active = new Rotation(
                appliedYaw, appliedPitch,
                targetYaw, targetPitch,
                System.currentTimeMillis(), duration);
    }

    private record Rotation(
            float beginYaw,
            float beginPitch,
            float targetYaw,
            float targetPitch,
            long begin,
            long duration
    ) {
    }
}
