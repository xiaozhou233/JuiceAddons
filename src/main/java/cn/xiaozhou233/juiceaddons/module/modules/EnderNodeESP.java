package cn.xiaozhou233.juiceaddons.module.modules;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.config.JuiceConfig;
import cn.xiaozhou233.juiceaddons.module.Category;
import cn.xiaozhou233.juiceaddons.module.Module;
import cn.xiaozhou233.juiceaddons.module.setting.BooleanSetting;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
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
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * Combined ender node ESP: block glow and lines share one chunk scan.
 * <p>
 * The module toggle is {@code ender.enderNodeEsp}; glow/line are ClickGUI
 * settings and the chunk scan runs when either feature needs positions.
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

    private int tickCounter;
    private Set<BlockPos> foundBlocks = Set.of();

    public EnderNodeESP() {
        super("EnderNodeESP", "Ender node glow and line ESP.", Category.HUNTING,
                () -> JuiceConfig.get().ender.enderNodeEsp,
                value -> JuiceConfig.get().ender.enderNodeEsp = value);

        this.addSetting(new BooleanSetting("Glow",
                "Outline ender node blocks (purple terracotta) through walls.",
                "", false,
                () -> JuiceConfig.get().ender.glowEnderNode,
                value -> JuiceConfig.get().ender.glowEnderNode = value));
        this.addSetting(new BooleanSetting("Line",
                "Draw a line from the player to every detected ender node.",
                "", false,
                () -> JuiceConfig.get().ender.lineToEnderNode,
                value -> JuiceConfig.get().ender.lineToEnderNode = value));

        // Rendered while the gizmo collector is still open so the boxes/lines can be
        // drawn always-on-top (visible through walls).
        LevelRenderEvents.BEFORE_GIZMOS.register(context -> this.renderGizmos());
    }

    @Override
    public void tick() {
        boolean needTargets = this.isEnabled()
                && (JuiceConfig.get().ender.glowEnderNode || JuiceConfig.get().ender.lineToEnderNode);

        ClientLevel level = this.mc().level;
        Minecraft minecraft = Minecraft.getInstance();

        if (!needTargets || level == null || minecraft.player == null) {
            this.foundBlocks = Set.of();
            this.tickCounter = 0;
            return;
        }

        if (++this.tickCounter < SCAN_INTERVAL) {
            return;
        }

        this.tickCounter = 0;
        this.scanChunks(level);
    }

    private void scanChunks(ClientLevel level) {
        ClientChunkCache cache = level.getChunkSource();

        int centerX = Mth.floor(this.mc().player.getX()) >> 4;
        int centerZ = Mth.floor(this.mc().player.getZ()) >> 4;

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

        this.foundBlocks = Set.copyOf(result);
    }

    private void renderGizmos() {
        if (!this.isEnabled() || this.foundBlocks.isEmpty()) {
            return;
        }

        boolean glow = JuiceConfig.get().ender.glowEnderNode;
        boolean line = JuiceConfig.get().ender.lineToEnderNode;
        if (!glow && !line) {
            return;
        }

        LocalPlayer player = this.mc().player;
        ClientLevel level = this.mc().level;
        if (player == null || level == null) {
            return;
        }

        try {
            if (glow) {
                for (BlockPos pos : this.foundBlocks) {
                    // setAlwaysOnTop disables the depth test, so the glow is drawn
                    // through walls instead of being hidden by them.
                    Gizmos.cuboid(pos, GizmoStyle.stroke(GLOW_COLOR, GLOW_WIDTH))
                            .setAlwaysOnTop();
                }
            }

            if (line) {
                // Use the same interpolation the camera uses, otherwise the line jitters.
                float partialTick = this.mc().getDeltaTracker().getGameTimeDeltaPartialTick(true);
                Vec3 start = player.getEyePosition(partialTick)
                        .add(player.getViewVector(partialTick).scale(0.5D));

                for (BlockPos pos : this.foundBlocks) {
                    Gizmos.line(start, Vec3.atCenterOf(pos), LINE_COLOR, LINE_WIDTH)
                            .setAlwaysOnTop();
                }
            }
        } catch (Exception exception) {
            JuiceAddons.LOGGER.error("EnderNodeESP failed to submit gizmos", exception);
        }
    }
}
