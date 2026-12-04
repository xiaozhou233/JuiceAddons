package cn.xiaozhou233.juiceaddons.module.modules.render;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.util.BlockUtils;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.Set;

/**
 * Lava ESP: outlines every detected lava block through walls.
 */
@Environment(EnvType.CLIENT)
public class LavaESP extends Module {
    private static final int SCAN_INTERVAL = 100;
    private static final int CHUNK_RADIUS = 16;

    /** Outline colour of the glow (ARGB). */
    private static final int GLOW_COLOR = 0xFFFF6600;
    /** Outline width of the glow. */
    private static final float GLOW_WIDTH = 2.0F;

    private static final Block TARGET_BLOCK = Blocks.LAVA;

    // Start due so the first valid tick scans immediately instead of waiting a full interval.
    private int tickCounter = SCAN_INTERVAL;
    private Set<BlockPos> foundBlocks = Set.of();

    public LavaESP() {
        super("LavaESP", "Lava glow ESP", ModuleCategory.RENDER, false);

        // Rendered while the gizmo collector is still open so the boxes can be
        // drawn always-on-top (visible through walls).
        LevelRenderEvents.BEFORE_GIZMOS.register(context -> this.renderGizmos());
    }

    @Override
    public void tick() {
        ClientLevel level = this.mc().level;

        if (!this.isEnabled() || level == null || this.mc().player == null) {
            this.foundBlocks = Set.of();
            // Keep the scan due so enabling the module (or joining a world) scans right away.
            this.tickCounter = SCAN_INTERVAL;
            return;
        }

        if (++this.tickCounter < SCAN_INTERVAL) {
            return;
        }

        this.tickCounter = 0;
        this.foundBlocks = BlockUtils.scanBlocks(level, TARGET_BLOCK, CHUNK_RADIUS);
    }

    private void renderGizmos() {
        if (!this.isEnabled() || this.foundBlocks.isEmpty() || this.mc().level == null) {
            return;
        }

        try {
            BlockUtils.renderGlow(this.foundBlocks, GLOW_COLOR, GLOW_WIDTH);
        } catch (Exception exception) {
            JuiceAddons.LOGGER.error("LavaESP failed to submit gizmos", exception);
        }
    }
}
