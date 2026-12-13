package com.intelligentevolution.resonance;

import com.intelligentevolution.combat.BladePose;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** The world-space pose shared by held Sword rendering and collision. */
public enum HeldBladeMotion {
    RIGHT("cut_right", 0, -1), LEFT("cut_left", 0, 1),
    OVERHEAD("cut_overhead", 90, -1), RISING("cut_rising", 47, 1),
    THRUST("cut_thrust", 0, 0), RUSH("rush", -16, -1);

    public static final int FIRST_HIT_TICK = 6;
    public static final int LAST_HIT_TICK = 9;
    private static final float BLEND_TICKS = 2f;

    public final String clip;
    private final float plane;
    private final int edge;

    HeldBladeMotion(String clip, float plane, int edge) {
        this.clip = clip;
        this.plane = plane;
        this.edge = edge;
    }

    public static HeldBladeMotion fromClip(String clip) {
        for (HeldBladeMotion motion : values()) if (clip.equals("resonance_" + motion.clip)) return motion;
        return null;
    }

    public int leadingEdge(boolean mirrored) {
        return mirrored && (this == LEFT || this == RIGHT || this == RUSH) ? -edge : edge;
    }

    public static float contactBlend(float age) {
        // The first damage tick also sweeps the preceding tick's pose.
        float distanceFromSweep = Math.max(FIRST_HIT_TICK - 1 - age, age - LAST_HIT_TICK);
        float t = Mth.clamp(1f - distanceFromSweep / BLEND_TICKS, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    public BladePose pose(Vec3 feet, double eyeHeight, float yaw, float pitch, boolean mirrored, float age) {
        BladePose beforeRoll = authored(feet, eyeHeight, yaw, pitch, mirrored, age);
        if (edge == 0) return beforeRoll;
        Vec3 velocity = tipVelocity(feet, eyeHeight, yaw, pitch, mirrored, age);
        return beforeRoll.leadWithEdge(velocity, leadingEdge(mirrored), 1f);
    }

    public Vec3 tipVelocity(Vec3 feet, double eyeHeight, float yaw, float pitch, boolean mirrored, float age) {
        return authored(feet, eyeHeight, yaw, pitch, mirrored, age + 0.045f).point(Vec3.ZERO, BladePose.TIP_Z)
                .subtract(authored(feet, eyeHeight, yaw, pitch, mirrored, age - 0.045f).point(Vec3.ZERO, BladePose.TIP_Z)).scale(1 / 0.09);
    }

    private BladePose authored(Vec3 feet, double eyeHeight, float yaw, float pitch, boolean mirrored, float age) {
        float progress = Mth.clamp((age - 4f) / 5.5f, 0f, 1f);
        float cutAngle = Mth.lerp(progress, -72f, 72f) * leadingEdge(mirrored);
        Vec3 forward = Vec3.directionFromRotation(0, yaw);
        double hand = mirrored ? -0.26 : 0.26;
        var q = BladePose.frame(yaw, plane == 0 && edge != 0 ? 0f : pitch).rotateZ(plane * Mth.DEG_TO_RAD)
                .rotateY(-cutAngle * Mth.DEG_TO_RAD);
        float reach = edge == 0 ? Mth.lerp(progress, 0.24f, 0.94f) : 0.69f;
        var radial = q.transform(new Vector3f(0, 0, -reach));
        Vec3 centre = feet.add(forward.scale(0.27)).add(-forward.z * hand,
                eyeHeight * 0.64, forward.x * hand).add(radial.x, radial.y, radial.z);
        return new BladePose(centre, q);
    }
}
