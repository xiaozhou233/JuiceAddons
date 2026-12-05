package cn.xiaozhou233.juiceaddons.module.modules.render;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.ModuleCategory;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import cn.xiaozhou233.juiceaddons.util.BlockUtils;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

import java.util.Set;

/**
 * Combined ender node ESP: block glow and lines share one chunk scan.
 */
@Environment(EnvType.CLIENT)
public class EnderNodeESP extends Module {
    private static final int SCAN_INTERVAL = 100;
    private static final int CHUNK_RADIUS = 16;

    /** Outline colour of the glow (ARGB). */
    private static final int GLOW_COLOR = 0xFF00FFFF;
    /** Outline width of the glow. */
    private static final float GLOW_WIDTH = 2.0F;

    private static final int LINE_COLOR = 0xFFAA55FF;
    private static final float LINE_WIDTH = 3.0F;

    // Target block: minecraft:purple_terracotta
    private static final Block TARGET_BLOCK =
            BuiltInRegistries.BLOCK.getValue(
                    Identifier.parse("minecraft:purple_terracotta")
            );

    // Start due so the first valid tick scans immediately instead of waiting a full interval.
    private int tickCounter = SCAN_INTERVAL;
    private Set<BlockPos> foundBlocks = Set.of();

    private final BooleanSetting glow = addSetting(new BooleanSetting("glowEnderNode",
            "Glow", "Outline ender node blocks (purple terracotta) through walls.", "", false));
    private final BooleanSetting line = addSetting(new BooleanSetting("lineToEnderNode",
            "Line", "Draw a line from the player to every detected ender node.", "", false));

    public EnderNodeESP() {
        super("EnderNodeESP", "Ender node glow and line ESP.", ModuleCategory.RENDER, false);

        // Rendered while the gizmo collector is still open so the boxes/lines can be
        // drawn always-on-top (visible through walls).
        LevelRenderEvents.BEFORE_GIZMOS.register(context -> this.renderGizmos());
    }

    @Override
    public void tick() {
        boolean needTargets = this.isEnabled()
                && (this.glow.get() || this.line.get());

        ClientLevel level = this.mc().level;

        if (!needTargets || level == null || this.mc().player == null) {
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
        if (!this.isEnabled() || this.foundBlocks.isEmpty()) {
            return;
        }

        boolean glowEnabled = this.glow.get();
        boolean lineEnabled = this.line.get();
        if (!glowEnabled && !lineEnabled) {
            return;
        }

        if (this.mc().level == null) {
            return;
        }

        try {
            if (glowEnabled) {
                BlockUtils.renderGlow(this.foundBlocks, GLOW_COLOR, GLOW_WIDTH);
            }

            if (lineEnabled) {
                BlockUtils.renderLinesToBlocks(this.foundBlocks, LINE_COLOR, LINE_WIDTH);
            }
        } catch (Exception exception) {
            JuiceAddons.LOGGER.error("EnderNodeESP failed to submit gizmos", exception);
        }
    }
}
