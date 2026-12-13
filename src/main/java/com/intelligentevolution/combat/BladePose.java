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
    public static final float EDGE_MID_X = 2.8f, EDGE_MID_Z = -13f;
    public static final float FX_TIP_Z = -34.3f;
    /** Gameplay margin around the blade, in blocks (blade is thin; a little forgiveness reads as fair). */
    public static final double BLADE_MARGIN_SIDE = 0.2, BLADE_MARGIN_TIP = 0.12;
    public static final float MAX_FRAME_PITCH = 60f;

    /** Attack frame: facing yaw/pitch (Minecraft convention: pitch positive looks down). */
    public static Quaternionf frame(float yaw, float pitch) {
        float clamped = Mth.clamp(pitch, -MAX_FRAME_PITCH, MAX_FRAME_PITCH);
        return new Quaternionf().rotateY((180f - yaw) * Mth.DEG_TO_RAD).rotateX(-clamped * Mth.DEG_TO_RAD);
    }

    public static BladePose of(AttackDefinition def, float t, float frameYaw, float framePitch) {
        BladePose pose = authored(def, t, frameYaw, framePitch);
        float weight = Mth.clamp(Math.min(t - def.phases().hitStart() + 1.5f,
                def.phases().hitEnd() + 1.5f - t) / 1.5f, 0f, 1f);
        if (weight <= 0f) return pose;
        if (def.cutPlane().isPresent()) {
            return pose.leadWithEdge(tipVelocity(def, t, frameYaw, framePitch), leadingEdge(def), weight);
        }
        if (def.dash().isPresent() || def.sample(def.phases().hitEnd()).radius() > def.sample(def.phases().hitStart()).radius() + 0.35f) {
            Vec3 travel = authored(def, t + 0.05f, frameYaw, framePitch).offset
                    .subtract(authored(def, t - 0.05f, frameYaw, framePitch).offset);
            if (travel.lengthSqr() > 1e-8 && travel.dot(pose.tipDirection()) > 0) {
                var axis = new Vector3f((float) travel.x, (float) travel.y, (float) travel.z).normalize();
                var forward = pose.orientation.transform(new Vector3f(0, 0, -1));
                var turn = new Quaternionf().rotationTo(forward, axis);
                return new BladePose(pose.offset, new Quaternionf(pose.orientation).slerp(turn.mul(pose.orientation), weight));
            }
        }
        return pose;
    }

    public static Vec3 tipVelocity(AttackDefinition def, float t, float yaw, float pitch) {
        float low = Math.max(def.phases().hitStart(), t - 0.05f);
        float high = Math.min(def.phases().hitEnd(), t + 0.05f);
        if (low >= high) {
            float edge = Mth.clamp(t, def.phases().hitStart() + 0.05f, def.phases().hitEnd() - 0.05f);
            low = edge - 0.05f;
            high = edge + 0.05f;
        }
        return authored(def, high, yaw, pitch).point(Vec3.ZERO, TIP_Z)
                .subtract(authored(def, low, yaw, pitch).point(Vec3.ZERO, TIP_Z)).scale(1.0 / (high - low));
    }

    /** Aligns the sharpened local edge to the instantaneous cut tangent while keeping the blade's length axis. */
    public BladePose leadWithEdge(Vec3 velocity, float edge, float weight) {
        Vector3f local = new Quaternionf(orientation).conjugate()
                .transform(new Vector3f((float) velocity.x, (float) velocity.y, (float) velocity.z));
        if (local.x * local.x + local.y * local.y < 1e-8f) return this;
        float sign = Math.copySign(1f, edge);
        float roll = (float) Math.atan2(sign * local.y, sign * local.x);
        return new BladePose(offset, new Quaternionf(orientation).rotateZ(weight * roll));
    }

    private static BladePose authored(AttackDefinition def, float t, float frameYaw, float framePitch) {
        Keyframe k = def.sample(t);
        boolean horizontal = def.cutPlane().orElse(Float.NaN) == 0f;
        Quaternionf frame = frame(frameYaw, horizontal ? 0f : framePitch);
        if (def.cutPlane().isPresent()) {
            frame.rotateZ(def.cutPlane().get() * Mth.DEG_TO_RAD);
        }
        float a = k.angle() * Mth.DEG_TO_RAD;
        // local: +X right, +Y up, -Z forward
        Vector3f local = new Vector3f(k.radius() * Mth.sin(a), k.height(), -k.radius() * Mth.cos(a));
        frame.transform(local);
        if (horizontal) {
            // Mouse pitch selects the cut's elevation. Its contact sweep remains level in world space.
            float blend = Mth.clamp(Math.min(t, def.totalTicks() - t) / 3f, 0f, 1f);
            float aim = Mth.clamp(framePitch, -MAX_FRAME_PITCH, MAX_FRAME_PITCH);
            local.y -= Mth.sin(aim * Mth.DEG_TO_RAD) * 1.1f * blend * blend * (3f - 2f * blend);
        }
        // The polar arc establishes the long axis. The cut tangent supplies the contact roll in of().
        float yaw = k.yaw() + (def.cutPlane().isPresent() ? k.angle() : 0f);
        Quaternionf orientation = new Quaternionf(frame)
                .rotateY(-yaw * Mth.DEG_TO_RAD)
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
        return point(playerPos, 0, modelZ);
    }

    public Vec3 point(Vec3 playerPos, float modelX, float modelZ) {
        float scale = MODEL_SCALE / 16f;
        Vector3f p = orientation.transform(new Vector3f(modelX * scale, 0, (modelZ - CENTRE_Z) * scale));
        return playerPos.add(offset).add(p.x, p.y, p.z);
    }

    public static float leadingEdge(AttackDefinition def) {
        if (def.cutPlane().isEmpty()) return 0f;
        float start = def.sample(def.phases().hitStart()).angle();
        float end = def.sample(def.phases().hitEnd()).angle();
        return Math.copySign(EDGE_MID_X, end - start);
    }

    public static float edgeWidth(int stage) {
        return switch (stage) {
            case 2 -> 3f;
            case 3 -> 3.2f;
            default -> EDGE_MID_X;
        };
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
