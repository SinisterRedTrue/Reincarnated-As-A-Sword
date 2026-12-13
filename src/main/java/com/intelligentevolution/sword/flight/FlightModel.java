package com.intelligentevolution.sword.flight;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Telekinetic flight physics, shared by the client controller and tests. Pure math, no game state.
 * <p>
 * The velocity steers toward {@code wish * targetSpeed} by at most a fixed amount per tick, which gives momentum:
 * a cruise turn radius of about speed²/accel = 6 blocks, longer and heavier while boosting. With no input the sword
 * glides to a stop instead of halting instantly. Speeds are blocks per tick.
 */
public final class FlightModel {
    /** Speed change per tick while steering toward the wished velocity. */
    public static final double ACCEL = 0.06;
    public static final double BOOST_ACCEL = 0.09;
    /** Speed lost per tick with no input (glide to a stop). */
    public static final double DECEL = 0.035;
    public static final double EMERGENCY_STEERING = 0.14;
    public static final double EMERGENCY_DESCENT = -0.17;
    private static final double SUPPORT_REACH = 0.24;

    public static boolean hasSupport(Player player) {
        AABB box = player.getBoundingBox();
        AABB feet = new AABB(box.minX + 0.025, box.minY - SUPPORT_REACH, box.minZ + 0.025,
                box.maxX - 0.025, box.minY + 0.005, box.maxZ - 0.025);
        return player.level().getBlockCollisions(player, feet).iterator().hasNext();
    }

    public static Vec3 emergencyDescent(Vec3 velocity, Vec3 wish) {
        return velocity.lerp(new Vec3(wish.x * EMERGENCY_STEERING, EMERGENCY_DESCENT, wish.z * EMERGENCY_STEERING), 0.3);
    }

    /**
     * @param velocity current velocity
     * @param wish     direction of input, length 0..1 (0 = no input)
     * @param boost    boost held (only meaningful with input)
     */
    public static Vec3 step(Vec3 velocity, Vec3 wish, boolean boost, double cruiseSpeed, double boostSpeed) {
        boolean idle = wish.lengthSqr() < 1.0e-6;
        double target = boost && !idle ? boostSpeed : cruiseSpeed;
        Vec3 desired = idle ? Vec3.ZERO : wish.scale(target);
        double rate = idle ? DECEL : (boost ? BOOST_ACCEL : ACCEL);
        Vec3 diff = desired.subtract(velocity);
        double len = diff.length();
        if (len <= rate) return desired;
        return velocity.add(diff.scale(rate / len));
    }

    private FlightModel() {}
}
