package cn.xiaozhou233.juiceaddons.pathfinding;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;

/**
 * Public entry point for other JuiceAddons modules.
 *
 * <h2>One-shot</h2>
 * <pre>{@code
 * PathResult result = Pathfinding.findPath(targetPos);
 * if (result.isComplete()) {
 *     for (Vec3 point : result.waypoints()) {
 *         // follow/render the path
 *     }
 * }
 * }</pre>
 * The one-shot helper blocks for at most a short, bounded time. For long
 * searches use {@link #request(BlockPos, PathSettings)} and tick it once per
 * client tick instead.
 *
 * <h2>Incremental</h2>
 * <pre>{@code
 * PathRequest request = Pathfinding.request(targetPos);
 *
 * // every client tick:
 * PathResult result = request.tick();
 * if (result.hasPath()) {
 *     // use result.waypoints() / result.unknownSegment()
 * }
 * // when done:
 * request.close();
 * }</pre>
 *
 * <h2>Custom options</h2>
 * <pre>{@code
 * PathSettings settings = Pathfinding.options()
 *         .searchRadius(64)
 *         .useJumpBoost(true)
 *         .thetaSmoothing(true)
 *         .build();
 * PathRequest request = Pathfinding.request(targetPos, settings);
 * }</pre>
 *
 * <p>All methods must be called on the client thread. The start position always
 * follows the local player; targets in unloaded chunks are reported as a
 * {@link PathStatus#PARTIAL} result with a dashed estimated segment.</p>
 */
@Environment(EnvType.CLIENT)
public final class Pathfinding {

    public static final long DEFAULT_ONE_SHOT_BUDGET_NANOS = 10_000_000L;

    private Pathfinding() {
    }

    /** Options builder with the module's default values. */
    public static PathSettings.Builder options() {
        return PathSettings.builder();
    }

    /** Creates an incremental request with default options. */
    public static PathRequest request(BlockPos target) {
        return request(target, PathSettings.defaults());
    }

    /** Creates an incremental request with custom options. */
    public static PathRequest request(BlockPos target, PathSettings settings) {
        return new PathRequest(target, settings);
    }

    /**
     * Runs a bounded one-shot search from the local player to {@code target}.
     *
     * <p>If the result is still {@link PathStatus#SEARCHING}, the search did
     * not finish within the budget; use a {@link PathRequest} to continue it
     * across ticks.</p>
     */
    public static PathResult findPath(BlockPos target) {
        return findPath(target, PathSettings.defaults());
    }

    public static PathResult findPath(BlockPos target, PathSettings settings) {
        return findPath(target, settings, DEFAULT_ONE_SHOT_BUDGET_NANOS);
    }

    public static PathResult findPath(BlockPos target, PathSettings settings, long budgetNanos) {
        PathRequest request = new PathRequest(target, settings);

        try {
            long deadline = System.nanoTime() + Math.max(1_000_000L, budgetNanos);
            PathResult result = request.tick();

            while (result.status() == PathStatus.SEARCHING && System.nanoTime() < deadline) {
                result = request.tick();
            }

            return result;
        } finally {
            request.close();
        }
    }
}
