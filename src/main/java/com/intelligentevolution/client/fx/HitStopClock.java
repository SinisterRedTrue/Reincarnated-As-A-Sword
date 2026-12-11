package com.intelligentevolution.client.fx;

/**
 * One entity's visual clock under hit-stop. Pure logic (no client classes) so GameTests can check it.
 * <p>
 * Gameplay keeps running at normal speed; only what is drawn lags behind. Each tick interval has a visual speed
 * {@link #scale()}: below 1 while frozen, above 1 (at most {@code 1 + MAX_CATCHUP}) while catching up afterwards, so
 * the visual time is continuous and returns to the gameplay time within a few ticks:
 * {@code visual(tick, partial) = tick - lag + partial * scale}.
 */
public final class HitStopClock {
    /** Extra visual speed while catching up (0.5 = plays at 1.5x until the lag is gone). */
    public static final float MAX_CATCHUP = 0.5f;

    private float freezeTicks;
    private float lag;
    private float scale = 1f;

    /** Freezes for {@code ticks} more (extends, never shortens a running freeze). */
    public void freeze(float ticks) {
        freezeTicks = Math.max(freezeTicks, ticks);
    }

    /** Start of a new tick interval: settles the interval that ended and picks this interval's speed. */
    public void tick() {
        lag += 1f - scale;
        if (lag < 1.0e-4f) lag = 0f;
        float frozen = Math.min(freezeTicks, 1f);
        freezeTicks -= frozen;
        if (frozen > 0f) scale = 1f - frozen;
        else scale = 1f + Math.min(lag, MAX_CATCHUP);
    }

    /** Visual time for a clock that reads {@code logicTick} at the start of this interval. */
    public float visual(float logicTick, float partial) {
        return logicTick - lag + partial * scale;
    }

    public float scale() {
        return scale;
    }

    public float lag() {
        return lag;
    }

    public boolean frozen() {
        return scale < 1f;
    }

    /** Nothing pending: the clock can be dropped. */
    public boolean idle() {
        return freezeTicks <= 0f && lag <= 0f && scale == 1f;
    }
}
