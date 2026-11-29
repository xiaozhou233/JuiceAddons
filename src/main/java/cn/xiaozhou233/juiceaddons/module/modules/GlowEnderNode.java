package cn.xiaozhou233.juiceaddons.module.modules;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.Category;
import cn.xiaozhou233.juiceaddons.module.Module;
import lombok.Getter;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.HashSet;
import java.util.Set;

public class GlowEnderNode extends Module {

    private static final int SCAN_INTERVAL = 100;
    private static final int CHUNK_RADIUS = 16;

    /** Outline colour of the glow (ARGB). */
    private static final int GLOW_COLOR = 0xFF00FFFF;
    /** Outline width of the glow. */
    private static final float GLOW_WIDTH = 2.0F;

    // Target block: minecraft:purple_terracotta
    private static final Block TARGET_BLOCK =
            BuiltInRegistries.BLOCK.getValue(
                    Identifier.parse("minecraft:purple_terracotta")
            );

    private int tickCounter;

    @Getter
    private volatile Set<BlockPos> foundBlocks = Set.of();

    public GlowEnderNode() {
        super(
                "Glow EnderNode",
                "Glow EnderNode",
                Category.HUNTING,
                () -> JuiceConfig.get().ender.glowEnderNode,
                value -> JuiceConfig.get().ender.glowEnderNode = value
        );

        // Register only once per module instance. Rendered while the gizmo collector
        // is still open so the boxes can be drawn always-on-top (visible through walls).
        LevelRenderEvents.BEFORE_GIZMOS.register(context -> this.renderGlow());
    }

    @Override
    public void tick() {
        ClientLevel level = mc().level;
        Minecraft minecraft = Minecraft.getInstance();

        if (!isEnabled() || level == null || minecraft.player == null) {
            foundBlocks = Set.of();
            tickCounter = 0;
            return;
        }

        if (++tickCounter < SCAN_INTERVAL) {
            return;
        }

        tickCounter = 0;
        scanChunks(level);
    }

    private void scanChunks(ClientLevel level) {
        ClientChunkCache cache = level.getChunkSource();

        int centerX = Mth.floor(mc().player.getX()) >> 4;
        int centerZ = Mth.floor(mc().player.getZ()) >> 4;

        Set<BlockPos> result = new HashSet<>();

        for (int x = centerX - CHUNK_RADIUS; x <= centerX + CHUNK_RADIUS; x++) {
            for (int z = centerZ - CHUNK_RADIUS; z <= centerZ + CHUNK_RADIUS; z++) {

                LevelChunk chunk = cache.getChunk(
                        x,
                        z,
                        ChunkStatus.FULL,
                        false
                );

                if (chunk == null) {
                    continue;
                }

                LevelChunkSection[] sections = chunk.getSections();

                for (int sectionIndex = 0;
                     sectionIndex < sections.length;
                     sectionIndex++) {

                    LevelChunkSection section = sections[sectionIndex];

                    if (section.hasOnlyAir()) {
                        continue;
                    }

                    int minY = chunk.getSectionYFromSectionIndex(sectionIndex) << 4;

                    for (int bx = 0; bx < 16; bx++) {
                        for (int by = 0; by < 16; by++) {
                            for (int bz = 0; bz < 16; bz++) {

                                if (!section.getBlockState(bx, by, bz)
                                        .is(TARGET_BLOCK)) {
                                    continue;
                                }

                                result.add(new BlockPos(
                                        (x << 4) + bx,
                                        minY + by,
                                        (z << 4) + bz
                                ));
                            }
                        }
                    }
                }
            }
        }

        foundBlocks = Set.copyOf(result);
    }

    private void renderGlow() {
        if (!isEnabled() || mc().level == null || foundBlocks.isEmpty()) {
            return;
        }

        try {
            for (BlockPos pos : foundBlocks) {
                // setAlwaysOnTop disables the depth test, so the glow is drawn
                // through walls instead of being hidden by them.
                Gizmos.cuboid(pos, GizmoStyle.stroke(GLOW_COLOR, GLOW_WIDTH))
                        .setAlwaysOnTop();
            }
        } catch (Exception exception) {
            JuiceAddons.LOGGER.error(
                    "GlowEnderNode failed to submit gizmos",
                    exception
            );
        }
    }
}