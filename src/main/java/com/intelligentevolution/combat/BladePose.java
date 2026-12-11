package com.intelligentevolution.combat;

import com.intelligentevolution.sword.SwordFormRules;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The sword's pose during an attack: where its centre is relative to the player position, and how it is rotated.
 * The rotation uses the renderer's model convention (blade toward local -Z, flat faces ±Y, local +X to the right),
 * so the renderer applies {@link #orientation()} directly and the server builds the hitbox from the same numbers.
 */
public record BladePose(Vec3 offset, Quaternionf orientation) {
    /** Model-space Z (pixels) of the sword's centre, guard and tip; must match the model and the renderer. */
    public static final float MODEL_SCALE = 0.33f, CENTRE_Z = -7.5f, GUARD_Z = 0f, TIP_Z = -35.5f;
    /** Gameplay margin around the blade, in blocks (blade is thin; a little forgiveness reads as fair). */
    public static final double BLADE_MARGIN_SIDE = 0.2, BLADE_MARGIN_TIP = 0.12;
    public static final float MAX_FRAME_PITCH = 60f;

    /** Attack frame: facing yaw/pitch (Minecraft convention: pitch positive looks down). */
    public static Quaternionf frame(float yaw, float pitch) {
        float clamped = Mth.clamp(pitch, -MAX_FRAME_PITCH, MAX_FRAME_PITCH);
        return new Quaternionf().rotateY((180f - yaw) * Mth.DEG_TO_RAD).rotateX(-clamped * Mth.DEG_TO_RAD);
    }

    public static BladePose of(AttackDefinition def, float t, float frameYaw, float framePitch) {
        Keyframe k = def.sample(t);
        Quaternionf frame = frame(frameYaw, framePitch);
        float a = k.angle() * Mth.DEG_TO_RAD;
        // local: +X right, +Y up, -Z forward
        Vector3f local = new Vector3f(k.radius() * Mth.sin(a), k.height(), -k.radius() * Mth.cos(a));
        frame.transform(local);
        Quaternionf orientation = new Quaternionf(frame)
                .rotateY(-k.yaw() * Mth.DEG_TO_RAD)
                .rotateX(k.pitch() * Mth.DEG_TO_RAD)
                .rotateZ(k.roll() * Mth.DEG_TO_RAD);
        return new BladePose(new Vec3(local.x, local.y + SwordFormRules.HEIGHT * 0.5, local.z), orientation);
    }

    /** Unit vector from guard to tip in world space. */
    public Vec3 tipDirection() {
        Vector3f v = orientation.transform(new Vector3f(0, 0, -1));
        return new Vec3(v.x, v.y, v.z);
    }

    /** World position of the point at model-space Z {@code modelZ} (pixels, e.g. {@link #TIP_Z}) on the blade axis. */
    public Vec3 point(Vec3 playerPos, float modelZ) {
        Vector3f az = orientation.transform(new Vector3f(0, 0, 1));
        double d = (modelZ - CENTRE_Z) * MODEL_SCALE / 16f;
        return playerPos.add(offset).add(az.x * d, az.y * d, az.z * d);
    }

    /** The blade's hitbox (guard to tip plus margins) for a sword whose player position is {@code playerPos}. */
    public OrientedBox hitbox(Vec3 playerPos) {
        float px = MODEL_SCALE / 16f;
        double guard = (GUARD_Z - CENTRE_Z) * px;  // +0.155: toward the pommel
        double tip = (TIP_Z - CENTRE_Z) * px - BLADE_MARGIN_TIP; // negative: toward the tip
        double mid = (guard + tip) / 2;
        Vector3f ax = orientation.transform(new Vector3f(1, 0, 0));
        Vector3f ay = orientation.transform(new Vector3f(0, 1, 0));
        Vector3f az = orientation.transform(new Vector3f(0, 0, 1));
        Vec3 axisZ = new Vec3(az.x, az.y, az.z);
        Vec3 centre = playerPos.add(offset).add(axisZ.scale(mid));
        return new OrientedBox(centre, new Vec3(ax.x, ax.y, ax.z), new Vec3(ay.x, ay.y, ay.z), axisZ,
                BLADE_MARGIN_SIDE, BLADE_MARGIN_SIDE, (guard - tip) / 2);
    }
}
