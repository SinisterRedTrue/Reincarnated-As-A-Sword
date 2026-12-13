package com.intelligentevolution.client.flight;

import com.intelligentevolution.config.IEConfig;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.client.combat.ClientCombat;
import com.intelligentevolution.combat.AttackStateMachine;
import com.intelligentevolution.sword.flight.FlightModel;
import com.intelligentevolution.sword.resources.ResourceRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Drives the local player's movement in sword form (client-predicted, like vanilla flight; the server checks speed
 * in {@code FlightGuard}).
 * <p>
 * Controls: forward/back fly along the look direction (look up to climb), strafe keys slide sideways, jump rises,
 * sneak sinks, sprint while moving forward boosts. Releasing everything glides to a stop.
 * <p>
 * Each tick, before vanilla movement runs, the velocity from {@link FlightModel} is written to the player's
 * delta movement. Vanilla flying speed is 0 in sword form, so vanilla input adds nothing; vanilla still handles
 * collisions. After the move, velocity into walls and floors/ceilings is cancelled.
 */
public final class FlightController {
    /** Dev capture only: multiplies the applied velocity to simulate a speed-hacking client. 1 in normal play. */
    public static double debugSpeedMultiplier = 1.0;

    /** Movement input scale while an attack is running. */
    private static final double ATTACK_MOVE_SCALE = 0.35;
    private static Vec3 velocity = Vec3.ZERO;
    @Nullable private static Vec3 prePos;
    @Nullable private static Vec3 applied;
    @Nullable private static Vec3 postPos;
    @Nullable private static Vec3 postDelta;
    /** Dash speed applied last tick (to end fast dashes cleanly). */
    private static float lastDash;
    private static boolean boosting;
    private static boolean exhausted;
    private static boolean unlimitedFlight;
    private static float speedFraction;
    private static float speedFractionO;
    private static Vec3 pendingLaunch = Vec3.ZERO;
    private static int launchWait;

    public static void registerGameEvents(IEventBus gameBus) {
        gameBus.addListener(FlightController::onTickPre);
        gameBus.addListener(FlightController::onTickPost);
    }

    /** Smoothed speed as a fraction of boost speed, 0..1, interpolated for rendering. For camera effects. */
    public static float speedFraction(float partialTick) {
        return Mth.lerp(partialTick, speedFractionO, speedFraction);
    }

    /** True while the local player is boosting (telekinesis allowing). */
    public static boolean isBoosting() {
        return boosting;
    }

    public static boolean exhausted() {
        return exhausted;
    }

    public static void syncEndurance(boolean depleted, boolean unlimited) {
        exhausted = depleted;
        unlimitedFlight = unlimited;
    }

    public static Vec3 velocity() {
        return velocity;
    }

    public static void launch(Vec3 velocity) {
        pendingLaunch = velocity;
        launchWait = 12;
    }

    private static boolean controls(PlayerTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        return event.getEntity() == mc.player && event.getEntity().level().isClientSide();
    }

    private static void onTickPre(PlayerTickEvent.Pre event) {
        if (!controls(event)) return;
        LocalPlayer player = (LocalPlayer) event.getEntity();
        if (!SwordFormService.isSword(player) || player.isSpectator()) {
            launchWait = 0;
            reset();
            return;
        }
        ClientCombat.tickLocal(player);
        if (player.isPassenger()) {
            if (launchWait > 0) launchWait--;
            reset();
            return;
        }
        // Keep the vanilla flight state that the server grants; vanilla may drop it on landing or a jump double-tap.
        player.getAbilities().flying = true;
        player.getAbilities().setFlyingSpeed(0f);

        if (postPos != null && postDelta != null) {
            if (player.position().distanceToSqr(postPos) > 1.0) {
                velocity = Vec3.ZERO; // teleported or corrected by the server
            } else if (player.getDeltaMovement().distanceToSqr(postDelta) > 0.0025) {
                velocity = player.getDeltaMovement(); // knockback or another external push
            }
        }

        if (launchWait > 0) {
            velocity = pendingLaunch;
            launchWait = 0;
        }
        AttackStateMachine attack = ClientCombat.local();

        Minecraft mc = Minecraft.getInstance();
        Options o = mc.options;
        int forward = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
        int left = (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0);
        int up = (o.keyJump.isDown() ? 1 : 0) - (o.keyShift.isDown() ? 1 : 0);
        boolean wantBoost = o.keySprint.isDown() && forward > 0;
        boolean glide = exhausted && !player.isCreative() && !unlimitedFlight;
        boolean boost = wantBoost && !attack.active() && !glide && (player.isCreative() || unlimitedFlight
                || ResourceRules.canBoost(SwordFormService.data(player).telekinesis(), boosting));
        boosting = boost;

        float yawRad = player.getYRot() * Mth.DEG_TO_RAD;
        Vec3 look = Vec3.directionFromRotation(player.getXRot(), player.getYRot());
        Vec3 leftDir = new Vec3(Mth.cos(yawRad), 0, Mth.sin(yawRad));
        Vec3 wish = look.scale(forward).add(leftDir.scale(left)).add(0, up, 0);
        if (wish.lengthSqr() > 1) wish = wish.normalize();

        double cruise = IEConfig.CRUISE_SPEED.get();
        double boostSpeed = IEConfig.BOOST_SPEED.get();
        if (com.intelligentevolution.client.ResonanceClient.overdrive()) {
            cruise *= IEConfig.RESONANCE.driveMovement.get();
            boostSpeed *= IEConfig.RESONANCE.driveMovement.get();
        }
        if (com.intelligentevolution.client.ResonanceClient.combatLocked()) wish = wish.scale(0.4);
        float dash = attack.dashSpeed();
        if (dash <= 0f && lastDash > boostSpeed && velocity.length() > cruise) {
            // A dash faster than boost (Thunder Acceleration) stops where it was aimed instead of gliding on.
            velocity = velocity.normalize().scale(cruise * 0.5);
        }
        lastDash = dash;
        if (dash > 0f) {
            // Dash attacks (Telekinetic Lunge, Thunder Acceleration) drive the sword along their direction
            // (the server allows the speed for the dash window, see FlightGuard.allowDash).
            velocity = Vec3.directionFromRotation(Mth.clamp(attack.pitch(), -60f, 60f), attack.yaw()).scale(dash);
        } else {
            if (attack.active()) wish = wish.scale(ATTACK_MOVE_SCALE); // committed to a swing: drift only
            velocity = glide ? FlightModel.emergencyDescent(velocity, wish)
                    : FlightModel.step(velocity, wish, boost, cruise, boostSpeed);
        }

        Vec3 move = velocity.scale(debugSpeedMultiplier);
        move = new Vec3(move.x, clampDescent(player, move.y), move.z);
        player.setDeltaMovement(move);
        prePos = player.position();
        applied = move;

        speedFractionO = speedFraction;
        float target = (float) Mth.clamp(velocity.length() / boostSpeed, 0, 1);
        speedFraction += (target - speedFraction) * 0.25f;
    }

    private static void onTickPost(PlayerTickEvent.Post event) {
        if (!controls(event) || prePos == null || applied == null) return;
        LocalPlayer player = (LocalPlayer) event.getEntity();
        if (!SwordFormService.isSword(player)) return;
        Vec3 moved = player.position().subtract(prePos);
        // Cancel velocity into whatever stopped us, so the sword does not keep pushing into a wall.
        double vx = velocity.x, vy = velocity.y, vz = velocity.z;
        if (player.horizontalCollision) {
            if (Math.abs(moved.x) < Math.abs(applied.x) - 1.0e-4) vx = 0;
            if (Math.abs(moved.z) < Math.abs(applied.z) - 1.0e-4) vz = 0;
        }
        if (player.verticalCollision) vy = 0;
        velocity = new Vec3(vx, vy, vz);
        postPos = player.position();
        postDelta = player.getDeltaMovement();
    }

    /**
     * Never let a downward move touch the ground: touching it would set onGround, and vanilla then turns flight off.
     * The sword instead settles to hover just above the surface.
     */
    private static double clampDescent(LocalPlayer player, double dy) {
        if (dy >= 0) return dy;
        AABB box = player.getBoundingBox();
        if (player.level().noCollision(player, box.move(0, dy, 0))) return dy;
        double lo = 0, hi = dy; // lo is known free, hi collides
        for (int i = 0; i < 6; i++) {
            double mid = (lo + hi) * 0.5;
            if (player.level().noCollision(player, box.move(0, mid, 0))) lo = mid; else hi = mid;
        }
        return lo;
    }

    private static void reset() {
        velocity = Vec3.ZERO;
        boosting = false;
        prePos = applied = postPos = postDelta = null;
        speedFraction = speedFractionO = 0;
    }

    private FlightController() {}
}
