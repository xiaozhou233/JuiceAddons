package cn.xiaozhou233.juiceaddons.pathfinding;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;

/**
 * Incremental pathfinding request for other modules.
 *
 * <p>Create one request per target and call {@link #tick()} once per client
 * tick. Each tick performs a small, time-budgeted amount of work, so this never
 * blocks the game for an unbounded amount of time. Call {@link #close()} when
 * the request is no longer needed.</p>
 *
 * <p>All methods must be called on the client thread.</p>
 *
 * <p>A world or dimension change clears the target; call {@link #setTarget}
 * again after joining the new world.</p>
 */
@Environment(EnvType.CLIENT)
public final class PathRequest implements AutoCloseable {

    private final PathPlanner planner;
    private PathSettings settings;
    private boolean closed;

    PathRequest(BlockPos target, PathSettings settings) {
        this.settings = settings == null ? PathSettings.defaults() : settings;
        this.planner = new PathPlanner(true);
        this.planner.setTarget(target);
    }

    /**
     * Advances the search by one client tick and returns the current snapshot.
     */
    public PathResult tick() {
        if (this.closed) {
            return this.planner.snapshot();
        }

        this.planner.tick(true, this.settings);
        return this.planner.snapshot();
    }

    /** Returns the latest result without advancing the search. */
    public PathResult result() {
        return this.planner.snapshot();
    }

    /** Replaces the target and restarts the search. */
    public void setTarget(BlockPos target) {
        this.ensureOpen();
        this.planner.setTarget(target);
    }

    /** Clears the target and the current path. */
    public void clearTarget() {
        this.ensureOpen();
        this.planner.clearTarget();
    }

    /** Changes options for the next tick; the search restarts automatically. */
    public void setSettings(PathSettings settings) {
        this.ensureOpen();
        this.settings = settings == null ? PathSettings.defaults() : settings;
    }

    public PathSettings getSettings() {
        return this.settings;
    }

    public BlockPos getTarget() {
        return this.planner.getTarget();
    }

    public PathStatus getStatus() {
        return this.planner.getStatus();
    }

    public boolean isClosed() {
        return this.closed;
    }

    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;
        this.planner.dispose();
    }

    private void ensureOpen() {
        if (this.closed) {
            throw new IllegalStateException("PathRequest is closed");
        }
    }
}
