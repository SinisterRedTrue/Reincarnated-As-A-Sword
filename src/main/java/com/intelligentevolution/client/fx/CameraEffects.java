package com.intelligentevolution.client.fx;

import com.intelligentevolution.config.IEClientConfig;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Vector3f;

/**
 * Camera impulses: damped springs on yaw/pitch/roll offsets (degrees) and FOV (fraction). Impulses are directional,
 * decay naturally and overshoot slightly the other way; there is no random shake noise. Offsets only turn the view,
 * never the player's aim. Scaled by the {@code screenShake} / {@code fovEffects} settings and halved by
 * {@code reducedCameraMotion}.
 */
public final class CameraEffects {
    private static final Spring YAW = new Spring(4.5f, 0.45f);
    private static final Spring PITCH = new Spring(4.5f, 0.45f);
    private static final Spring ROLL = new Spring(3.5f, 0.45f);
    private static final Spring FOV = new Spring(3.0f, 0.6f);
    private static long lastNanos;

    public static void registerGameEvents(IEventBus gameBus) {
        gameBus.addListener(CameraEffects::onAngles);
        gameBus.addListener(CameraEffects::onFov);
    }

    /** Raw impulse (degrees and FOV fraction), before settings. */
    public static void impulse(float yawDeg, float pitchDeg, float rollDeg, float fov) {
        float shake = (float) (IEClientConfig.SCREEN_SHAKE.get() * motionScale());
        float fovScale = (float) (IEClientConfig.FOV_EFFECTS.get() * motionScale());
        YAW.kick(yawDeg * shake);
        PITCH.kick(pitchDeg * shake);
        ROLL.kick(rollDeg * shake);
        FOV.kick(fov * fovScale);
    }

    /**
     * Impulse of {@code strength} degrees along a world direction as seen by {@code camera}: sideways components turn
     * and roll the view, and the view nods down on impact.
     */
    public static void directional(Camera camera, Vec3 dir, float strength, float fov) {
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        float right = (float) -(dir.x * left.x() + dir.y * left.y() + dir.z * left.z());
        float lift = (float) (dir.x * up.x() + dir.y * up.y() + dir.z * up.z());
        impulse(right * strength, (0.6f - 0.5f * lift) * strength, right * strength * 0.6f, fov);
    }

    public static float yaw() {
        return YAW.value();
    }

    public static float pitch() {
        return PITCH.value();
    }

    public static float roll() {
        return ROLL.value();
    }

    public static float fov() {
        return FOV.value();
    }

    public static boolean atRest() {
        return YAW.atRest() && PITCH.atRest() && ROLL.atRest() && FOV.atRest();
    }

    public static void reset() {
        YAW.reset();
        PITCH.reset();
        ROLL.reset();
        FOV.reset();
    }

    private static double motionScale() {
        return IEClientConfig.REDUCED_CAMERA_MOTION.get() ? 0.5 : 1.0;
    }

    /** Once per rendered frame: advance the springs by real time and apply the offsets. */
    private static void onAngles(ViewportEvent.ComputeCameraAngles event) {
        long now = Util.getNanos();
        float dt = lastNanos == 0 ? 0f : (now - lastNanos) / 1.0e9f;
        lastNanos = now;
        YAW.update(dt);
        PITCH.update(dt);
        ROLL.update(dt);
        FOV.update(dt);
        if (YAW.atRest() && PITCH.atRest() && ROLL.atRest()) return;
        event.setYaw(event.getYaw() + YAW.value());
        event.setPitch(event.getPitch() + PITCH.value());
        event.setRoll(event.getRoll() + ROLL.value());
    }

    private static void onFov(ViewportEvent.ComputeFov event) {
        if (FOV.atRest()) return;
        event.setFOV(event.getFOV() * (1.0 + FOV.value()));
    }

    private CameraEffects() {}
}
