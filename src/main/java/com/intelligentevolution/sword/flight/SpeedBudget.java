package com.intelligentevolution.sword.flight;

/**
 * Token bucket for server-side speed checks. Each tick earns {@code allowedPerTick} blocks of travel (up to
 * {@link #BURST_TICKS} ticks' worth saved), and the distance actually moved is spent. Saving a few ticks absorbs
 * network jitter, where several movement packets arrive in one server tick. Sustained over-speed runs it dry.
 */
public final class SpeedBudget {
    public static final int BURST_TICKS = 6;

    private double budget = Double.NaN;

    /** @return false when the move exceeds what the player could have travelled; the caller should correct them. */
    public boolean consume(double distance, double allowedPerTick) {
        double cap = allowedPerTick * BURST_TICKS;
        if (Double.isNaN(budget)) budget = cap;
        budget = Math.min(cap, budget + allowedPerTick) - distance;
        return budget >= 0;
    }

    /** Full budget again, e.g. after a correction or a legitimate teleport. */
    public void reset() {
        budget = Double.NaN;
    }

    public double remaining() {
        return budget;
    }
}
