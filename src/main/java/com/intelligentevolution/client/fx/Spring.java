package com.intelligentevolution.client.fx;

/**
 * Damped spring toward 0 (one camera axis). Underdamped, so a kick overshoots slightly the other way before settling:
 * the "counter-motion" that makes an impulse read as a hit instead of a jolt. Pure logic for GameTests.
 */
public final class Spring {
    private static final float STEP = 1f / 240f;

    private final float omega;
    private final float zeta;
    private float x, v;

    /** @param frequencyHz natural frequency; @param damping ratio (below 1 overshoots) */
    public Spring(float frequencyHz, float damping) {
        this.omega = (float) (2 * Math.PI * frequencyHz);
        this.zeta = damping;
    }

    /** Adds a velocity kick; the first peak is about {@code amplitude} for damping near 0.45. */
    public void kick(float amplitude) {
        v += amplitude * omega * 1.75f;
    }

    /** Advances {@code seconds} in fixed sub-steps (frame-rate independent). */
    public void update(float seconds) {
        float remaining = Math.min(seconds, 0.1f);
        while (remaining > 0f) {
            float dt = Math.min(STEP, remaining);
            float a = -omega * omega * x - 2f * zeta * omega * v;
            v += a * dt;
            x += v * dt;
            remaining -= dt;
        }
        if (Math.abs(x) < 1.0e-5f && Math.abs(v) < 1.0e-4f) {
            x = 0f;
            v = 0f;
        }
    }

    public float value() {
        return x;
    }

    public boolean atRest() {
        return x == 0f && v == 0f;
    }

    public void reset() {
        x = 0f;
        v = 0f;
    }
}
