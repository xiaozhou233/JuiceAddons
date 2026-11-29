package cn.xiaozhou233.juiceaddons.module.modules;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.Category;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleManager;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

@Environment(EnvType.CLIENT)
public class LineToEnderNode extends Module {

    private static final int COLOR = 0xFFAA55FF;
    private static final float WIDTH = 3.0F;

    public LineToEnderNode() {
        super(
                "Line to EnderNode",
                "Line to EnderNode",
                Category.HUNTING,
                () -> JuiceConfig.get().ender.lineToEnderNode,
                value -> JuiceConfig.get().ender.lineToEnderNode = value
        );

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

        // Get target positions from GlowEnderNode.
        GlowEnderNode glowModule = (GlowEnderNode) ModuleManager
                .getModule(GlowEnderNode.class);

        if (glowModule == null || !glowModule.isEnabled()) {
            return;
        }

        Set<BlockPos> targets = glowModule.getFoundBlocks();

        if (targets.isEmpty()) {
            return;
        }

        // Interpolate player position using camera partial tick.
        float partialTick = this.mc()
                .getDeltaTracker()
                .getGameTimeDeltaPartialTick(true);

        Vec3 start = player.getEyePosition(partialTick)
                .add(player.getViewVector(partialTick).scale(0.5D));

        try {
            for (BlockPos pos : targets) {

                Vec3 end = Vec3.atCenterOf(pos);

                Gizmos.line(
                        start,
                        end,
                        COLOR,
                        WIDTH
                ).setAlwaysOnTop();
            }
        } catch (Exception exception) {
            JuiceAddons.LOGGER.error(
                    "LineToEnderNode failed to submit gizmos",
                    exception
            );
        }
    }
}