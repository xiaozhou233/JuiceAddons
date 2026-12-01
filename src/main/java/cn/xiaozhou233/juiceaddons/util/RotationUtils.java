package cn.xiaozhou233.juiceaddons.util;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public class RotationUtils {
    /**
     * Angles the player has to look at to aim at the centre of the given block.
     *
     * @return {@code {yaw, pitch}} in degrees, in the same convention as
     *         {@link net.minecraft.world.entity.Entity#getYRot()} and
     *         {@link net.minecraft.world.entity.Entity#getXRot()}
     */
    public static float[] getRotationToBlock(BlockPos blockPos) {
        Minecraft mc = Minecraft.getInstance();

        if (mc.player == null) {
            return new float[]{0.0f, 0.0f};
        }

        return getRotation(mc.player.getEyePosition(), Vec3.atCenterOf(blockPos));
    }

    /**
     * Angles needed to look from one point at another.
     *
     * @return {@code {yaw, pitch}} in degrees, pitch clamped to the vanilla range
     */
    public static float[] getRotation(Vec3 from, Vec3 to) {
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;

        // Vanilla yaw 0 looks towards +Z, positive yaw turns towards -X.
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));

        // Vanilla pitch is positive when looking down.
        float pitch = (float) -Math.toDegrees(
                Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))
        );

        return new float[]{yaw, Mth.clamp(pitch, -90.0f, 90.0f)};
    }
}