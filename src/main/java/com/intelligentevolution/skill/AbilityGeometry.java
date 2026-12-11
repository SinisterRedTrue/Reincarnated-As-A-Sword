package com.intelligentevolution.skill;

import com.intelligentevolution.combat.OrientedBox;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Pure hit-shape maths for abilities (no world access; covered by GameTests). */
public final class AbilityGeometry {
    /** Crescent radius and arc, matching the client mesh ({@code Meshes.crescent(…, 2.2, 110, …)}) at scale 1. */
    public static final float CRESCENT_RADIUS = 2.2f, CRESCENT_ARC_DEG = 110f;
    public static final int CRESCENT_BOXES = 5;
    /** Half thickness of the crescent across its plane (the visible wind body is ~0.55 thick). */
    public static final double CRESCENT_HALF_THICKNESS = 0.45;

    /**
     * Same frame as the client's {@code VfxEffect.facing(dir, roll)}: local +Z along {@code dir}, rolled around it.
     */
    public static Quaternionf frame(Vec3 dir, float rollDeg) {
        Vec3 d = dir.lengthSqr() < 1.0e-8 ? new Vec3(0, 0, 1) : dir.normalize();
        float yaw = (float) Math.atan2(d.x, d.z);
        float pitch = (float) -Math.asin(Mth.clamp(d.y, -1.0, 1.0));
        return new Quaternionf().rotateY(yaw).rotateX(pitch).rotateZ(rollDeg * Mth.DEG_TO_RAD);
    }

    /**
     * The crescent's hit volume after moving {@code step} blocks to {@code apex}: {@link #CRESCENT_BOXES} boxes along
     * the arc (tips trail behind the apex, as on the mesh), each stretched back over the step so fast travel cannot
     * skip a target.
     */
    public static List<OrientedBox> crescentBoxes(Vec3 apex, Vec3 dir, float rollDeg, float scale, double step) {
        Quaternionf q = frame(dir, rollDeg);
        Vec3 ax = axis(q, 1, 0, 0), ay = axis(q, 0, 1, 0), az = axis(q, 0, 0, 1);
        float radius = CRESCENT_RADIUS * scale;
        float arc = CRESCENT_ARC_DEG * Mth.DEG_TO_RAD;
        float seg = arc / CRESCENT_BOXES;
        List<OrientedBox> out = new ArrayList<>(CRESCENT_BOXES);
        for (int i = 0; i < CRESCENT_BOXES; i++) {
            float t0 = -arc / 2 + seg * i, t1 = t0 + seg, tm = (t0 + t1) / 2;
            double x0 = radius * Mth.sin(t0), x1 = radius * Mth.sin(t1);
            double z0 = radius * Mth.cos(t0) - radius, z1 = radius * Mth.cos(t1) - radius;
            double halfX = Math.abs(x1 - x0) / 2 + 0.1;
            double halfZ = Math.abs(z1 - z0) / 2 + step / 2 + 0.25;
            double cx = (x0 + x1) / 2, cz = (z0 + z1) / 2 - step / 2;
            Vec3 centre = apex.add(ax.scale(cx)).add(az.scale(cz));
            out.add(new OrientedBox(centre, ax, ay, az, halfX, CRESCENT_HALF_THICKNESS * Math.max(0.6, scale), halfZ));
        }
        return out;
    }

    /** A box around the segment {@code a → b} with radius {@code r} (a capsule, slightly generous at the ends). */
    public static OrientedBox segmentBox(Vec3 a, Vec3 b, double r) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        Vec3 z = len < 1.0e-6 ? new Vec3(0, 0, 1) : d.scale(1 / len);
        Vec3 ref = Math.abs(z.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 x = ref.cross(z).normalize();
        Vec3 y = z.cross(x);
        return new OrientedBox(a.add(d.scale(0.5)), x, y, z, r, r, len / 2 + r);
    }

    private static Vec3 axis(Quaternionf q, float x, float y, float z) {
        Vector3f v = q.transform(new Vector3f(x, y, z));
        return new Vec3(v.x, v.y, v.z);
    }

    private AbilityGeometry() {}
}
