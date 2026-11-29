package cn.xiaozhou233.juiceaddons.util;

/**
 * A tiny wall-clock timer, independent of the tick rate.
 * <p>
 * A new instance starts "expired" so callers do not need to prime it before
 * the first use. Call {@link #update()} whenever the measured event happens.
 */
public final class Clock {
    private long begin = 0L;

    public Clock() {
    }

    /** Restarts the timer from now. */
    public void update() {
        this.begin = System.currentTimeMillis();
    }

    /** Milliseconds elapsed since the last {@link #update()}. */
    public long passed() {
        return System.currentTimeMillis() - this.begin;
    }

    /** Whether at least {@code delayMs} milliseconds have elapsed. */
    public boolean ended(long delayMs) {
        return this.passed() >= delayMs;
    }
}
