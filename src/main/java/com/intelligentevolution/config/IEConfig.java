package com.intelligentevolution.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server-side gameplay settings (per world, in {@code serverconfig/intelligent_evolution-server.toml}).
 * Values are read through the static fields' {@code get()} only after the server config has loaded.
 */
public final class IEConfig {
    public static final ModConfigSpec SPEC;
    public static final ResonanceConfig RESONANCE;

    // Flight (used from Phase 4)
    public static final ModConfigSpec.DoubleValue CRUISE_SPEED;
    public static final ModConfigSpec.DoubleValue BOOST_SPEED;
    public static final ModConfigSpec.DoubleValue SPEED_TOLERANCE;
    public static final ModConfigSpec.DoubleValue HOVER_DRAIN;
    public static final ModConfigSpec.DoubleValue FLIGHT_DRAIN;
    public static final ModConfigSpec.DoubleValue ASCEND_DRAIN;
    public static final ModConfigSpec.DoubleValue BOOST_DRAIN;

    // Abilities (Phase 9)
    public static final ModConfigSpec.DoubleValue MANA_COST_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue COOLDOWN_MULTIPLIER;
    public static final ModConfigSpec.BooleanValue ALLOW_BLOCK_DESTRUCTION;
    public static final ModConfigSpec.BooleanValue DEDICATED_DEBUG_TOOLS;

    // Crystal farm guard (Phase 10)
    public static final ModConfigSpec.BooleanValue FARM_GUARD;
    public static final ModConfigSpec.IntValue FARM_WINDOW_SECONDS;
    public static final ModConfigSpec.IntValue FARM_MAX_PER_WINDOW;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment("Sword-form flight. Speeds are blocks per tick.").push("flight");
        CRUISE_SPEED = b.comment("Normal flight speed cap.").defineInRange("cruiseSpeed", 0.6, 0.05, 5.0);
        BOOST_SPEED = b.comment("Boost (sprint) flight speed cap.").defineInRange("boostSpeed", 1.4, 0.05, 10.0);
        SPEED_TOLERANCE = b.comment("Extra speed allowed before the server corrects a client (latency margin), as a multiplier.")
                .defineInRange("speedTolerance", 1.35, 1.0, 5.0);
        HOVER_DRAIN = b.comment("Telekinesis per second while hovering away from support.").defineInRange("hoverDrain", 2.0, 0.0, 100.0);
        FLIGHT_DRAIN = b.comment("Telekinesis per second in ordinary flight.").defineInRange("flightDrain", 5.0, 0.0, 100.0);
        ASCEND_DRAIN = b.comment("Telekinesis per second while climbing.").defineInRange("ascendDrain", 8.0, 0.0, 100.0);
        BOOST_DRAIN = b.comment("Telekinesis per second while boosting.").defineInRange("boostDrain", 16.0, 0.0, 100.0);
        b.pop();

        b.comment("Abilities.").push("abilities");
        MANA_COST_MULTIPLIER = b.comment("Multiplies every ability's mana cost (0 = free).").defineInRange("manaCostMultiplier", 1.0, 0.0, 10.0);
        COOLDOWN_MULTIPLIER = b.comment("Multiplies every ability's cooldown (0 = none).").defineInRange("cooldownMultiplier", 1.0, 0.0, 10.0);
        ALLOW_BLOCK_DESTRUCTION = b.comment("If true, abilities may break blocks. Protection mods are still respected.")
                .define("allowBlockDestruction", false);
        b.pop();

        b.comment("Magic crystal anti-farming rules.").push("crystals");
        FARM_GUARD = b.comment("No crystals from spawner or bred mobs, and diminishing returns per mob type.")
                .define("farmGuard", true);
        FARM_WINDOW_SECONDS = b.comment("Length of the window the farm guard counts kills in.").defineInRange("farmWindowSeconds", 600, 10, 86400);
        FARM_MAX_PER_WINDOW = b.comment("Full-value crystals per mob type per window before returns diminish.")
                .defineInRange("farmMaxPerWindow", 8, 1, 1000);
        b.pop();

        b.push("development");
        DEDICATED_DEBUG_TOOLS = b.comment("Allow Creative operators to run combat labs on a dedicated test server.")
                .define("dedicatedDebugTools", false);
        b.pop();

        RESONANCE = new ResonanceConfig(b);
        SPEC = b.build();
    }

    private IEConfig() {}
}
