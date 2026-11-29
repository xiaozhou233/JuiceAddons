package cn.xiaozhou233.juiceaddons.module.modules;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.Category;
import cn.xiaozhou233.juiceaddons.module.Module;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.phys.Vec3;

/**
 * Draws a line from the player to every shulker in the world.
 * <p>
 * Enabled state is the {@code hunting.lineToShulker} config field.
 * <p>
 * Rendering happens in {@link LevelRenderEvents#BEFORE_GIZMOS}, which fires while
 * the gizmo collector is still open, so {@link Gizmos#line} can be used directly.
 */
@Environment(EnvType.CLIENT)
public class LineToShulker extends Module {
    private static final int COLOR = 0xFFFF5555;
    private static final float WIDTH = 3.0F;

    public LineToShulker() {
        super("Line to Shulker", "Line to Shulker", Category.HUNTING,
                () -> JuiceConfig.get().hunting.lineToShulker,
                value -> JuiceConfig.get().hunting.lineToShulker = value);

        LevelRenderEvents.BEFORE_GIZMOS.register(context -> this.renderLines());
    }

    private void renderLines() {
        if (!this.isEnabled()) {
            return;
        }

        ClientLevel level = this.mc().level;
        LocalPlayer player = this.mc().player;
        if (level == null || player == null) {
            return;
        }

        // Use the same interpolation the camera uses, otherwise the line jitters.
        float partialTick = this.mc().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        // Start slightly in front of the camera so the line never sits on the near plane
        // (GizmoFeatureRenderer clips endpoints that are at/behind the camera).
        Vec3 start = player.getEyePosition(partialTick).add(player.getViewVector(partialTick).scale(0.5D));

        try {
            for (Entity entity : level.entitiesForRendering()) {
                if (entity instanceof Shulker shulker) {
                    Vec3 end = shulker.getPosition(partialTick).add(0.0D, shulker.getBbHeight() * 0.5D, 0.0D);
                    Gizmos.line(start, end, COLOR, WIDTH).setAlwaysOnTop();
                }
            }
        } catch (Exception exception) {
            JuiceAddons.LOGGER.error("LineToShulker failed to submit gizmos", exception);
        }
    }
}
