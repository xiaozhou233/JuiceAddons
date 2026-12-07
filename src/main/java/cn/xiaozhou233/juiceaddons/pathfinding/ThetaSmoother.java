package cn.xiaozhou233.juiceaddons.pathfinding;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.ArrayList;
import java.util.List;

/**
 * Greedy Theta* path smoothing.
 *
 * <p>Instead of using the grid parent, each kept waypoint tries to connect
 * directly to the farthest later waypoint that has a walkable line of sight.
 * The number of line-of-sight checks is bounded so a pathological path cannot
 * stall the client.</p>
 */
@Environment(EnvType.CLIENT)
public final class ThetaSmoother {

    private static final long SMOOTH_BUDGET_NANOS = 2_000_000L;

    private ThetaSmoother() {
    }

    public static List<Long> smooth(List<Long> path, PathGraph graph, int maxChecks) {
        if (path == null || path.size() <= 2) {
            return path == null ? List.of() : path;
        }

        List<Long> result = new ArrayList<>(path.size());
        result.add(path.get(0));

        long deadline = System.nanoTime() + SMOOTH_BUDGET_NANOS;
        int index = 0;
        int checks = 0;

        while (index < path.size() - 1) {
            int next = path.size() - 1;

            while (next > index + 1) {
                if (++checks > maxChecks || System.nanoTime() >= deadline) {
                    for (int remaining = index + 1; remaining < path.size(); remaining++) {
                        result.add(path.get(remaining));
                    }
                    return result;
                }

                if (graph.lineOfSight(path.get(index), path.get(next))) {
                    break;
                }

                next--;
            }

            result.add(path.get(next));
            index = next;
        }

        return result;
    }
}
