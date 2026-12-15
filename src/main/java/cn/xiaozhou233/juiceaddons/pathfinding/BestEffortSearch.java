package cn.xiaozhou233.juiceaddons.pathfinding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;

/**
 * Bounded forward A* used when D* Lite cannot reach its goal.
 *
 * <p>D* Lite searches backwards from the goal, so when the goal is unreachable (a separate loaded
 * component, a target across water or a parkour-only spot) it can only report {@code NO_PATH}. This
 * fallback mirrors Baritone's "best so far" behaviour: it searches forward from the player and
 * returns the reachable path that gets closest to the target, so callers still get a usable known
 * segment plus an estimated continuation instead of nothing at all.
 */
@Environment(EnvType.CLIENT)
final class BestEffortSearch {

  private static final int MAX_EXPANSIONS = 12_000;
  private static final double MIN_PROGRESS = 8.0D;

  private BestEffortSearch() {}

  /**
   * Returns a path from {@code start} to the reachable node closest to {@code target}, or an empty
   * list when no useful progress can be made. All returned nodes are loaded and walkable.
   */
  static List<Long> find(PathGraph graph, long start, long target, long deadlineNanos) {
    if (start == target) {
      return List.of(start);
    }

    double startDistance = graph.heuristic(start, target);
    if (!Double.isFinite(startDistance)) {
      return List.of();
    }

    Map<Long, Double> costs = new HashMap<>();
    Map<Long, Long> parents = new HashMap<>();
    Set<Long> closed = new HashSet<>();
    PriorityQueue<Entry> open = new PriorityQueue<>(Comparator.comparingDouble(Entry::estimated));

    costs.put(start, 0.0D);
    open.add(new Entry(start, startDistance));

    long bestNode = start;
    double bestDistance = startDistance;
    int expansions = 0;

    while (!open.isEmpty() && expansions < MAX_EXPANSIONS) {
      if ((expansions & 63) == 0 && System.nanoTime() >= deadlineNanos) {
        break;
      }

      long current = open.poll().node();
      if (!closed.add(current)) {
        continue;
      }

      double distance = graph.heuristic(current, target);
      if (distance < bestDistance) {
        bestDistance = distance;
        bestNode = current;
      }

      if (current == target) {
        bestNode = target;
        break;
      }

      double base = costs.getOrDefault(current, Double.POSITIVE_INFINITY);
      if (!Double.isFinite(base)) {
        continue;
      }

      for (long next : graph.neighbors(current)) {
        if (closed.contains(next)) {
          continue;
        }

        double edge = graph.cost(current, next);
        if (!Double.isFinite(edge)) {
          continue;
        }

        double tentative = base + edge;
        if (tentative >= costs.getOrDefault(next, Double.POSITIVE_INFINITY)) {
          continue;
        }

        costs.put(next, tentative);
        parents.put(next, current);
        open.add(new Entry(next, tentative + graph.heuristic(next, target)));
      }

      expansions++;
    }

    if (BlockPos.of(bestNode).distSqr(BlockPos.of(start)) < MIN_PROGRESS * MIN_PROGRESS) {
      return List.of();
    }

    List<Long> path = new ArrayList<>();
    long current = bestNode;

    while (true) {
      path.add(current);
      if (current == start) {
        break;
      }

      Long parent = parents.get(current);
      if (parent == null) {
        return List.of();
      }
      current = parent;
    }

    Collections.reverse(path);
    return path;
  }

  private record Entry(long node, double estimated) {}
}
