package cn.xiaozhou233.juiceaddons.util;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Shared block helpers: scanning loaded chunks and submitting the matching
 * positions as always-on-top gizmos.
 */
@Environment(EnvType.CLIENT)
public final class BlockUtils {

    private BlockUtils() {
    }

    /**
     * Scans the chunks around the player for blocks matching {@code target}.
     *
     * @param level       the client level to scan
     * @param target      the block to look for
     * @param chunkRadius radius, in chunks, around the player
     * @return an immutable set of matching block positions
     */
    public static Set<BlockPos> scanBlocks(ClientLevel level, Block target, int chunkRadius) {
        if (target == null) {
            return Set.of();
        }
        return scanBlocks(level, state -> state.is(target), chunkRadius);
    }

    /**
     * Scans the chunks around the player for blocks matching {@code target}.
     *
     * @param level       the client level to scan
     * @param target      predicate applied to every block state
     * @param chunkRadius radius, in chunks, around the player
     * @return an immutable set of matching block positions
     */
    public static Set<BlockPos> scanBlocks(ClientLevel level, Predicate<BlockState> target, int chunkRadius) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;

        if (level == null || player == null || target == null) {
            return Set.of();
        }

        ClientChunkCache cache = level.getChunkSource();

        int centerX = Mth.floor(player.getX()) >> 4;
        int centerZ = Mth.floor(player.getZ()) >> 4;

        Set<BlockPos> result = new HashSet<>();

        for (int x = centerX - chunkRadius; x <= centerX + chunkRadius; x++) {
            for (int z = centerZ - chunkRadius; z <= centerZ + chunkRadius; z++) {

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

                for (int sectionIndex = 0; sectionIndex < sections.length; sectionIndex++) {
                    LevelChunkSection section = sections[sectionIndex];

                    if (section.hasOnlyAir()) {
                        continue;
                    }

                    int minY = chunk.getSectionYFromSectionIndex(sectionIndex) << 4;

                    for (int bx = 0; bx < 16; bx++) {
                        for (int by = 0; by < 16; by++) {
                            for (int bz = 0; bz < 16; bz++) {

                                if (!target.test(section.getBlockState(bx, by, bz))) {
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

        return Set.copyOf(result);
    }

    /**
     * Draws an always-on-top outline around every given block, visible through walls.
     */
    public static void renderGlow(Collection<BlockPos> blocks, int color, float width) {
        for (BlockPos pos : blocks) {
            Gizmos.cuboid(pos, GizmoStyle.stroke(color, width)).setAlwaysOnTop();
        }
    }

    /**
     * Draws an always-on-top line from the player's eyes to the centre of every
     * given block.
     */
    public static void renderLinesToBlocks(Collection<BlockPos> blocks, int color, float width) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;

        if (player == null) {
            return;
        }

        // Use the same interpolation the camera uses, otherwise the line jitters.
        float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        // Start slightly in front of the camera so the line never sits on the near plane.
        Vec3 start = player.getEyePosition(partialTick)
                .add(player.getViewVector(partialTick).scale(0.5D));

        for (BlockPos pos : blocks) {
            Gizmos.line(start, Vec3.atCenterOf(pos), color, width).setAlwaysOnTop();
        }
    }
}
