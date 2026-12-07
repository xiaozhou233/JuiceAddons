package cn.xiaozhou233.juiceaddons.pathfinding;

import cn.xiaozhou233.juiceaddons.util.Lang;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Owns the active pathfinding session: target, D* Lite state, chunk
 * invalidation and the rendered waypoints.
 *
 * <p>Only loaded chunks are searched. When the target (or the direct line to
 * it) leaves the loaded area, the known part of the route is computed up to a
 * standable frontier node and the remaining segment is rendered as an
 * estimated dashed line. As chunks load, the frontier moves and the estimated
 * segment shrinks.</p>
 */
@Environment(EnvType.CLIENT)
public final class PathPlanner {

    private static final long SEARCH_BUDGET_NANOS = 6_000_000L;
    private static final int MAX_EXPANSIONS_PER_TICK = 20_000;
    private static final long CHUNK_DEBOUNCE_NANOS = 250_000_000L;
    private static final long NO_PATH_MESSAGE_COOLDOWN_MS = 5_000L;

    private static final int TARGET_SCAN_XZ = 4;
    private static final int TARGET_SCAN_Y = 3;
    private static final int START_SCAN_RADIUS = 8;
    private static final int MAX_START_SCAN_DOWN = 32;

    private static final int BOUNDS_BOOST_STEP = 32;
    private static final int MAX_BOUNDS_BOOST = 128;

    private static final int FRONTIER_BACK_STEPS = 8;
    private static final int[] FRONTIER_LATERAL = {0, 2, -2, 4, -4, 8, -8};
    private static final int[] FRONTIER_SIGNS = {1, -1};
    private static final int FRONTIER_Y_RANGE = 4;
    private static final int FRONTIER_REFRESH_TICKS = 10;

    private static final int MAX_WAYPOINTS = 4096;
    private static final int MAX_RENDERED_NODES = 512;
    private static final double PATH_Y_OFFSET = 0.08D;
    private static final double TELEPORT_DISTANCE_SQR = 32.0D * 32.0D;

    private static PathPlanner instance;

    private final boolean silent;

    private ClientLevel level;
    private PathSettings settings;
    private BlockPathGraph graph;
    private DStarLite search;

    private BlockPos target;
    private BlockPos currentGoal;
    private BlockPos lastFrontier;
    private long searchGoal = Long.MIN_VALUE;
    private long searchStart = Long.MIN_VALUE;
    private boolean frontierMode;
    private int frontierRefreshCounter;

    private final List<Vec3> waypoints = new ArrayList<>();
    private final List<Vec3> unknownSegment = new ArrayList<>();
    private final List<BlockPos> expandedNodes = new ArrayList<>();
    private List<Long> lastRawPath = List.of();

    private PathStatus status = PathStatus.IDLE;
    private boolean chunkDirty;
    private long chunkDirtyAt;
    private boolean estimatedNotified;
    private long lastNoPathMessageAt;
    private int boundsBoost;
    private long lastSearchRevision = Long.MIN_VALUE;
    private long lastExpandedRevision = Long.MIN_VALUE;

    private long seenLevelEpoch;
    private long seenLoadEpoch;
    private long seenUnloadEpoch;

    /**
     * Creates an independent planner instance.
     *
     * @param silent when true, no chat feedback is sent. API callers should use
     *               a silent instance so they do not spam the debug module's
     *               messages.
     */
    public PathPlanner(boolean silent) {
        this.silent = silent;
        this.seenLevelEpoch = PathEvents.levelEpoch();
        this.seenLoadEpoch = PathEvents.chunkLoadEpoch();
        this.seenUnloadEpoch = PathEvents.chunkUnloadEpoch();
    }

    public static PathPlanner get() {
        if (instance == null) {
            instance = new PathPlanner(false);
        }
        return instance;
    }

    // ------------------------------------------------------------------
    // Target management
    // ------------------------------------------------------------------

    public void setTarget(BlockPos target) {
        this.target = target == null ? null : target.immutable();
        this.estimatedNotified = false;
        this.lastNoPathMessageAt = 0L;
        this.resetSearch();
    }

    public void clearTarget() {
        this.target = null;
        this.lastFrontier = null;
        this.frontierMode = false;
        this.resetSearch();
    }

    public void requestReplan() {
        this.resetSearch();
    }

    /** Releases all cached graph/search data. The instance cannot be reused. */
    public void dispose() {
        this.resetAll();
    }

    public BlockPos getTarget() {
        return this.target;
    }

    public boolean isTargetLoaded() {
        return this.level != null && this.target != null
                && this.level.hasChunk(this.target.getX() >> 4, this.target.getZ() >> 4);
    }

    public PathStatus getStatus() {
        return this.status;
    }

    public BlockPos getGoal() {
        return this.currentGoal;
    }

    public double getPathCost() {
        return this.search == null ? Double.POSITIVE_INFINITY : this.search.costToGoal();
    }

    public PathResult snapshot() {
        return new PathResult(
                this.status,
                this.target,
                this.currentGoal,
                this.frontierMode ? this.lastFrontier : null,
                this.getWaypoints(),
                this.getUnknownSegment(),
                this.getPathCost()
        );
    }

    public List<Vec3> getWaypoints() {
        return List.copyOf(this.waypoints);
    }

    public List<Vec3> getUnknownSegment() {
        return List.copyOf(this.unknownSegment);
    }

    public List<BlockPos> getExpandedNodes() {
        return List.copyOf(this.expandedNodes);
    }

    public Vec3 getFrontierMarker() {
        if (!this.frontierMode || this.lastFrontier == null) {
            return null;
        }
        return feetCenter(this.lastFrontier).add(0.0D, PATH_Y_OFFSET, 0.0D);
    }

    // ------------------------------------------------------------------
    // Tick
    // ------------------------------------------------------------------

    public void tick(boolean enabled, PathSettings newSettings) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel currentLevel = minecraft.level;
        LocalPlayer player = minecraft.player;

        long levelEpoch = PathEvents.levelEpoch();
        if (levelEpoch != this.seenLevelEpoch || currentLevel != this.level) {
            BlockPos previousTarget = this.target;
            boolean firstLevel = this.level == null;

            this.resetAll();
            this.level = currentLevel;
            this.seenLevelEpoch = levelEpoch;

            // A newly created API request may set its target before the first
            // tick. Preserve it on the initial level binding; only a real level
            // change clears the target.
            if (firstLevel && previousTarget != null) {
                this.target = previousTarget;
            }
        }

        long unloadEpoch = PathEvents.chunkUnloadEpoch();
        if (unloadEpoch != this.seenUnloadEpoch) {
            this.seenUnloadEpoch = unloadEpoch;

            if (this.graph != null) {
                this.graph.clearCache();
            }

            this.chunkDirty = true;
            this.chunkDirtyAt = PathEvents.lastChunkEventAt();
        }

        long loadEpoch = PathEvents.chunkLoadEpoch();
        if (loadEpoch != this.seenLoadEpoch) {
            this.seenLoadEpoch = loadEpoch;

            if (this.status == PathStatus.NO_PATH) {
                this.chunkDirty = true;
                this.chunkDirtyAt = PathEvents.lastChunkEventAt();
            }
        }

        if (!enabled || currentLevel == null || player == null || this.target == null) {
            this.clearRenderPath();
            this.status = PathStatus.IDLE;
            return;
        }

        if (this.graph == null || !newSettings.equals(this.settings)) {
            this.settings = newSettings;
            this.graph = new BlockPathGraph(currentLevel, newSettings);
            this.resetSearch();
        }

        if (this.graph.updatePlayerAbilities(player, this.settings.useJumpBoost())) {
            this.resetSearch();
        }

        if (this.chunkDirty && System.nanoTime() - this.chunkDirtyAt >= CHUNK_DEBOUNCE_NANOS) {
            this.chunkDirty = false;
            this.resetSearch();
        }

        BlockPos start = this.feetNode(player);
        if (start == null) {
            // The player is standing on an unwalkable surface (for example a
            // wide slime platform). Discard the old search state without
            // resetting the status, so the message is not repeated every tick.
            this.search = null;
            this.searchGoal = Long.MIN_VALUE;
            this.searchStart = Long.MIN_VALUE;
            this.lastRawPath = List.of();
            this.clearRenderPath();
            this.setStatus(PathStatus.NO_PATH);
            return;
        }

        double targetDistanceSqr = player.position()
                .distanceToSqr(Vec3.atBottomCenterOf(this.target));
        double maxDistance = this.settings.maxTargetDistance();

        if (targetDistanceSqr > maxDistance * maxDistance) {
            if (this.status != PathStatus.TOO_FAR) {
                this.send("msg.path.too_far",
                        "[Path] Target is too far ({} blocks, max {}).",
                        (int) Math.ceil(Math.sqrt(targetDistanceSqr)),
                        this.settings.maxTargetDistance());
            }
            this.status = PathStatus.TOO_FAR;
            this.clearRenderPath();
            return;
        }

        boolean targetLoaded = this.graph.isKnown(this.target);
        FrontierProbe probe = this.probeUnknown(player.position(), this.target);
        boolean needsFrontier = !targetLoaded || probe.foundUnknown();

        BlockPos goal;

        if (!needsFrontier) {
            BlockPos resolved = this.resolveTarget(this.target);
            if (resolved == null) {
                this.setStatus(PathStatus.NO_TARGET);
                this.clearRenderPath();
                return;
            }

            this.frontierMode = false;
            this.lastFrontier = null;
            goal = resolved;
        } else {
            if (!this.settings.estimateThroughUnknown()) {
                this.setStatus(PathStatus.OUTSIDE);
                this.clearRenderPath();
                return;
            }

            this.frontierMode = true;

            if (this.lastFrontier == null || this.frontierRefreshCounter++ >= FRONTIER_REFRESH_TICKS) {
                this.frontierRefreshCounter = 0;
                BlockPos frontier = this.findFrontier(probe, player.position(), this.target);
                if (frontier != null) {
                    this.lastFrontier = frontier;
                }
            }

            if (this.lastFrontier == null) {
                this.setStatus(PathStatus.OUTSIDE);
                this.clearRenderPath();
                return;
            }

            goal = this.lastFrontier;

            double unknownDistance = Vec3.atBottomCenterOf(goal)
                    .distanceTo(Vec3.atBottomCenterOf(this.target));
            if (unknownDistance > this.settings.maxUnknownDistance()) {
                this.setStatus(PathStatus.OUTSIDE);
                this.clearRenderPath();
                return;
            }
        }

        this.ensureSearch(start, goal);
        this.currentGoal = goal;

        if (this.search == null) {
            return;
        }

        long deadline = System.nanoTime() + SEARCH_BUDGET_NANOS;
        DStarLite.Status result = this.search.computeShortestPath(
                MAX_EXPANSIONS_PER_TICK,
                deadline
        );
        this.updateExpandedNodes();

        if (result == DStarLite.Status.DONE) {
            long revision = this.search.revision();
            if (revision != this.lastSearchRevision || this.waypoints.isEmpty()) {
                this.lastSearchRevision = revision;

                List<Long> rawPath = this.search.extractPath();
                if (rawPath.isEmpty()) {
                    this.setStatus(PathStatus.NO_PATH);
                    this.clearRenderPath();
                    return;
                }

                if (!rawPath.equals(this.lastRawPath) || this.waypoints.isEmpty()) {
                    this.lastRawPath = List.copyOf(rawPath);

                    List<Long> path = this.settings.thetaSmoothing()
                            ? ThetaSmoother.smooth(rawPath, this.graph, 256)
                            : rawPath;

                    this.setWaypoints(path);
                }
            }

            if (this.frontierMode) {
                this.setUnknownSegment(goal, this.target);
                this.setStatus(PathStatus.PARTIAL);
            } else {
                this.unknownSegment.clear();
                this.setStatus(PathStatus.READY);
            }
        } else if (result == DStarLite.Status.NO_PATH) {
            if (!this.tryExpandBounds(start, goal)) {
                this.setStatus(PathStatus.NO_PATH);
                this.clearRenderPath();
            }
        } else {
            this.setStatus(PathStatus.SEARCHING);
        }
    }

    // ------------------------------------------------------------------
    // Search session
    // ------------------------------------------------------------------

    private void ensureSearch(BlockPos start, BlockPos goal) {
        long startNode = start.asLong();
        long goalNode = goal.asLong();

        if (this.search == null
                || goalNode != this.searchGoal
                || !this.graph.contains(startNode)) {
            this.startSearch(start, goal);
            return;
        }

        if (startNode != this.searchStart) {
            BlockPos previous = BlockPos.of(this.searchStart);
            if (previous.distSqr(start) > TELEPORT_DISTANCE_SQR) {
                this.startSearch(start, goal);
            } else {
                this.search.updateStart(startNode);
                this.searchStart = startNode;

                if (!this.search.hasEstimate() && this.search.isQueueEmpty()
                        && startNode != this.searchGoal) {
                    this.startSearch(start, goal);
                }
            }
        }
    }

    private void startSearch(BlockPos start, BlockPos goal) {
        this.setSessionBounds(start, goal);
        this.search = new DStarLite(this.graph);
        this.search.reset(start.asLong(), goal.asLong());
        this.searchGoal = goal.asLong();
        this.searchStart = start.asLong();
        this.lastSearchRevision = Long.MIN_VALUE;
        this.lastExpandedRevision = Long.MIN_VALUE;
        this.lastRawPath = List.of();
        this.clearRenderPath();
        this.currentGoal = goal;
        this.status = PathStatus.SEARCHING;
    }

    /** Retries the search with a wider AABB when a detour exists outside it. */
    private boolean tryExpandBounds(BlockPos start, BlockPos goal) {
        if (this.boundsBoost >= MAX_BOUNDS_BOOST) {
            return false;
        }

        this.boundsBoost = Math.min(MAX_BOUNDS_BOOST, this.boundsBoost + BOUNDS_BOOST_STEP);
        this.startSearch(start, goal);
        return true;
    }

    private void setSessionBounds(BlockPos start, BlockPos goal) {
        int margin = Math.max(8, this.settings.searchRadius()) + this.boundsBoost;

        int minX = Math.min(start.getX(), goal.getX()) - margin;
        int maxX = Math.max(start.getX(), goal.getX()) + margin;
        int minZ = Math.min(start.getZ(), goal.getZ()) - margin;
        int maxZ = Math.max(start.getZ(), goal.getZ()) + margin;

        int minY = Math.max(this.level.getMinY(), Math.min(start.getY(), goal.getY()) - margin);
        int maxY = Math.min(this.level.getMaxY() - 1, Math.max(start.getY(), goal.getY()) + margin);

        if (minY > maxY) {
            minY = maxY;
        }

        this.graph.setBounds(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private void resetSearch() {
        this.search = null;
        this.searchGoal = Long.MIN_VALUE;
        this.searchStart = Long.MIN_VALUE;
        this.lastFrontier = null;
        this.frontierMode = false;
        this.frontierRefreshCounter = 0;
        this.chunkDirty = false;
        this.boundsBoost = 0;
        this.waypoints.clear();
        this.unknownSegment.clear();
        this.expandedNodes.clear();
        this.lastRawPath = List.of();
        this.lastSearchRevision = Long.MIN_VALUE;
        this.lastExpandedRevision = Long.MIN_VALUE;
        this.currentGoal = null;
        this.status = PathStatus.IDLE;
    }

    private void resetAll() {
        this.level = null;
        this.graph = null;
        this.search = null;
        this.searchGoal = Long.MIN_VALUE;
        this.searchStart = Long.MIN_VALUE;
        this.target = null;
        this.currentGoal = null;
        this.lastFrontier = null;
        this.frontierMode = false;
        this.frontierRefreshCounter = 0;
        this.waypoints.clear();
        this.unknownSegment.clear();
        this.expandedNodes.clear();
        this.lastRawPath = List.of();
        this.lastSearchRevision = Long.MIN_VALUE;
        this.lastExpandedRevision = Long.MIN_VALUE;
        this.status = PathStatus.IDLE;
        this.chunkDirty = false;
        this.boundsBoost = 0;
        this.estimatedNotified = false;
        this.lastNoPathMessageAt = 0L;
    }

    // ------------------------------------------------------------------
    // Player / target / frontier helpers
    // ------------------------------------------------------------------

    private BlockPos feetNode(LocalPlayer player) {
        BlockPos base = player.onGround()
                ? player.getOnPos().above()
                : BlockPos.containing(player.getX(), player.getY() + 0.001D, player.getZ());

        if (this.graph == null) {
            return base;
        }

        if (this.graph.isStandable(base)) {
            return base;
        }
        if (this.graph.isStandable(base.above())) {
            return base.above();
        }
        if (this.graph.isStandable(base.below())) {
            return base.below();
        }

        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        int scanDown = this.graph == null
                ? 8
                : Math.min(
                        MAX_START_SCAN_DOWN,
                        Math.max(8, (int) Math.ceil(this.graph.maxStepUp()) + 2)
                );

        for (int dx = -START_SCAN_RADIUS; dx <= START_SCAN_RADIUS; dx++) {
            for (int dy = -scanDown; dy <= 2; dy++) {
                for (int dz = -START_SCAN_RADIUS; dz <= START_SCAN_RADIUS; dz++) {
                    BlockPos candidate = base.offset(dx, dy, dz);
                    if (!this.graph.isStandable(candidate)) {
                        continue;
                    }

                    double distance = candidate.distSqr(base);
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        best = candidate;
                    }
                }
            }
        }

        return best;
    }

    private BlockPos resolveTarget(BlockPos raw) {
        if (this.graph.isStandable(raw)) {
            return raw;
        }
        if (this.graph.isStandable(raw.above())) {
            return raw.above();
        }
        if (this.graph.isStandable(raw.below())) {
            return raw.below();
        }

        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;

        for (int dx = -TARGET_SCAN_XZ; dx <= TARGET_SCAN_XZ; dx++) {
            for (int dz = -TARGET_SCAN_XZ; dz <= TARGET_SCAN_XZ; dz++) {
                for (int dy = -TARGET_SCAN_Y; dy <= TARGET_SCAN_Y; dy++) {
                    BlockPos candidate = raw.offset(dx, dy, dz);
                    if (!this.graph.isStandable(candidate)) {
                        continue;
                    }

                    double distance = candidate.distSqr(raw);
                    if (distance < bestDistance) {
                        bestDistance = distance;
                        best = candidate;
                    }
                }
            }
        }

        return best;
    }

    private FrontierProbe probeUnknown(Vec3 from, BlockPos target) {
        double targetX = target.getX() + 0.5D;
        double targetZ = target.getZ() + 0.5D;
        double dx = targetX - from.x;
        double dz = targetZ - from.z;
        double length = Math.sqrt(dx * dx + dz * dz);

        if (length < 1.0E-4D) {
            boolean unknown = !isChunkLoaded(Mth.floor(from.x), Mth.floor(from.z));
            return new FrontierProbe(from.x, from.y, from.z, unknown);
        }

        double step = 0.5D;
        double lastX = from.x;
        double lastZ = from.z;
        double lastT = 0.0D;

        for (double t = step; t <= length; t += step) {
            double x = from.x + dx / length * t;
            double z = from.z + dz / length * t;

            if (!isChunkLoaded(Mth.floor(x), Mth.floor(z))) {
                double y = from.y + (target.getY() + 0.5D - from.y) * (lastT / length);
                return new FrontierProbe(lastX, y, lastZ, true);
            }

            lastX = x;
            lastZ = z;
            lastT = t;
        }

        if (!isChunkLoaded(target.getX(), target.getZ())) {
            double y = from.y + (target.getY() + 0.5D - from.y) * (lastT / length);
            return new FrontierProbe(lastX, y, lastZ, true);
        }

        double y = from.y + (target.getY() + 0.5D - from.y);
        return new FrontierProbe(lastX, y, lastZ, false);
    }

    private BlockPos findFrontier(FrontierProbe probe, Vec3 from, BlockPos target) {
        if (!probe.foundUnknown()) {
            return null;
        }

        double dx = target.getX() + 0.5D - from.x;
        double dz = target.getZ() + 0.5D - from.z;
        double length = Math.sqrt(dx * dx + dz * dz);

        if (length < 1.0E-4D) {
            return null;
        }

        double directionX = dx / length;
        double directionZ = dz / length;
        double perpendicularX = -directionZ;
        double perpendicularZ = directionX;
        int baseY = Mth.floor(probe.y());

        for (int back = 0; back <= FRONTIER_BACK_STEPS; back++) {
            for (int lateral : FRONTIER_LATERAL) {
                int blockX = Mth.floor(probe.x() - directionX * back + perpendicularX * lateral);
                int blockZ = Mth.floor(probe.z() - directionZ * back + perpendicularZ * lateral);

                for (int offset = 0; offset <= FRONTIER_Y_RANGE; offset++) {
                    for (int sign : FRONTIER_SIGNS) {
                        if (offset == 0 && sign < 0) {
                            continue;
                        }

                        BlockPos candidate = new BlockPos(blockX, baseY + sign * offset, blockZ);
                        if (this.graph.isStandable(candidate)) {
                            return candidate;
                        }
                    }
                }
            }
        }

        return null;
    }

    private boolean isChunkLoaded(int blockX, int blockZ) {
        return this.level != null && this.level.hasChunk(blockX >> 4, blockZ >> 4);
    }

    // ------------------------------------------------------------------
    // Waypoints and rendering data
    // ------------------------------------------------------------------

    private void setWaypoints(List<Long> path) {
        this.waypoints.clear();

        int limit = Math.min(path.size(), MAX_WAYPOINTS);
        for (int index = 0; index < limit; index++) {
            this.waypoints.add(feetCenter(BlockPos.of(path.get(index)))
                    .add(0.0D, PATH_Y_OFFSET, 0.0D));
        }
    }

    private void setUnknownSegment(BlockPos from, BlockPos to) {
        this.unknownSegment.clear();
        this.unknownSegment.add(feetCenter(from).add(0.0D, PATH_Y_OFFSET, 0.0D));
        this.unknownSegment.add(feetCenter(to).add(0.0D, PATH_Y_OFFSET, 0.0D));
    }

    private Vec3 feetCenter(BlockPos pos) {
        double y = this.graph != null ? this.graph.feetHeight(pos) : pos.getY();
        return new Vec3(pos.getX() + 0.5D, y, pos.getZ() + 0.5D);
    }

    private void updateExpandedNodes() {
        if (this.search == null) {
            this.expandedNodes.clear();
            this.lastExpandedRevision = Long.MIN_VALUE;
            return;
        }

        long revision = this.search.revision();
        if (revision == this.lastExpandedRevision) {
            return;
        }
        this.lastExpandedRevision = revision;
        this.expandedNodes.clear();

        List<Long> nodes = this.search.expandedNodes();
        int limit = Math.min(nodes.size(), MAX_RENDERED_NODES);

        for (int index = 0; index < limit; index++) {
            this.expandedNodes.add(BlockPos.of(nodes.get(index)));
        }
    }

    public void clearRenderPath() {
        this.waypoints.clear();
        this.unknownSegment.clear();
        this.expandedNodes.clear();
        this.currentGoal = null;
        this.lastRawPath = List.of();
        this.lastExpandedRevision = Long.MIN_VALUE;
    }

    // ------------------------------------------------------------------
    // PathStatus messages
    // ------------------------------------------------------------------

    private void setStatus(PathStatus newStatus) {
        if (this.status == newStatus) {
            return;
        }

        this.status = newStatus;

        switch (newStatus) {
            case PARTIAL -> {
                if (!this.estimatedNotified) {
                    this.estimatedNotified = true;
                    this.send("msg.path.estimated",
                            "[Path] Route crosses unloaded chunks; showing an estimated segment.");
                }
            }
            case NO_PATH -> {
                long now = System.currentTimeMillis();
                if (now - this.lastNoPathMessageAt >= NO_PATH_MESSAGE_COOLDOWN_MS) {
                    this.lastNoPathMessageAt = now;
                    this.send("msg.path.no_path", "[Path] No path found.");
                }
            }
            case OUTSIDE -> this.send("msg.path.target_outside",
                    "[Path] Target is outside the known area.");
            case NO_TARGET -> this.send("msg.path.target_invalid",
                    "[Path] Target is not a walkable position.");
            default -> {
            }
        }
    }

    private void send(String key, String fallback, Object... args) {
        if (this.silent) {
            return;
        }

        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }

        player.sendSystemMessage(Component.literal(
                Prefix.PREFIX + Lang.tr(key, fallback, args)
        ));
    }

    private record FrontierProbe(double x, double y, double z, boolean foundUnknown) {
    }
}
