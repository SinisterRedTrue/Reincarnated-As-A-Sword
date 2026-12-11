package com.intelligentevolution.client.fx;

/**
 * "Reduced flashing" for world effects. Effect emission and Veil light brightness above 1 (the bright peak of a
 * flash) are compressed to a third, so lightning, arrival bursts, hit sparks and the crystal core flash stay visible
 * but never flood the screen. Values up to 1 (ordinary glow) are untouched. The impact frame has its own handling.
 * Pure function so it can be tested without a client.
 */
public final class FlashLimit {
    /** Share of the brightness above the knee that is kept when reduced flashing is on. */
    public static final float KEEP_ABOVE_KNEE = 0.35f;
    public static final float KNEE = 1f;

    private FlashLimit() {}

    public static float soften(float value, boolean reduced) {
        if (!reduced || value <= KNEE) return value;
        return KNEE + (value - KNEE) * KEEP_ABOVE_KNEE;
    }
}
