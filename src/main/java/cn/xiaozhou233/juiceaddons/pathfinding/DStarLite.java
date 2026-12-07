package cn.xiaozhou233.juiceaddons.pathfinding;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Incremental D* Lite search.
 *
 * <p>The search can be interrupted after a fixed number of expansions (or a
 * time budget) and resumed on the next client tick, so it never blocks the
 * frame for an unbounded amount of time. The start node may move between
 * calls; the {@code km} offset keeps the queue consistent.</p>
 */
@Environment(EnvType.CLIENT)
public final class DStarLite {

    public static final double INFINITY = Double.POSITIVE_INFINITY;

    private static final double EPSILON = 1.0E-9D;
    private static final int MAX_EXPANDED_DEBUG = 512;
    private static final int MAX_PATH_LENGTH = 4096;
    private static final Comparator<QueueEntry> QUEUE_ORDER =
            Comparator.comparing(QueueEntry::key).thenComparingLong(QueueEntry::sequence);

    public enum Status {
        DONE,
        IN_PROGRESS,
        NO_PATH
    }

    private final PathGraph graph;
    private final Map<Long, Double> g = new HashMap<>();
    private final Map<Long, Double> rhs = new HashMap<>();
    private final Map<Long, Key> queued = new HashMap<>();
    private final PriorityQueue<QueueEntry> queue = new PriorityQueue<>(QUEUE_ORDER);
    private final List<Long> expandedNodes = new ArrayList<>();

    private long start;
    private long goal;
    private long lastStart;
    private double km;
    private long sequence;
    private long revision;

    public DStarLite(PathGraph graph) {
        this.graph = graph;
    }

    public void reset(long start, long goal) {
        this.g.clear();
        this.rhs.clear();
        this.queued.clear();
        this.queue.clear();
        this.expandedNodes.clear();

        this.start = start;
        this.goal = goal;
        this.lastStart = start;
        this.km = 0.0D;
        this.sequence = 0L;
        this.revision++;

        this.rhs.put(goal, 0.0D);
        insert(goal, calculateKey(goal));
    }

    public void updateStart(long newStart) {
        if (newStart == this.start) {
            return;
        }

        this.km += this.graph.heuristic(this.lastStart, newStart);
        this.lastStart = newStart;
        this.start = newStart;
        this.revision++;

        // The player may step onto a node that was never part of the previous
        // search. Recompute its rhs so a pure start move can repair the search
        // instead of silently reporting "no path".
        updateVertex(newStart);
    }

    /** Monotonic counter used to avoid re-extracting an unchanged path. */
    public long revision() {
        return this.revision;
    }

    /** True when no usable queue entry is left and the search cannot recover. */
    public boolean isQueueEmpty() {
        discardStale();
        return this.queue.isEmpty();
    }

    /** True when the current start has a known cost estimate in this search. */
    public boolean hasEstimate() {
        return !Double.isInfinite(g(this.start)) || !Double.isInfinite(rhs(this.start));
    }

    public Status computeShortestPath(int maxExpansions, long deadlineNanos) {
        int expansions = 0;

        while (true) {
            discardStale();

            if (this.queue.isEmpty()) {
                return isDone() ? Status.DONE : Status.NO_PATH;
            }

            if (isDone()) {
                Key startKey = calculateKey(this.start);
                if (this.queue.peek().key().compareTo(startKey) >= 0) {
                    return Status.DONE;
                }
            }

            if (expansions >= maxExpansions || System.nanoTime() >= deadlineNanos) {
                return Status.IN_PROGRESS;
            }

            QueueEntry entry = this.queue.poll();
            Key validKey = this.queued.get(entry.node());
            if (validKey == null || !validKey.equals(entry.key())) {
                continue;
            }
            this.queued.remove(entry.node());

            Key newKey = calculateKey(entry.node());
            if (entry.key().compareTo(newKey) < 0) {
                insert(entry.node(), newKey);
                expansions++;
                continue;
            }

            double gValue = g(entry.node());
            double rhsValue = rhs(entry.node());

            if (Double.isInfinite(gValue) && Double.isInfinite(rhsValue)) {
                continue;
            }

            if (!Double.isInfinite(gValue) && !Double.isInfinite(rhsValue)
                    && Math.abs(gValue - rhsValue) <= EPSILON) {
                continue;
            }

            if (gValue > rhsValue) {
                this.g.put(entry.node(), rhsValue);
                for (long predecessor : this.graph.predecessors(entry.node())) {
                    updateVertex(predecessor);
                }
            } else {
                this.g.remove(entry.node());
                updateVertex(entry.node());
                for (long predecessor : this.graph.predecessors(entry.node())) {
                    updateVertex(predecessor);
                }
            }

            this.revision++;
            recordExpanded(entry.node());
            expansions++;
        }
    }

    public List<Long> extractPath() {
        if (this.start == this.goal) {
            return List.of(this.start);
        }

        if (Double.isInfinite(g(this.start))) {
            return List.of();
        }

        List<Long> path = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        long current = this.start;
        path.add(current);

        while (current != this.goal) {
            if (!visited.add(current) || path.size() >= MAX_PATH_LENGTH) {
                return List.of();
            }

            boolean found = false;
            long best = current;
            double bestCost = INFINITY;

            for (long next : this.graph.neighbors(current)) {
                double candidate = this.graph.cost(current, next) + g(next);
                if (candidate < bestCost) {
                    bestCost = candidate;
                    best = next;
                    found = true;
                }
            }

            if (!found || Double.isInfinite(bestCost)) {
                return List.of();
            }

            current = best;
            path.add(current);
        }

        return path;
    }

    public double costToGoal() {
        return g(this.start);
    }

    public List<Long> expandedNodes() {
        return List.copyOf(this.expandedNodes);
    }

    public long start() {
        return this.start;
    }

    public long goal() {
        return this.goal;
    }

    // ------------------------------------------------------------------
    // D* Lite internals
    // ------------------------------------------------------------------

    private void updateVertex(long node) {
        if (node != this.goal) {
            double best = INFINITY;

            for (long next : this.graph.neighbors(node)) {
                double candidate = this.graph.cost(node, next) + g(next);
                if (candidate < best) {
                    best = candidate;
                }
            }

            if (Double.isInfinite(best)) {
                this.rhs.remove(node);
            } else {
                this.rhs.put(node, best);
            }
        }

        this.queued.remove(node);

        if (!isConsistent(node)) {
            insert(node, calculateKey(node));
        }
    }

    private void insert(long node, Key key) {
        this.queued.put(node, key);
        this.queue.add(new QueueEntry(node, key, this.sequence++));
    }

    private Key calculateKey(long node) {
        double min = Math.min(g(node), rhs(node));
        return new Key(min + this.graph.heuristic(this.start, node) + this.km, min);
    }

    private double g(long node) {
        return this.g.getOrDefault(node, INFINITY);
    }

    private double rhs(long node) {
        return this.rhs.getOrDefault(node, INFINITY);
    }

    private boolean isConsistent(long node) {
        double gValue = g(node);
        double rhsValue = rhs(node);

        if (Double.isInfinite(gValue) || Double.isInfinite(rhsValue)) {
            return Double.compare(gValue, rhsValue) == 0;
        }

        return Math.abs(gValue - rhsValue) <= EPSILON;
    }

    private boolean isDone() {
        if (!isConsistent(this.start)) {
            return false;
        }
        return !Double.isInfinite(g(this.start)) || this.start == this.goal;
    }

    private void discardStale() {
        while (!this.queue.isEmpty()) {
            QueueEntry entry = this.queue.peek();
            Key key = this.queued.get(entry.node());
            if (key != null && key.equals(entry.key())) {
                return;
            }
            this.queue.poll();
        }
    }

    private void recordExpanded(long node) {
        if (this.expandedNodes.size() >= MAX_EXPANDED_DEBUG) {
            this.expandedNodes.clear();
        }
        this.expandedNodes.add(node);
    }

    private record Key(double first, double second) implements Comparable<Key> {
        @Override
        public int compareTo(Key other) {
            int compare = Double.compare(this.first, other.first);
            return compare != 0 ? compare : Double.compare(this.second, other.second);
        }
    }

    private record QueueEntry(long node, Key key, long sequence) {
    }
}
