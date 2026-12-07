package cn.xiaozhou233.juiceaddons.pathfinding;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Immutable result of a pathfinding request.
 *
 * <p>{@link #waypoints()} contains the actual feet positions (Y includes
 * slab/stairs offsets and is safe to use directly for rendering or following).
 * {@link #unknownSegment()} contains two points when the route crosses
 * unloaded chunks; the segment is an estimate, not a validated path.</p>
 *
 * @param status          current search status
 * @param target          the raw target passed to the request
 * @param goal            the resolved target or frontier node that was searched
 * @param frontier        the loaded-boundary node when the route is estimated
 * @param waypoints       known walkable path points
 * @param unknownSegment  two-point dashed estimate, or an empty list
 * @param cost            current cost-to-goal, or {@link Double#POSITIVE_INFINITY}
 */
@Environment(EnvType.CLIENT)
public record PathResult(
        PathStatus status,
        BlockPos target,
        BlockPos goal,
        BlockPos frontier,
        List<Vec3> waypoints,
        List<Vec3> unknownSegment,
        double cost
) {

    public PathResult {
        waypoints = waypoints == null ? List.of() : List.copyOf(waypoints);
        unknownSegment = unknownSegment == null ? List.of() : List.copyOf(unknownSegment);
    }

    /** True when at least part of a known path is available. */
    public boolean hasPath() {
        return !this.waypoints.isEmpty();
    }

    /** True when the whole known route reached a loaded target. */
    public boolean isComplete() {
        return this.status == PathStatus.READY;
    }

    /** True when the known route ends at a frontier and the rest is estimated. */
    public boolean isPartial() {
        return this.status == PathStatus.PARTIAL;
    }

    /** True when the request should be ticked again. */
    public boolean isSearching() {
        return this.status == PathStatus.SEARCHING;
    }

    /** True when no target or no client world is available. */
    public boolean isIdle() {
        return this.status == PathStatus.IDLE;
    }

    /** True when the request has reached a final state for this tick. */
    public boolean isTerminal() {
        return this.status == PathStatus.READY
                || this.status == PathStatus.PARTIAL
                || this.status == PathStatus.NO_PATH
                || this.status == PathStatus.NO_TARGET
                || this.status == PathStatus.OUTSIDE
                || this.status == PathStatus.TOO_FAR;
    }
}
