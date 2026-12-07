package cn.xiaozhou233.juiceaddons.pathfinding;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Minecraft block graph used by the path planner.
 *
 * <p>Only loaded chunks are ever queried. Reading block states from an
 * unloaded chunk would return air and let the search believe that the void is
 * walkable, so {@link #isKnown(BlockPos)} gates every lookup.</p>
 */
@Environment(EnvType.CLIENT)
public final class BlockPathGraph implements PathGraph {

    private static final int[][] HORIZONTAL = {
            {1, 0}, {1, 1}, {0, 1}, {-1, 1},
            {-1, 0}, {-1, -1}, {0, -1}, {1, -1}
    };

    private static final double SQRT_2 = Math.sqrt(2.0D);
    private static final double VERTICAL_COST = 1.2D;
    private static final double MIN_FLOOR_TOP = 0.5D;
    private static final double MAX_FLOOR_TOP = 1.0D + 1.0E-6D;
    private static final double HEIGHT_EPSILON = 1.0E-6D;
    private static final double JUMP_SAFETY_MARGIN = 0.05D;
    private static final double PLAYER_HEIGHT = 1.8D;
    private static final double AUTO_STEP_HEIGHT = 0.6D;
    private static final int MAX_HEADROOM_SCAN = 10;
    private static final int MAX_CACHE = 200_000;
    private static final double LOS_SAMPLE = 0.25D;
    private static final int MAX_LOS_SAMPLES = 512;

    private final ClientLevel level;
    private final PathSettings settings;

    private final Map<Long, NodeInfo> nodeCache = new HashMap<>();
    private final Map<Long, RoadScore> roadCache = new HashMap<>();
    private final Long2LongMap chunkEpochs = new Long2LongOpenHashMap();

    private double maxStepUp = 1.0D;

    private int minX = Integer.MIN_VALUE;
    private int minY = Integer.MIN_VALUE;
    private int minZ = Integer.MIN_VALUE;
    private int maxX = Integer.MAX_VALUE;
    private int maxY = Integer.MAX_VALUE;
    private int maxZ = Integer.MAX_VALUE;

    public BlockPathGraph(ClientLevel level, PathSettings settings) {
        this.level = level;
        this.settings = settings;
    }

    public ClientLevel level() {
        return this.level;
    }

    public PathSettings settings() {
        return this.settings;
    }

    public void setBounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxY = maxY;
        this.maxZ = maxZ;
    }

    public boolean contains(BlockPos pos) {
        return pos.getX() >= this.minX && pos.getX() <= this.maxX
                && pos.getY() >= this.minY && pos.getY() <= this.maxY
                && pos.getZ() >= this.minZ && pos.getZ() <= this.maxZ;
    }

    public boolean contains(long node) {
        return contains(BlockPos.of(node));
    }

    /** True when the block column is inside a loaded client chunk. */
    public boolean isKnown(BlockPos pos) {
        if (pos.getY() < this.level.getMinY() || pos.getY() + 1 >= this.level.getMaxY()) {
            return false;
        }
        return this.level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public boolean isStandable(BlockPos pos) {
        NodeInfo info = this.info(pos);
        return info != null && info.standable();
    }

    public void invalidateChunk(ChunkPos chunk) {
        long key = ChunkPos.pack(chunk.x(), chunk.z());
        this.chunkEpochs.put(key, this.chunkEpochs.getOrDefault(key, 0L) + 1L);
    }

    public void clearCache() {
        this.nodeCache.clear();
        this.roadCache.clear();
        this.chunkEpochs.clear();
    }

    public double maxStepUp() {
        return this.maxStepUp;
    }

    /**
     * Refreshes the climbable height from the settings or the player's Jump
     * Boost effect. A non-zero {@link PathSettings#jumpHeight()} overrides the
     * vanilla/Jump Boost value, which is useful for servers or mods with
     * custom jump physics. Returns true when the value changed and the search
     * should restart.
     */
    public boolean updatePlayerAbilities(LocalPlayer player) {
        double value = this.settings.jumpHeight();

        if (value <= 0.0D) {
            value = 1.0D;

            if (this.settings.useJumpBoost() && player != null) {
                MobEffectInstance effect = player.getEffect(MobEffects.JUMP_BOOST);
                if (effect != null) {
                    value = jumpStepUp(effect.getAmplifier());
                }
            }
        }

        if (Math.abs(value - this.maxStepUp) < HEIGHT_EPSILON) {
            return false;
        }

        this.maxStepUp = value;
        return true;
    }

    private static double jumpStepUp(int amplifier) {
        double velocity = 0.42D + 0.1D * (amplifier + 1);
        double height = 0.0D;
        double peak = 0.0D;

        for (int tick = 0; tick < 200 && velocity > 0.0D; tick++) {
            height += velocity;
            peak = Math.max(peak, height);
            velocity = (velocity - 0.08D) * 0.98D;
        }

        double safe = Math.max(1.0D, peak - JUMP_SAFETY_MARGIN);
        return Math.floor(safe * 2.0D) / 2.0D;
    }

    @Override
    public List<Long> neighbors(long node) {
        BlockPos from = BlockPos.of(node);
        List<Long> result = new ArrayList<>(8);

        int maxUp = Math.max(1, (int) Math.ceil(this.maxStepUp));

        for (int[] direction : HORIZONTAL) {
            int dx = direction[0];
            int dz = direction[1];

            for (int dy = 0; dy <= maxUp; dy++) {
                tryEdge(from, dx, dz, dy, result);
            }

            for (int dy = -1; dy >= -this.settings.maxFall(); dy--) {
                tryEdge(from, dx, dz, dy, result);
            }
        }

        return result;
    }

    @Override
    public List<Long> predecessors(long node) {
        BlockPos to = BlockPos.of(node);
        List<Long> result = new ArrayList<>(8);

        int maxUp = Math.max(1, (int) Math.ceil(this.maxStepUp));

        for (int[] direction : HORIZONTAL) {
            int dx = direction[0];
            int dz = direction[1];

            // Same level.
            addPredecessor(to, dx, dz, 0, result);
            // Below: steps up into this node.
            for (int below = 1; below <= maxUp; below++) {
                addPredecessor(to, dx, dz, -below, result);
            }
            // Above: falls down into this node.
            for (int above = 1; above <= this.settings.maxFall(); above++) {
                addPredecessor(to, dx, dz, above, result);
            }
        }

        return result;
    }

    @Override
    public double cost(long fromKey, long toKey) {
        BlockPos from = BlockPos.of(fromKey);
        BlockPos to = BlockPos.of(toKey);

        int dx = Math.abs(to.getX() - from.getX());
        int dz = Math.abs(to.getZ() - from.getZ());

        NodeInfo info = this.info(to);
        if (info == null || !info.standable()) {
            return Double.POSITIVE_INFINITY;
        }

        double base = dx != 0 && dz != 0 ? SQRT_2 : 1.0D;
        double fromHeight = feetHeight(fromKey);
        double toHeight = to.getY() + info.feetOffset();
        double vertical = Math.abs(toHeight - fromHeight);
        double value = base + VERTICAL_COST * vertical;

        if (this.settings.roadGuidance() && this.settings.roadWeight() > 0.0D) {
            value += this.settings.roadWeight() * (1.0D - roadScore(to)) * base;
        }

        if (this.settings.clearanceField() && this.settings.clearanceRadius() > 0) {
            double normalized = 1.0D - (double) info.clearance() / this.settings.clearanceRadius();
            value += this.settings.clearanceWeight() * normalized * base;
        }

        return value;
    }

    @Override
    public double heuristic(long aKey, long bKey) {
        BlockPos a = BlockPos.of(aKey);
        BlockPos b = BlockPos.of(bKey);

        int dx = Math.abs(a.getX() - b.getX());
        int dz = Math.abs(a.getZ() - b.getZ());
        double vertical = Math.abs(feetHeight(aKey) - feetHeight(bKey));

        int min = Math.min(dx, dz);
        int max = Math.max(dx, dz);

        return max + (SQRT_2 - 1.0D) * min + VERTICAL_COST * vertical;
    }

    /** Actual feet height of a node, including half-block floors such as slabs. */
    public double feetHeight(long node) {
        BlockPos pos = BlockPos.of(node);
        NodeInfo info = this.info(pos);

        if (info == null || !info.standable()) {
            return pos.getY();
        }

        return pos.getY() + info.feetOffset();
    }

    public double feetHeight(BlockPos pos) {
        return feetHeight(pos.asLong());
    }

    @Override
    public boolean lineOfSight(long aKey, long bKey) {
        BlockPos a = BlockPos.of(aKey);
        BlockPos b = BlockPos.of(bKey);

        if (!isKnown(a) || !isKnown(b)) {
            return false;
        }

        Vec3 start = Vec3.atBottomCenterOf(a);
        Vec3 end = Vec3.atBottomCenterOf(b);

        double dx = end.x - start.x;
        double dy = end.y - start.y;
        double dz = end.z - start.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        double vertical = feetHeight(bKey) - feetHeight(aKey);

        // Theta* must not smooth a staircase into a fall deeper than the graph
        // allows, nor into a climb the player cannot step up. Upward shortcuts
        // higher than a vanilla auto-step are rejected entirely: drawing a
        // straight line over a jump would cut through the step and hide
        // whether the take-off has enough ceiling clearance.
        if (vertical > AUTO_STEP_HEIGHT + HEIGHT_EPSILON
                || vertical < -this.settings.maxFall()) {
            return false;
        }

        int steps = Math.max(1, (int) Math.ceil(horizontal / LOS_SAMPLE));

        if (steps > MAX_LOS_SAMPLES) {
            return false;
        }

        for (int index = 0; index <= steps; index++) {
            double t = (double) index / steps;
            double x = start.x + dx * t;
            double y = start.y + dy * t;
            double z = start.z + dz * t;

            BlockPos body = new BlockPos(
                    Mth.floor(x),
                    Mth.floor(y + 1.0E-4D),
                    Mth.floor(z)
            );

            if (!isKnown(body) || !isKnown(body.above())) {
                return false;
            }

            if (!isPassable(this.level.getBlockState(body), body)
                    || !isPassable(this.level.getBlockState(body.above()), body.above())) {
                return false;
            }

            if (!isStandable(body) && !isStandable(body.below())) {
                return false;
            }
        }

        return true;
    }

    // ------------------------------------------------------------------
    // Node evaluation
    // ------------------------------------------------------------------

    private NodeInfo info(BlockPos pos) {
        long key = pos.asLong();
        long epoch = this.chunkEpochs.getOrDefault(chunkKey(pos), 0L);
        NodeInfo cached = this.nodeCache.get(key);
        if (cached != null) {
            if (cached.epoch() == epoch) {
                return cached;
            }
            this.nodeCache.remove(key);
        }

        if (!isKnown(pos)) {
            return null;
        }

        NodeInfo info = compute(pos, epoch);
        if (this.nodeCache.size() >= MAX_CACHE) {
            this.nodeCache.clear();
            this.roadCache.clear();
        }
        this.nodeCache.put(key, info);
        return info;
    }

    private NodeInfo compute(BlockPos pos, long epoch) {
        BlockState feet = this.level.getBlockState(pos);
        BlockState head = this.level.getBlockState(pos.above());

        if (!isPassable(feet, pos) || !isPassable(head, pos.above())) {
            return invalid(epoch);
        }

        BlockPos floor = pos.below();
        if (!isKnown(floor)) {
            return invalid(epoch);
        }

        BlockState floorState = this.level.getBlockState(floor);
        if (floorState.is(Blocks.SLIME_BLOCK)) {
            return invalid(epoch);
        }

        VoxelShape shape = floorState.getCollisionShape(this.level, floor);
        if (shape.isEmpty()) {
            return invalid(epoch);
        }

        double top = shape.max(Direction.Axis.Y);
        if (top < MIN_FLOOR_TOP - HEIGHT_EPSILON || top > MAX_FLOOR_TOP) {
            return invalid(epoch);
        }

        double feetOffset = top - 1.0D;
        double headroom = this.computeHeadroom(pos, feetOffset);
        int clearance = this.settings.clearanceField()
                ? computeClearance(pos)
                : this.settings.clearanceRadius();

        return new NodeInfo(true, clearance, feetOffset, headroom, epoch);
    }

    /**
     * Height of clear, passable space above a node's actual feet. The player is
     * 1.8 blocks tall, so a jump to a {@code delta}-block-high step needs
     * {@code delta + 1.8} blocks of headroom. Nodes keep this value cached so
     * edge checks do not rescan the column.
     */
    private double computeHeadroom(BlockPos pos, double feetOffset) {
        int passable = 0;

        for (int offset = 0; offset < MAX_HEADROOM_SCAN; offset++) {
            BlockPos body = pos.above(offset);
            if (!isKnown(body) || !isPassable(this.level.getBlockState(body), body)) {
                break;
            }
            passable++;
        }

        return passable - feetOffset;
    }

    private boolean isPassable(BlockState state, BlockPos pos) {
        if (state.isAir()) {
            return true;
        }

        return state.getCollisionShape(this.level, pos).isEmpty()
                && state.getFluidState().isEmpty();
    }

    private boolean isColumnFree(BlockPos pos, int feetY) {
        BlockPos feet = new BlockPos(pos.getX(), feetY, pos.getZ());
        BlockPos head = feet.above();

        if (!isKnown(feet) || !isKnown(head)) {
            return false;
        }

        return isPassable(this.level.getBlockState(feet), feet)
                && isPassable(this.level.getBlockState(head), head);
    }

    private double roadScore(BlockPos pos) {
        long key = pos.asLong();
        long epoch = this.chunkEpochs.getOrDefault(chunkKey(pos), 0L);
        RoadScore cached = this.roadCache.get(key);
        if (cached != null) {
            if (cached.epoch() == epoch) {
                return cached.score();
            }
            this.roadCache.remove(key);
        }

        int standable = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (isStandable(pos.offset(dx, 0, dz))) {
                    standable++;
                }
            }
        }

        double score = standable / 9.0D;
        if (this.roadCache.size() >= MAX_CACHE) {
            this.nodeCache.clear();
            this.roadCache.clear();
        }
        this.roadCache.put(key, new RoadScore(score, epoch));
        return score;
    }

    private int computeClearance(BlockPos pos) {
        int radius = this.settings.clearanceRadius();

        for (int distance = 1; distance <= radius; distance++) {
            for (int[] direction : HORIZONTAL) {
                BlockPos side = pos.offset(
                        direction[0] * distance,
                        0,
                        direction[1] * distance
                );

                if (!isKnown(side)) {
                    return distance - 1;
                }

                if (!isPassable(this.level.getBlockState(side), side)
                        || !isPassable(this.level.getBlockState(side.above()), side.above())) {
                    return distance - 1;
                }
            }
        }

        return radius;
    }

    // ------------------------------------------------------------------
    // Edge helpers
    // ------------------------------------------------------------------

    private void addPredecessor(BlockPos to, int dx, int dz, int offsetY, List<Long> out) {
        BlockPos from = to.offset(-dx, offsetY, -dz);
        int dy = to.getY() - from.getY();

        if (tryEdge(from, dx, dz, dy, null)) {
            out.add(from.asLong());
        }
    }

    private boolean tryEdge(BlockPos from, int dx, int dz, int dy, List<Long> out) {
        BlockPos to = from.offset(dx, dy, dz);

        if (!contains(from) || !contains(to)) {
            return false;
        }

        if (to.getY() < this.level.getMinY() || to.getY() + 1 >= this.level.getMaxY()) {
            return false;
        }

        NodeInfo fromInfo = info(from);
        if (fromInfo == null || !fromInfo.standable()) {
            return false;
        }

        NodeInfo toInfo = info(to);
        if (toInfo == null || !toInfo.standable()) {
            return false;
        }

        double actualDelta = (to.getY() + toInfo.feetOffset())
                - (from.getY() + fromInfo.feetOffset());

        if (actualDelta > this.maxStepUp + HEIGHT_EPSILON
                || actualDelta < -this.settings.maxFall() - HEIGHT_EPSILON) {
            return false;
        }

        if (actualDelta > AUTO_STEP_HEIGHT + HEIGHT_EPSILON
                && fromInfo.headroom() + HEIGHT_EPSILON
                < actualDelta + PLAYER_HEIGHT) {
            // The player would hit a ceiling before clearing the step. Normal
            // node checks only guarantee two blocks of standing room; a jump
            // needs the whole body to rise above the take-off point.
            return false;
        }

        if (actualDelta < -HEIGHT_EPSILON) {
            // The player's body must fit through the whole fall column.
            for (int y = to.getY(); y <= from.getY() + 1; y++) {
                BlockPos body = new BlockPos(to.getX(), y, to.getZ());
                if (!isKnown(body) || !isPassable(this.level.getBlockState(body), body)) {
                    return false;
                }
            }
        }

        if (dx != 0 && dz != 0) {
            // Do not squeeze through a diagonal gap or cut a corner.
            if (!isColumnFree(from.offset(dx, 0, 0), to.getY())
                    || !isColumnFree(from.offset(0, 0, dz), to.getY())) {
                return false;
            }
        }

        if (out != null) {
            out.add(to.asLong());
        }

        return true;
    }

    private static long chunkKey(BlockPos pos) {
        return ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static NodeInfo invalid(long epoch) {
        return new NodeInfo(false, 0, 0.0D, 0.0D, epoch);
    }

    private record RoadScore(double score, long epoch) {
    }

    private record NodeInfo(boolean standable, int clearance, double feetOffset, double headroom, long epoch) {
    }
}
