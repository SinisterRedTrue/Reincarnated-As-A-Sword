package com.intelligentevolution.sword.resources;

import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.config.IEConfig;

/** Telekinesis pays for sustained flight. Mana regenerates independently of flight. */
public final class ResourceRules {
    public static final double HOVER_SPEED = 0.1;
    public static final double CLIMB_SPEED = 0.045;
    /** The server counts a player as boosting when their smoothed speed exceeds cruise speed by this factor. */
    public static final double BOOST_DETECT_FACTOR = 1.12;
    /** Telekinesis needed to start a boost (continuing one only needs more than 0). Avoids stutter-boosting at 0. */
    public static final float BOOST_MIN_TO_START = 15f;
    /** Mana regen pause after casting, in ticks. */
    public static final int MANA_PAUSE_AFTER_CAST = 40;

    public static float drain(double speed, double climb, boolean boosting) {
        if (boosting) return IEConfig.BOOST_DRAIN.get().floatValue();
        if (climb > CLIMB_SPEED) return IEConfig.ASCEND_DRAIN.get().floatValue();
        return (speed < HOVER_SPEED ? IEConfig.HOVER_DRAIN : IEConfig.FLIGHT_DRAIN).get().floatValue();
    }

    public static void tick(SwordData data, float telekinesisPerSecond, boolean manaPaused, float regeneration) {
        data.setTelekinesis(data.telekinesis() + telekinesisPerSecond / 20f);
        if (!manaPaused) data.setMana(data.mana() + data.stats().manaRegenPerSecond() * regeneration / 20f);
    }

    /** Client and server agree on this so the client never predicts a boost the server will not allow. */
    public static boolean canBoost(float telekinesis, boolean alreadyBoosting) {
        return alreadyBoosting ? telekinesis > 0f : telekinesis >= BOOST_MIN_TO_START;
    }

    private ResourceRules() {}
}
