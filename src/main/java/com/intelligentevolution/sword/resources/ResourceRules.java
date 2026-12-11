package com.intelligentevolution.sword.resources;

import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordStats;

/**
 * Per-tick resource rules, pure so they can be tested. Rates come from {@link SwordStats} (per second).
 * <ul>
 *   <li>Telekinesis (flight energy): boosting drains {@link #BOOST_DRAIN_PER_SECOND}; otherwise it regenerates at the
 *       stat rate, {@link #HOVER_REGEN_MULTIPLIER}× faster while hovering almost still.</li>
 *   <li>Mana (abilities): slow regen at the stat rate, paused for a while after casting (Phase 9 sets the pause).</li>
 * </ul>
 */
public final class ResourceRules {
    public static final float BOOST_DRAIN_PER_SECOND = 16f;
    public static final float HOVER_REGEN_MULTIPLIER = 2.5f;
    /** Below this speed (blocks/tick) the sword counts as hovering. */
    public static final double HOVER_SPEED = 0.1;
    /** The server counts a player as boosting when their smoothed speed exceeds cruise speed by this factor. */
    public static final double BOOST_DETECT_FACTOR = 1.12;
    /** Telekinesis needed to start a boost (continuing one only needs more than 0). Avoids stutter-boosting at 0. */
    public static final float BOOST_MIN_TO_START = 15f;
    /** Mana regen pause after casting, in ticks. */
    public static final int MANA_PAUSE_AFTER_CAST = 40;

    public static void tick(SwordData data, double speed, boolean boosting, boolean manaPaused) {
        SwordStats stats = data.stats();
        float tk = data.telekinesis();
        if (boosting) {
            tk -= BOOST_DRAIN_PER_SECOND / 20f;
        } else {
            float rate = stats.telekinesisRegenPerSecond() / 20f;
            tk += speed < HOVER_SPEED ? rate * HOVER_REGEN_MULTIPLIER : rate;
        }
        data.setTelekinesis(tk);
        if (!manaPaused) data.setMana(data.mana() + stats.manaRegenPerSecond() / 20f);
    }

    /** Client and server agree on this so the client never predicts a boost the server will not allow. */
    public static boolean canBoost(float telekinesis, boolean alreadyBoosting) {
        return alreadyBoosting ? telekinesis > 0f : telekinesis >= BOOST_MIN_TO_START;
    }

    private ResourceRules() {}
}
