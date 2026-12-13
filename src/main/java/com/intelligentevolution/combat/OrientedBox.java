package com.intelligentevolution.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Oriented bounding box: centre, three orthonormal axes and half extents along them. */
public record OrientedBox(Vec3 centre, Vec3 axisX, Vec3 axisY, Vec3 axisZ, double halfX, double halfY, double halfZ) {
    private static final Vec3[] WORLD = {new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1)};

    /** Separating axis test against an axis-aligned box (15 axes). */
    public boolean intersects(AABB box) {
        Vec3 bc = box.getCenter();
        double[] bh = {box.getXsize() / 2, box.getYsize() / 2, box.getZsize() / 2};
        Vec3 d = bc.subtract(centre);
        Vec3[] a = {axisX, axisY, axisZ};
        double[] ah = {halfX, halfY, halfZ};

        for (Vec3 axis : WORLD) if (separated(axis, d, a, ah, bh)) return false;
        for (Vec3 axis : a) if (separated(axis, d, a, ah, bh)) return false;
        for (Vec3 ax : a) {
            for (Vec3 w : WORLD) {
                Vec3 axis = ax.cross(w);
                if (axis.lengthSqr() < 1.0e-10) continue; // parallel edges: covered by the face axes
                if (separated(axis.normalize(), d, a, ah, bh)) return false;
            }
        }
        return true;
    }

    /** Separating axes for two finite blade volumes, including crossed blade edges. */
    public boolean intersects(OrientedBox other) {
        Vec3[] a = {axisX, axisY, axisZ}, b = {other.axisX, other.axisY, other.axisZ};
        Vec3 d = other.centre.subtract(centre);
        for (Vec3 axis : a) if (separates(other, d, axis)) return false;
        for (Vec3 axis : b) if (separates(other, d, axis)) return false;
        for (Vec3 av : a) {
            for (Vec3 bv : b) {
                Vec3 axis = av.cross(bv);
                if (axis.lengthSqr() > 1.0e-10 && separates(other, d, axis)) return false;
            }
        }
        return true;
    }

    private boolean separates(OrientedBox other, Vec3 d, Vec3 axis) {
        return Math.abs(d.dot(axis)) > projectionRadius(axis) + other.projectionRadius(axis);
    }

    private double projectionRadius(Vec3 axis) {
        return Math.abs(axis.dot(axisX)) * halfX + Math.abs(axis.dot(axisY)) * halfY + Math.abs(axis.dot(axisZ)) * halfZ;
    }

    private static boolean separated(Vec3 axis, Vec3 d, Vec3[] a, double[] ah, double[] bh) {
        double ra = ah[0] * Math.abs(a[0].dot(axis)) + ah[1] * Math.abs(a[1].dot(axis)) + ah[2] * Math.abs(a[2].dot(axis));
        double rb = bh[0] * Math.abs(axis.x) + bh[1] * Math.abs(axis.y) + bh[2] * Math.abs(axis.z);
        return Math.abs(d.dot(axis)) > ra + rb;
    }

    /** World-space AABB enclosing this box (for broad-phase entity queries). */
    public AABB bounds() {
        double ex = halfX * Math.abs(axisX.x) + halfY * Math.abs(axisY.x) + halfZ * Math.abs(axisZ.x);
        double ey = halfX * Math.abs(axisX.y) + halfY * Math.abs(axisY.y) + halfZ * Math.abs(axisZ.y);
        double ez = halfX * Math.abs(axisX.z) + halfY * Math.abs(axisY.z) + halfZ * Math.abs(axisZ.z);
        return new AABB(centre.x - ex, centre.y - ey, centre.z - ez, centre.x + ex, centre.y + ey, centre.z + ez);
    }

    /** The 8 corners (for debug drawing). */
    public Vec3[] corners() {
        Vec3[] out = new Vec3[8];
        int n = 0;
        for (int sx = -1; sx <= 1; sx += 2)
            for (int sy = -1; sy <= 1; sy += 2)
                for (int sz = -1; sz <= 1; sz += 2)
                    out[n++] = centre.add(axisX.scale(sx * halfX)).add(axisY.scale(sy * halfY)).add(axisZ.scale(sz * halfZ));
        return out;
    }
}
