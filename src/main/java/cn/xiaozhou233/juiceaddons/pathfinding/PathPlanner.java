package cn.xiaozhou233.juiceaddons.pathfinding;

import cn.xiaozhou233.juiceaddons.JuiceAddons;
import cn.xiaozhou233.juiceaddons.util.Lang;
import cn.xiaozhou233.juiceaddons.util.Prefix;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/**
 * Owns the active pathfinding session: target, D* Lite state, chunk invalidation and the rendered
 * waypoints.
 *
 * <p>Only loaded chunks are searched. When the target (or the direct line to it) leaves the loaded
 * area, the known part of the route is computed up to a standable frontier node and the remaining
 * segment is rendered as an estimated dashed line. As chunks load, the frontier moves and the
 * estimated segment shrinks.
 *
 * <p>If the target is loaded but unreachable (a separate terrain component, water, a parkour-only
 * spot), a bounded forward A* returns the reachable path closest to the target instead of
 * discarding everything, mirroring Baritone's best-so-far behaviour.
 */
@Environment(EnvType.CLIENT)
public final class PathPlanner {

  private static final long SEARCH_BUDGET_NANOS = 6_000_000L;
  private static final int MAX_EXPANSIONS_PER_TICK = 20_000;
  private static final long CHUNK_DEBOUNCE_NANOS = 250_000_000L;
  private static final long NO_PATH_MESSAGE_COOLDOWN_MS = 5_000L;

  private static final int TARGET_SCAN_XZ = 4;
  private static final int TARGET_SCAN_Y = 3;
  private static final int START_SCAN_RADIUS = 4;
  private static final int MAX_START_SCAN_DOWN = 16;
  private static final long START_SCAN_RETRY_NANOS = 500_000_000L;

  private static final int BOUNDS_BOOST_STEP = 32;
  private static final int MAX_BOUNDS_BOOST = 128;

  private static final int FRONTIER_BACK_STEPS = 8;
  private static final int[] FRONTIER_LATERAL = {0, 2, -2, 4, -4, 8, -8};
  private static final int FRONTIER_Y_RANGE = 4;
  private static final int FRONTIER_SPAN_MARGIN = 32;
  private static final int FRONTIER_REFRESH_TICKS = 5;
  private static final double FRONTIER_REFRESH_DISTANCE = 8.0D;

  private static final int MAX_WAYPOINTS = 4096;
  private static final int MAX_RENDERED_NODES = 512;
  private static final double PATH_Y_OFFSET = 0.08D;
  private static final double TELEPORT_DISTANCE_SQR = 32.0D * 32.0D;
  private static final double BEST_EFFORT_REFRESH_DISTANCE = 8.0D;
  private static final long BEST_EFFORT_REFRESH_NANOS = 250_000_000L;
  private static final long BEST_EFFORT_RETRY_NANOS = 1_000_000_000L;
  private static final long STABLE_PATH_REFRESH_NANOS = 1_000_000_000L;
  private static final double STABLE_PATH_REFRESH_DISTANCE = 8.0D;
  private static final double STABLE_PATH_MAX_OFFSET_SQR = 4.0D;

  private static PathPlanner instance;

  private final boolean silent;
  private final List<Vec3> waypoints = new ArrayList<>();
  private final List<Vec3> unknownSegment = new ArrayList<>();
  private final List<BlockPos> expandedNodes = new ArrayList<>();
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
  private boolean frontierDirty;
  private List<Long> lastRawPath = List.of();
  private List<Long> stablePath = List.of();
  private long stableGoal = Long.MIN_VALUE;
  private long stableAnchor = Long.MIN_VALUE;
  private long stableComputedAt;
  private List<Long> bestEffortPath = List.of();
  private long bestEffortAnchor = Long.MIN_VALUE;
  private long bestEffortGoal = Long.MIN_VALUE;
  private long bestEffortComputedAt;
  private boolean bestEffortStale;

  private PathStatus status = PathStatus.IDLE;
  private boolean chunkDirty;
  private long chunkDirtyAt;
  private boolean startScanFailed;
  private long startScanRetryAt;
  private boolean estimatedNotified;
  private long lastNoPathMessageAt;
  private int boundsBoost;
  private long lastSearchRevision = Long.MIN_VALUE;
  private long lastExpandedRevision = Long.MIN_VALUE;
  private boolean collectExpandedNodes;

  private long seenLevelEpoch;
  private long seenLoadEpoch;
  private long seenUnloadSequence;

  /**
   * Creates an independent planner instance.
   *
   * @param silent when true, no chat feedback is sent. API callers should use a silent instance so
   *     they do not spam the debug module's messages.
   */
  public PathPlanner(boolean silent) {
    this.silent = silent;
    this.seenLevelEpoch = PathEvents.levelEpoch();
    this.seenLoadEpoch = PathEvents.chunkLoadEpoch();
    this.seenUnloadSequence = PathEvents.chunkEventSequence();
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

  private static boolean isInChunk(BlockPos pos, PathEvents.ChunkEvent event) {
    return pos != null && (pos.getX() >> 4) == event.x() && (pos.getZ() >> 4) == event.z();
  }

  public void clearTarget() {
    this.target = null;
    this.lastFrontier = null;
    this.frontierMode = false;
    this.resetSearch();
  }

  public void requestReplan() {
    if (this.graph != null) {
      this.graph.clearCache();
    }

    this.resetSearch();
  }

  /** Releases all cached graph/search data. The instance cannot be reused. */
  public void dispose() {
    this.resetAll();
  }

  public BlockPos getTarget() {
    return this.target;
  }

  public void setTarget(BlockPos target) {
    this.target = target == null ? null : target.immutable();
    this.estimatedNotified = false;
    this.lastNoPathMessageAt = 0L;

    if (this.graph != null) {
      this.graph.clearCache();
    }

    this.resetSearch();
  }

  public boolean isTargetLoaded() {
    return this.target != null
        && BlockPathGraph.isChunkLoaded(
            this.level, this.target.getX() >> 4, this.target.getZ() >> 4);
  }

  public PathStatus getStatus() {
    return this.status;
  }

  private void setStatus(PathStatus newStatus) {
    if (this.status == newStatus) {
      return;
    }

    this.status = newStatus;

    switch (newStatus) {
      case PARTIAL -> {
        if (!this.estimatedNotified) {
          this.estimatedNotified = true;
          this.send(
              "msg.path.estimated",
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
      case OUTSIDE ->
          this.send("msg.path.target_outside", "[Path] Target is outside the known area.");
      case NO_TARGET ->
          this.send("msg.path.target_invalid", "[Path] Target is not a walkable position.");
      default -> {}
    }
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
        this.waypoints,
        this.unknownSegment,
        this.getPathCost());
  }

  public List<Vec3> getWaypoints() {
    return List.copyOf(this.waypoints);
  }

  private void setWaypoints(List<Long> path) {
    this.waypoints.clear();

    int limit = Math.min(path.size(), MAX_WAYPOINTS);
    for (int index = 0; index < limit; index++) {
      this.waypoints.add(feetCenter(BlockPos.of(path.get(index))).add(0.0D, PATH_Y_OFFSET, 0.0D));
    }
  }

  /**
   * Reuses the previous smoothed polyline while the route ahead is unchanged.
   *
   * <p>Theta* is recomputed from the current start every time the search revision changes. Since the
   * start moves every tick, the greedy "farthest visible node" choice changes and the line bends
   * again on every update, which makes the rendered path and any follower's aim wobble. As long as
   * the next cached waypoint is still part of the freshly extracted raw path, the cached line is
   * still valid: keep it and just drop the nodes the player has already reached.
   *
   * @return the cached (trimmed) path, or {@code null} when a fresh path must be computed
   */
  private List<Long> stabilizePath(List<Long> rawPath, BlockPos start, BlockPos goal) {
    long goalNode = goal.asLong();

    if (this.stablePath.isEmpty() || this.stableGoal != goalNode) {
      return null;
    }

    long now = System.nanoTime();
    if (now - this.stableComputedAt >= STABLE_PATH_REFRESH_NANOS) {
      return null;
    }

    if (this.stableAnchor != Long.MIN_VALUE
        && BlockPos.of(this.stableAnchor).distSqr(start)
            > STABLE_PATH_REFRESH_DISTANCE * STABLE_PATH_REFRESH_DISTANCE) {
      return null;
    }

    if (this.stablePath.size() == 1) {
      return rawPath.contains(this.stablePath.get(0)) ? this.stablePath : null;
    }

    // Keep the segment the player is standing on, not the closest node. A
    // straight Theta* path is often just [start, goal]; picking the closest
    // node would collapse it to the goal at the half-way point.
    int bestSegment = 0;
    double bestDistance = Double.MAX_VALUE;
    for (int index = 0; index + 1 < this.stablePath.size(); index++) {
      BlockPos from = BlockPos.of(this.stablePath.get(index));
      BlockPos to = BlockPos.of(this.stablePath.get(index + 1));
      double dx = to.getX() - from.getX();
      double dz = to.getZ() - from.getZ();
      double lengthSqr = dx * dx + dz * dz;
      double t =
          lengthSqr <= 1.0E-6D
              ? 0.0D
              : Math.max(
                  0.0D,
                  Math.min(
                      1.0D,
                      ((start.getX() - from.getX()) * dx + (start.getZ() - from.getZ()) * dz)
                          / lengthSqr));
      double offsetX = from.getX() + dx * t - start.getX();
      double offsetY = from.getY() + (to.getY() - from.getY()) * t - start.getY();
      double offsetZ = from.getZ() + dz * t - start.getZ();
      double distance = offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ;

      if (distance < bestDistance) {
        bestDistance = distance;
        bestSegment = index;
      }
    }

    if (bestDistance > STABLE_PATH_MAX_OFFSET_SQR) {
      // The player has moved away from the cached line; re-centre the path.
      return null;
    }

    // A few nodes ahead must still be part of the freshly extracted route;
    // this keeps the cache responsive when the route actually changes.
    int checkLimit = Math.min(bestSegment + 4, this.stablePath.size());
    for (int index = bestSegment + 1; index < checkLimit; index++) {
      if (!rawPath.contains(this.stablePath.get(index))) {
        return null;
      }
    }

    List<Long> trimmed = new ArrayList<>(this.stablePath.size() - bestSegment);
    for (int index = bestSegment; index < this.stablePath.size(); index++) {
      trimmed.add(this.stablePath.get(index));
    }

    this.stablePath = List.copyOf(trimmed);
    return this.stablePath;
  }

  public List<Vec3> getUnknownSegment() {
    return List.copyOf(this.unknownSegment);
  }

  // ------------------------------------------------------------------
  // Tick
  // ------------------------------------------------------------------

  public List<BlockPos> getExpandedNodes() {
    return List.copyOf(this.expandedNodes);
  }

  // ------------------------------------------------------------------
  // Search session
  // ------------------------------------------------------------------

  /**
   * Enables collection of the (up to 512) expanded search nodes. Only the debug renderer needs
   * these; API requests and AutoWalk leave it off to avoid allocating hundreds of BlockPos
   * objects on every search revision.
   */
  public void setCollectExpandedNodes(boolean collect) {
    this.collectExpandedNodes = collect;

    if (!collect) {
      this.expandedNodes.clear();
      this.lastExpandedRevision = Long.MIN_VALUE;
    }
  }

  public Vec3 getFrontierMarker() {
    if (!this.frontierMode || this.lastFrontier == null) {
      return null;
    }
    return feetCenter(this.lastFrontier).add(0.0D, PATH_Y_OFFSET, 0.0D);
  }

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
      this.seenUnloadSequence = PathEvents.chunkEventSequence();

      // A newly created API request may set its target before the first
      // tick. Preserve it on the initial level binding; only a real level
      // change clears the target.
      if (firstLevel && previousTarget != null) {
        this.target = previousTarget;
      }
    }

    long unloadSequence = PathEvents.chunkEventSequence();
    long loadEpoch = PathEvents.chunkLoadEpoch();

    if (!enabled || currentLevel == null || player == null || this.target == null) {
      // Do not keep caches or react to chunk events while there is no
      // active path. Background unload invalidation used to run even when
      // the module was off and could cause periodic client hitches.
      this.graph = null;
      this.resetSearch();
      this.seenUnloadSequence = unloadSequence;
      this.seenLoadEpoch = loadEpoch;
      return;
    }

    if (unloadSequence != this.seenUnloadSequence) {
      List<PathEvents.ChunkEvent> unloads = PathEvents.unloadsAfter(this.seenUnloadSequence);
      this.seenUnloadSequence = unloadSequence;

      for (PathEvents.ChunkEvent event : unloads) {
        if (this.graph != null) {
          // Epoch-based invalidation is O(1); it only marks the
          // chunk's cached entries stale instead of scanning the
          // whole cache.
          this.graph.invalidateChunk(new ChunkPos(event.x(), event.z()));
        }

        if (this.isUnloadRelevant(event, player)) {
          this.chunkDirty = true;
          this.chunkDirtyAt = PathEvents.lastChunkEventAt();
        }
      }
    }

    if (loadEpoch != this.seenLoadEpoch) {
      this.seenLoadEpoch = loadEpoch;

      // Chunks that were unknown when the frontier was probed may have
      // loaded since. Re-probe the boundary so a PARTIAL route extends
      // instead of waiting for the player to walk up to the old frontier.
      if (this.frontierMode) {
        this.frontierDirty = true;
      }

      // A best-effort partial path may become complete once the missing
      // chunks arrive; recompute it (throttled) without dropping the path.
      if (this.bestEffortComputedAt != 0L) {
        this.bestEffortStale = true;
      }

      if (this.status == PathStatus.NO_PATH) {
        this.chunkDirty = true;
        this.chunkDirtyAt = PathEvents.lastChunkEventAt();
      }
    }

    if (this.graph == null || !newSettings.equals(this.settings)) {
      this.settings = newSettings;
      this.graph = new BlockPathGraph(currentLevel, newSettings);
      this.resetSearch();
    }

    if (this.graph.updatePlayerAbilities(player)) {
      this.resetSearch();
    }

    if (this.chunkDirty && System.nanoTime() - this.chunkDirtyAt >= CHUNK_DEBOUNCE_NANOS) {
      this.chunkDirty = false;
      this.resetSearch();
    }

    if (this.startScanFailed && System.nanoTime() < this.startScanRetryAt) {
      // Standing on an unwalkable surface (for example a wide slime
      // platform). Do not rescan thousands of blocks every tick.
      this.setStatus(PathStatus.NO_PATH);
      this.clearRenderPath();
      return;
    }

    BlockPos start = this.feetNode(player);
    if (start == null) {
      // The player is standing on an unwalkable surface. Discard the old
      // search state without resetting the status, so the message is not
      // repeated every tick.
      this.startScanFailed = true;
      this.startScanRetryAt = System.nanoTime() + START_SCAN_RETRY_NANOS;
      this.search = null;
      this.searchGoal = Long.MIN_VALUE;
      this.searchStart = Long.MIN_VALUE;
      this.lastRawPath = List.of();
      this.clearBestEffort();
      this.clearRenderPath();
      this.setStatus(PathStatus.NO_PATH);
      return;
    }

    this.startScanFailed = false;

    double targetDistanceSqr = player.position().distanceToSqr(Vec3.atBottomCenterOf(this.target));
    double maxDistance = this.settings.maxTargetDistance();

    if (targetDistanceSqr > maxDistance * maxDistance) {
      if (this.status != PathStatus.TOO_FAR) {
        this.send(
            "msg.path.too_far",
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
      this.frontierDirty = false;
      goal = resolved;
    } else {
      if (!this.settings.estimateThroughUnknown()) {
        this.setStatus(PathStatus.OUTSIDE);
        this.clearRenderPath();
        return;
      }

      this.frontierMode = true;

      if (this.shouldRefreshFrontier(player)) {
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
    }

    this.ensureSearch(start, goal);
    this.currentGoal = goal;

    if (this.search == null) {
      return;
    }

    long deadline = System.nanoTime() + SEARCH_BUDGET_NANOS;
    DStarLite.Status result = this.search.computeShortestPath(MAX_EXPANSIONS_PER_TICK, deadline);
    this.updateExpandedNodes();

    if (result == DStarLite.Status.DONE) {
      long revision = this.search.revision();
      if (revision != this.lastSearchRevision || this.waypoints.isEmpty()) {
        this.lastSearchRevision = revision;

        List<Long> rawPath = this.search.extractPath();
        if (rawPath.isEmpty()) {
          if (this.status != PathStatus.NO_PATH) {
            this.logNoPath(player, start, goal, targetLoaded, needsFrontier, probe);
          }
          this.setStatus(PathStatus.NO_PATH);
          this.clearRenderPath();
          return;
        }

        if (!rawPath.equals(this.lastRawPath) || this.waypoints.isEmpty()) {
          this.lastRawPath = List.copyOf(rawPath);

          List<Long> path = this.stabilizePath(rawPath, start, goal);
          if (path == null) {
            path =
                this.settings.thetaSmoothing()
                    ? ThetaSmoother.smooth(rawPath, this.graph, 128)
                    : rawPath;
            this.stablePath = List.copyOf(path);
            this.stableGoal = goal.asLong();
            this.stableAnchor = start.asLong();
            this.stableComputedAt = System.nanoTime();
          }

          this.setWaypoints(path);
        }
      }

      if (this.frontierMode) {
        this.clearBestEffort();
        this.setUnknownSegment(goal, this.target);
        if (this.status != PathStatus.PARTIAL) {
          this.logPartial(player, start, goal);
        }
        this.setStatus(PathStatus.PARTIAL);
      } else {
        this.clearBestEffort();
        this.unknownSegment.clear();
        this.setStatus(PathStatus.READY);
      }
    } else if (result == DStarLite.Status.NO_PATH) {
      if (!this.tryExpandBounds(start, goal)) {
        if (this.tryBestEffort(start, goal, player)) {
          return;
        }
        if (this.status != PathStatus.NO_PATH) {
          this.logNoPath(player, start, goal, targetLoaded, needsFrontier, probe);
        }
        this.setStatus(PathStatus.NO_PATH);
        this.clearRenderPath();
      }
    } else {
      this.setStatus(PathStatus.SEARCHING);
    }
  }

  /**
   * Baritone-style fallback: when no complete route exists, walk as far toward the target as the
   * loaded graph allows instead of reporting nothing. The result is exposed as a {@link
   * PathStatus#PARTIAL} path ending at the closest reachable node.
   */
  private boolean tryBestEffort(BlockPos start, BlockPos goal, LocalPlayer player) {
    if (!this.settings.estimateThroughUnknown()) {
      return false;
    }

    long startNode = start.asLong();
    long goalNode = goal.asLong();
    long now = System.nanoTime();
    long elapsed = now - this.bestEffortComputedAt;
    boolean sameGoal = this.bestEffortGoal == goalNode;
    boolean sameStart = this.bestEffortAnchor == startNode;
    boolean staleDue = this.bestEffortStale && elapsed >= BEST_EFFORT_REFRESH_NANOS;
    boolean moved =
        !sameStart
            && BlockPos.of(this.bestEffortAnchor).distSqr(start)
                > BEST_EFFORT_REFRESH_DISTANCE * BEST_EFFORT_REFRESH_DISTANCE;

    if (!this.bestEffortPath.isEmpty() && sameGoal && !staleDue) {
      if (!(moved && elapsed >= BEST_EFFORT_REFRESH_NANOS)) {
        this.applyBestEffort(player);
        return true;
      }
    }

    // Negative cache: do not run A* every tick for a target that made no progress.
    if (this.bestEffortPath.isEmpty()
        && sameGoal
        && sameStart
        && !staleDue
        && elapsed < BEST_EFFORT_RETRY_NANOS) {
      return false;
    }

    List<Long> path =
        BestEffortSearch.find(
            this.graph, startNode, this.target.asLong(), now + SEARCH_BUDGET_NANOS);
    this.bestEffortAnchor = startNode;
    this.bestEffortGoal = goalNode;
    this.bestEffortComputedAt = now;
    this.bestEffortStale = false;

    if (path.isEmpty()) {
      this.bestEffortPath = List.of();
      return false;
    }

    this.bestEffortPath = List.copyOf(path);
    this.applyBestEffort(player);
    return true;
  }

  private void applyBestEffort(LocalPlayer player) {
    if (this.bestEffortPath.isEmpty()) {
      return;
    }

    List<Long> path = this.bestEffortPath;
    if (!path.equals(this.lastRawPath)) {
      this.lastRawPath = List.copyOf(path);
      this.setWaypoints(
          this.settings.thetaSmoothing()
              ? ThetaSmoother.smooth(path, this.graph, 128)
              : path);
    }

    BlockPos endpoint = BlockPos.of(path.get(path.size() - 1));
    this.currentGoal = endpoint;

    if (endpoint.equals(this.target)) {
      this.unknownSegment.clear();
      this.frontierMode = false;
      this.lastFrontier = null;
      this.setStatus(PathStatus.READY);
      return;
    }

    this.lastFrontier = endpoint;
    this.frontierMode = true;
    this.setUnknownSegment(endpoint, this.target);

    if (this.status != PathStatus.PARTIAL) {
      this.logPartial(player, BlockPos.of(path.get(0)), endpoint);
    }
    this.setStatus(PathStatus.PARTIAL);
  }

  private void logPartial(LocalPlayer player, BlockPos start, BlockPos goal) {
    JuiceAddons.LOGGER.info(
        "[Path] partial: player={} start={} target={} frontier={} distance={}",
        player.position(),
        start,
        this.target,
        goal,
        Vec3.atBottomCenterOf(goal).distanceTo(Vec3.atBottomCenterOf(this.target)));
  }

  private void logNoPath(
      LocalPlayer player,
      BlockPos start,
      BlockPos goal,
      boolean targetLoaded,
      boolean needsFrontier,
      FrontierProbe probe) {
    JuiceAddons.LOGGER.info(
        "[Path] no path: player={} start={} target={} goal={} targetLoaded={} needsFrontier={}"
            + " probeUnknown={} frontier={} boost={}",
        player.position(),
        start,
        this.target,
        goal,
        targetLoaded,
        needsFrontier,
        probe.foundUnknown(),
        this.lastFrontier,
        this.boundsBoost);
  }

  private void ensureSearch(BlockPos start, BlockPos goal) {
    long startNode = start.asLong();
    long goalNode = goal.asLong();

    if (this.search == null || goalNode != this.searchGoal || !this.graph.contains(startNode)) {
      boolean keepPath =
          this.search != null
              && goalNode != this.searchGoal
              && this.graph.contains(startNode)
              && !this.waypoints.isEmpty();
      this.startSearch(start, goal, keepPath);
      return;
    }

    if (startNode != this.searchStart) {
      BlockPos previous = BlockPos.of(this.searchStart);
      if (previous.distSqr(start) > TELEPORT_DISTANCE_SQR) {
        this.startSearch(start, goal);
      } else {
        this.search.updateStart(startNode);
        this.searchStart = startNode;

        if (!this.search.hasEstimate()
            && this.search.isQueueEmpty()
            && startNode != this.searchGoal) {
          this.startSearch(start, goal);
        }
      }
    }
  }

  private void startSearch(BlockPos start, BlockPos goal) {
    this.startSearch(start, goal, false);
  }

  private void startSearch(BlockPos start, BlockPos goal, boolean keepPath) {
    this.setSessionBounds(start, goal);
    this.search = new DStarLite(this.graph);
    this.search.reset(start.asLong(), goal.asLong());
    this.searchGoal = goal.asLong();
    this.searchStart = start.asLong();
    this.lastSearchRevision = Long.MIN_VALUE;
    this.lastExpandedRevision = Long.MIN_VALUE;

    if (keepPath) {
      // Keep following the previous path while the new goal is searched.
      // This avoids a full stop whenever the unloaded-chunk frontier or
      // the resolved target changes.
      this.expandedNodes.clear();
    } else {
      this.lastRawPath = List.of();
      this.clearBestEffort();
      this.clearRenderPath();
    }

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

  // ------------------------------------------------------------------
  // Player / target / frontier helpers
  // ------------------------------------------------------------------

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
    this.frontierDirty = false;
    this.chunkDirty = false;
    this.boundsBoost = 0;
    this.startScanFailed = false;
    this.startScanRetryAt = 0L;
    this.waypoints.clear();
    this.unknownSegment.clear();
    this.expandedNodes.clear();
    this.lastRawPath = List.of();
    this.stablePath = List.of();
    this.stableGoal = Long.MIN_VALUE;
    this.stableAnchor = Long.MIN_VALUE;
    this.stableComputedAt = 0L;
    this.clearBestEffort();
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
    this.frontierDirty = false;
    this.waypoints.clear();
    this.unknownSegment.clear();
    this.expandedNodes.clear();
    this.lastRawPath = List.of();
    this.stablePath = List.of();
    this.stableGoal = Long.MIN_VALUE;
    this.stableAnchor = Long.MIN_VALUE;
    this.stableComputedAt = 0L;
    this.clearBestEffort();
    this.lastSearchRevision = Long.MIN_VALUE;
    this.lastExpandedRevision = Long.MIN_VALUE;
    this.status = PathStatus.IDLE;
    this.chunkDirty = false;
    this.boundsBoost = 0;
    this.estimatedNotified = false;
    this.lastNoPathMessageAt = 0L;
  }

  private void clearBestEffort() {
    this.bestEffortPath = List.of();
    this.bestEffortAnchor = Long.MIN_VALUE;
    this.bestEffortGoal = Long.MIN_VALUE;
    this.bestEffortComputedAt = 0L;
    this.bestEffortStale = false;
  }

  /**
   * The frontier is a stable goal, not a value that should advance every few ticks. Moving it too
   * often restarts D* Lite and makes a long walker stop-and-go; only advance it when it becomes
   * invalid or the player gets close enough that the next frontier is actually useful.
   */
  private boolean shouldRefreshFrontier(LocalPlayer player) {
    if (this.frontierDirty) {
      this.frontierDirty = false;
      return true;
    }

    if (this.lastFrontier == null || !this.graph.isStandable(this.lastFrontier)) {
      this.frontierRefreshCounter = 0;
      return true;
    }

    Vec3 playerPos = player.position();
    Vec3 toFrontier = Vec3.atBottomCenterOf(this.lastFrontier).subtract(playerPos);
    Vec3 toTarget = Vec3.atBottomCenterOf(this.target).subtract(playerPos);

    boolean near = toFrontier.lengthSqr() <= FRONTIER_REFRESH_DISTANCE * FRONTIER_REFRESH_DISTANCE;
    boolean behind =
        toFrontier.lengthSqr() > 4.0D
            && toTarget.lengthSqr() > 1.0E-4D
            && toFrontier.normalize().dot(toTarget.normalize()) < -0.1D;

    if (!near && !behind) {
      return false;
    }

    if (this.frontierRefreshCounter++ < FRONTIER_REFRESH_TICKS) {
      return false;
    }

    this.frontierRefreshCounter = 0;
    return true;
  }

  private BlockPos feetNode(LocalPlayer player) {
    BlockPos base =
        player.onGround()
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
    int scanDown =
        this.graph == null
            ? 8
            : Math.min(
                MAX_START_SCAN_DOWN, Math.max(8, (int) Math.ceil(this.graph.maxStepUp()) + 2));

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

    // Prefer the player's feet and the interpolated ray height before
    // scanning the whole column. The ray height alone fails whenever the
    // target is far above/below the walkable surface at the boundary (for
    // example a target on a mountain while the player is on the plain).
    int playerY = Mth.floor(from.y);
    int probeY = Mth.floor(probe.y());
    int minY = this.level.getMinY();
    int maxY = this.level.getMaxY() - 2;

    BlockPos candidate =
        findFrontierAtHeight(
            probe,
            directionX,
            directionZ,
            perpendicularX,
            perpendicularZ,
            playerY,
            FRONTIER_Y_RANGE);
    if (candidate == null) {
      candidate =
          findFrontierAtHeight(
              probe,
              directionX,
              directionZ,
              perpendicularX,
              perpendicularZ,
              probeY,
              FRONTIER_Y_RANGE);
    }
    if (candidate == null) {
      int lowest = Math.max(minY, Math.min(playerY, probeY) - FRONTIER_SPAN_MARGIN);
      int highest = Math.min(maxY, Math.max(playerY, probeY) + FRONTIER_SPAN_MARGIN);
      candidate =
          findFrontierAtHeight(
              probe,
              directionX,
              directionZ,
              perpendicularX,
              perpendicularZ,
              playerY,
              Math.max(playerY - lowest, highest - playerY));
    }

    return candidate;
  }

  private BlockPos findFrontierAtHeight(
      FrontierProbe probe,
      double directionX,
      double directionZ,
      double perpendicularX,
      double perpendicularZ,
      int baseY,
      int range) {
    int minY = this.level.getMinY();
    int maxY = this.level.getMaxY() - 2;
    int lowest = Math.max(minY, baseY - range);
    int highest = Math.min(maxY, baseY + range);

    for (int back = 0; back <= FRONTIER_BACK_STEPS; back++) {
      for (int lateral : FRONTIER_LATERAL) {
        int blockX = Mth.floor(probe.x() - directionX * back + perpendicularX * lateral);
        int blockZ = Mth.floor(probe.z() - directionZ * back + perpendicularZ * lateral);

        BlockPos candidate = standableInSpan(blockX, blockZ, lowest, highest, baseY);
        if (candidate != null) {
          return candidate;
        }
      }
    }

    return null;
  }

  /** Closest standable node in the column, expanding up and down from {@code nearY}. */
  private BlockPos standableInSpan(int x, int z, int lowest, int highest, int nearY) {
    for (int offset = 0; offset <= Math.max(nearY - lowest, highest - nearY); offset++) {
      int below = nearY - offset;
      if (below >= lowest && this.graph.isStandable(new BlockPos(x, below, z))) {
        return new BlockPos(x, below, z);
      }

      int above = nearY + offset;
      if (offset != 0 && above <= highest && this.graph.isStandable(new BlockPos(x, above, z))) {
        return new BlockPos(x, above, z);
      }
    }

    return null;
  }

  // ------------------------------------------------------------------
  // Waypoints and rendering data
  // ------------------------------------------------------------------

  private boolean isChunkLoaded(int blockX, int blockZ) {
    return BlockPathGraph.isChunkLoaded(this.level, blockX >> 4, blockZ >> 4);
  }

  /**
   * True when the unloaded chunk can affect the remaining plan. Chunks that unload behind the
   * player are irrelevant and must not wipe a valid path.
   */
  private boolean isUnloadRelevant(PathEvents.ChunkEvent event, LocalPlayer player) {
    if (isInChunk(this.currentGoal, event) || isInChunk(this.lastFrontier, event)) {
      return true;
    }

    if (!this.frontierMode && isInChunk(this.target, event)) {
      return true;
    }

    if (player == null || this.lastRawPath.isEmpty()) {
      return false;
    }

    // Cheap reject for unloads outside the start-target corridor. The
    // search detour is bounded by searchRadius (at most 8 chunks), so a
    // chunk farther outside this box cannot contain the remaining path.
    if (this.target != null) {
      BlockPos playerPos = player.blockPosition();
      int playerChunkX = playerPos.getX() >> 4;
      int playerChunkZ = playerPos.getZ() >> 4;
      int targetChunkX = this.target.getX() >> 4;
      int targetChunkZ = this.target.getZ() >> 4;
      int margin = 9;
      int minChunkX = Math.min(playerChunkX, targetChunkX) - margin;
      int maxChunkX = Math.max(playerChunkX, targetChunkX) + margin;
      int minChunkZ = Math.min(playerChunkZ, targetChunkZ) - margin;
      int maxChunkZ = Math.max(playerChunkZ, targetChunkZ) + margin;

      if (event.x() < minChunkX
          || event.x() > maxChunkX
          || event.z() < minChunkZ
          || event.z() > maxChunkZ) {
        return false;
      }
    }

    Vec3 playerPos = player.position();
    Vec3 toTarget =
        this.target == null ? Vec3.ZERO : Vec3.atBottomCenterOf(this.target).subtract(playerPos);
    boolean hasTargetDirection = toTarget.lengthSqr() > 1.0E-4D;

    for (long node : this.lastRawPath) {
      BlockPos pos = BlockPos.of(node);
      if ((pos.getX() >> 4) != event.x() || (pos.getZ() >> 4) != event.z()) {
        continue;
      }

      Vec3 toNode = Vec3.atBottomCenterOf(pos).subtract(playerPos);
      if (toNode.lengthSqr() <= 4.0D) {
        return true;
      }

      if (hasTargetDirection) {
        double dot = toNode.normalize().dot(toTarget.normalize());
        if (dot > -0.1D) {
          return true;
        }
      }
    }

    return false;
  }

  /**
   * Builds the dashed estimate from the frontier toward the target. The segment is capped at {@link
   * PathSettings#maxUnknownDistance()} so an estimate across a very large unknown area is still a
   * usable hint; a value of {@code 0} suppresses the dashed segment entirely.
   */
  private void setUnknownSegment(BlockPos from, BlockPos to) {
    this.unknownSegment.clear();

    Vec3 start = feetCenter(from).add(0.0D, PATH_Y_OFFSET, 0.0D);
    Vec3 end = feetCenter(to).add(0.0D, PATH_Y_OFFSET, 0.0D);
    double max = this.settings.maxUnknownDistance();

    if (max <= 0.0D) {
      return;
    }

    Vec3 delta = end.subtract(start);
    double length = delta.length();
    if (length > max) {
      end = start.add(delta.scale(max / length));
    }

    this.unknownSegment.add(start);
    this.unknownSegment.add(end);
  }

  private Vec3 feetCenter(BlockPos pos) {
    double y = this.graph != null ? this.graph.feetHeight(pos) : pos.getY();
    return new Vec3(pos.getX() + 0.5D, y, pos.getZ() + 0.5D);
  }

  private void updateExpandedNodes() {
    if (!this.collectExpandedNodes) {
      if (!this.expandedNodes.isEmpty()) {
        this.expandedNodes.clear();
      }
      return;
    }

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

  // ------------------------------------------------------------------
  // PathStatus messages
  // ------------------------------------------------------------------

  public void clearRenderPath() {
    this.waypoints.clear();
    this.unknownSegment.clear();
    this.expandedNodes.clear();
    this.currentGoal = null;
    this.lastRawPath = List.of();
    this.stablePath = List.of();
    this.stableGoal = Long.MIN_VALUE;
    this.stableAnchor = Long.MIN_VALUE;
    this.stableComputedAt = 0L;
    this.lastExpandedRevision = Long.MIN_VALUE;
  }

  private void send(String key, String fallback, Object... args) {
    if (this.silent) {
      return;
    }

    LocalPlayer player = Minecraft.getInstance().player;
    if (player == null) {
      return;
    }

    player.sendSystemMessage(Component.literal(Prefix.PREFIX + Lang.tr(key, fallback, args)));
  }

  private record FrontierProbe(double x, double y, double z, boolean foundUnknown) {}
}
