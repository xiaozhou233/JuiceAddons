package cn.xiaozhou233.juiceaddons.pathfinding;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.List;

/**
 * Directed movement graph used by {@link DStarLite}.
 *
 * <p>Nodes are encoded as {@code BlockPos#asLong()} values so the search can
 * use primitive keys. The graph may be directed because a path can fall down
 * further than it can step up.</p>
 */
@Environment(EnvType.CLIENT)
public interface PathGraph {

    /** Nodes reachable from {@code node}. */
    List<Long> neighbors(long node);

    /** Nodes that can reach {@code node}. */
    List<Long> predecessors(long node);

    /** Cost of moving directly from {@code from} to {@code to}. */
    double cost(long from, long to);

    /** Consistent heuristic estimate between two nodes. */
    double heuristic(long a, long b);

    /** True when a straight walkable line exists between the two nodes. */
    boolean lineOfSight(long a, long b);
}
