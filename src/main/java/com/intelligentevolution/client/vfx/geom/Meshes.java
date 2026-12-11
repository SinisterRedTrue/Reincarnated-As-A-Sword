package com.intelligentevolution.client.vfx.geom;

import net.minecraft.util.Mth;

/** Procedural meshes. All are unit-sized; emitters scale them. */
public final class Meshes {
    /**
     * Crescent wave: a curved band bowed forward (+Z) whose arc spans {@code arcDeg} around +Y at {@code radius}.
     * Its half-height tapers to points at both ends ({@code sin(pi s)^taper}); the upper and lower halves sweep back
     * by {@code sweep} × height, so it reads as a blade-like wedge from the side and a wide crescent from behind.
     * u runs 0..1 along the arc, v 0 (bottom) → 0.5 (leading edge) → 1 (top).
     */
    public static VfxMesh crescent(int segments, float radius, float arcDeg, float halfHeight, float sweep, float taper) {
        VfxMesh mesh = new VfxMesh();
        float arc = arcDeg * Mth.DEG_TO_RAD;
        for (int i = 0; i < segments; i++) {
            float s0 = (float) i / segments, s1 = (float) (i + 1) / segments;
            for (int half = 0; half < 2; half++) {
                float sign = half == 0 ? -1f : 1f;
                float vEdge = half == 0 ? 0f : 1f;
                float[] a = crescentPoint(s0, radius, arc, halfHeight, sweep, taper, 0f);
                float[] b = crescentPoint(s0, radius, arc, halfHeight, sweep, taper, sign);
                float[] c = crescentPoint(s1, radius, arc, halfHeight, sweep, taper, sign);
                float[] d = crescentPoint(s1, radius, arc, halfHeight, sweep, taper, 0f);
                float t0 = (s0 - 0.5f) * arc, t1 = (s1 - 0.5f) * arc;
                float aw0 = edgeFade(s0), aw1 = edgeFade(s1);
                mesh.vertex(a[0], a[1], a[2], s0, 0.5f, Mth.sin(t0), 0, Mth.cos(t0), aw0);
                mesh.vertex(b[0], b[1], b[2], s0, vEdge, Mth.sin(t0), 0, Mth.cos(t0), aw0);
                mesh.vertex(c[0], c[1], c[2], s1, vEdge, Mth.sin(t1), 0, Mth.cos(t1), aw1);
                mesh.vertex(d[0], d[1], d[2], s1, 0.5f, Mth.sin(t1), 0, Mth.cos(t1), aw1);
            }
        }
        return mesh;
    }

    private static float[] crescentPoint(float s, float radius, float arc, float halfHeight, float sweep, float taper, float side) {
        float t = (s - 0.5f) * arc;
        float h = halfHeight * (float) Math.pow(Math.max(0f, Mth.sin(Mth.PI * s)), taper) * side;
        float x = radius * Mth.sin(t);
        float z = radius * Mth.cos(t) - radius;
        return new float[]{x, h, z - Math.abs(h) * sweep};
    }

    private static float edgeFade(float s) {
        return Mth.clamp(Math.min(s, 1f - s) * 8f, 0f, 1f);
    }

    /**
     * Flat ring band in the local XZ plane: outer radius 1 at y 0, inner radius {@code 1 - width} raised by
     * {@code lift}. u runs around the ring (0..segments/8 so noise does not stretch), v 0 inner → 1 outer.
     */
    public static VfxMesh ring(int segments, float width, float lift) {
        VfxMesh mesh = new VfxMesh();
        float inner = 1f - width;
        for (int i = 0; i < segments; i++) {
            float a0 = Mth.TWO_PI * i / segments, a1 = Mth.TWO_PI * (i + 1) / segments;
            float u0 = i / 8f, u1 = (i + 1) / 8f;
            mesh.vertex(Mth.sin(a0) * inner, lift, Mth.cos(a0) * inner, u0, 0f, 0, 1, 0, 1f);
            mesh.vertex(Mth.sin(a0), 0, Mth.cos(a0), u0, 1f, 0, 1, 0, 1f);
            mesh.vertex(Mth.sin(a1), 0, Mth.cos(a1), u1, 1f, 0, 1, 0, 1f);
            mesh.vertex(Mth.sin(a1) * inner, lift, Mth.cos(a1) * inner, u1, 0f, 0, 1, 0, 1f);
        }
        return mesh;
    }

    /** Unit UV sphere; u = longitude 0..1 (×4 for noise density), v = latitude 0..1. */
    public static VfxMesh sphere(int lon, int lat) {
        VfxMesh mesh = new VfxMesh();
        for (int j = 0; j < lat; j++) {
            float p0 = Mth.PI * j / lat, p1 = Mth.PI * (j + 1) / lat;
            for (int i = 0; i < lon; i++) {
                float t0 = Mth.TWO_PI * i / lon, t1 = Mth.TWO_PI * (i + 1) / lon;
                spherePoint(mesh, t0, p0, i, j, lon, lat);
                spherePoint(mesh, t0, p1, i, j + 1, lon, lat);
                spherePoint(mesh, t1, p1, i + 1, j + 1, lon, lat);
                spherePoint(mesh, t1, p0, i + 1, j, lon, lat);
            }
        }
        return mesh;
    }

    private static void spherePoint(VfxMesh mesh, float theta, float phi, int i, int j, int lon, int lat) {
        float x = Mth.sin(phi) * Mth.sin(theta), y = Mth.cos(phi), z = Mth.sin(phi) * Mth.cos(theta);
        mesh.vertex(x, y, z, 4f * i / lon, (float) j / lat, x, y, z, 1f);
    }

    /**
     * Flame sheets hugging a blade (blocks, sword-model frame: blade toward -Z from {@code z0} to {@code z1}, half width
     * {@code halfWidth} along X, flat faces ±Y). Four sheets grow outward from the blade (±X edges, ±Y faces) by
     * {@code reach}, tapering toward the tip. u = 0 at the blade (hot) → 1 at the outer edge, v 0..1 along the blade.
     */
    public static VfxMesh bladeFlame(int segments, float z0, float z1, float halfWidth, float halfThickness, float reach) {
        VfxMesh mesh = new VfxMesh();
        float[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (float[] d : dirs) {
            float base = d[0] != 0 ? halfWidth : halfThickness;
            float sheetReach = d[0] != 0 ? reach : reach * 0.7f;
            for (int i = 0; i < segments; i++) {
                float v0 = (float) i / segments, v1 = (float) (i + 1) / segments;
                float za = Mth.lerp(v0, z0, z1), zb = Mth.lerp(v1, z0, z1);
                float ra = sheetReach * (1f - 0.65f * v0), rb = sheetReach * (1f - 0.65f * v1);
                float ia = base * (1f - 0.8f * v0), ib = base * (1f - 0.8f * v1);
                float nx = d[1], ny = d[0]; // sheet normal (perpendicular to the outward direction and the blade)
                mesh.vertex(d[0] * ia, d[1] * ia, za, 0f, v0, nx, ny, 0, 1f);
                mesh.vertex(d[0] * (ia + ra), d[1] * (ia + ra), za, 1f, v0, nx, ny, 0, 1f);
                mesh.vertex(d[0] * (ib + rb), d[1] * (ib + rb), zb, 1f, v1, nx, ny, 0, 1f);
                mesh.vertex(d[0] * ib, d[1] * ib, zb, 0f, v1, nx, ny, 0, 1f);
            }
        }
        return mesh;
    }

    /**
     * Flat sword silhouette in the XZ plane (blocks, sword-model frame, centred on the sword's centre): tapered blade
     * toward -Z, a cross guard and a grip. For afterimages. u across, v along.
     */
    public static VfxMesh swordSilhouette(float tipZ, float guardZ, float pommelZ, float bladeHalf, float guardHalf) {
        VfxMesh mesh = new VfxMesh();
        int n = 6;
        for (int i = 0; i < n; i++) {
            float s0 = (float) i / n, s1 = (float) (i + 1) / n;
            float z0 = Mth.lerp(s0, guardZ, tipZ), z1 = Mth.lerp(s1, guardZ, tipZ);
            float w0 = bladeHalf * (s0 < 0.75f ? 1f : (1f - s0) / 0.25f), w1 = bladeHalf * (s1 < 0.75f ? 1f : (1f - s1) / 0.25f);
            quadXZ(mesh, -w0, z0, w0, z0, w1, z1, -w1, z1, s0, s1);
        }
        float g = 0.035f;
        quadXZ(mesh, -guardHalf, guardZ + g, guardHalf, guardZ + g, guardHalf, guardZ - g, -guardHalf, guardZ - g, 0f, 0.05f);
        float grip = bladeHalf * 0.5f;
        quadXZ(mesh, -grip, pommelZ, grip, pommelZ, grip, guardZ, -grip, guardZ, 0f, 0.1f);
        return mesh;
    }

    private static void quadXZ(VfxMesh mesh, float ax, float az, float bx, float bz, float cx, float cz, float dx, float dz,
                               float v0, float v1) {
        mesh.vertex(ax, 0, az, 0f, v0, 0, 1, 0, 1f);
        mesh.vertex(bx, 0, bz, 1f, v0, 0, 1, 0, 1f);
        mesh.vertex(cx, 0, cz, 1f, v1, 0, 1, 0, 1f);
        mesh.vertex(dx, 0, dz, 0f, v1, 0, 1, 0, 1f);
    }

    private Meshes() {}

    // ------------------------------------------------------------------------------------------ crystals

    /**
     * Faceted magic crystal, centred on the origin, long axis +Y (blocks before the effect's scale). Rarity 0 = one
     * hexagonal shard, 1 = a shard with two side shards, 2 = a tall shard in a crown of five. {@code inner} builds the
     * glowing core instead (the main shard only, shrunk). UVs: u along the shard (noise flow), v across each facet
     * (0 at one edge, 1 at the other) so the energy material draws a bright line down every facet.
     */
    public static VfxMesh crystal(int rarity, boolean inner) {
        VfxMesh mesh = new VfxMesh();
        float k = inner ? 0.5f : 1f;
        switch (rarity) {
            case 1 -> {
                shard(mesh, new org.joml.Vector3f(0, -0.25f * k, 0), 0f, 0f, 0.12f * k, 0.10f * k, 0.24f * k, 0.20f * k, 6, 0.1f);
                if (!inner) {
                    shard(mesh, new org.joml.Vector3f(0.05f, -0.2f, 0.03f), 40f, 32f, 0.06f, 0.04f, 0.10f, 0.10f, 5, 0.4f);
                    shard(mesh, new org.joml.Vector3f(-0.05f, -0.2f, -0.02f), 205f, 28f, 0.055f, 0.04f, 0.08f, 0.09f, 5, 0.9f);
                }
            }
            case 2 -> {
                shard(mesh, new org.joml.Vector3f(0, -0.3f * k, 0), 0f, 0f, 0.13f * k, 0.10f * k, 0.32f * k, 0.24f * k, 6, 0.2f);
                if (!inner) {
                    for (int i = 0; i < 5; i++) {
                        float az = i * 72f + 15f;
                        float a = az * Mth.DEG_TO_RAD;
                        shard(mesh, new org.joml.Vector3f(Mth.sin(a) * 0.07f, -0.26f, Mth.cos(a) * 0.07f), az, 34f + (i % 2) * 8f,
                                0.05f, 0.03f, 0.09f + (i % 3) * 0.02f, 0.09f, 5, i * 0.7f);
                    }
                }
            }
            default -> shard(mesh, new org.joml.Vector3f(0, -0.25f * k, 0), 0f, 0f, 0.13f * k, 0.12f * k, 0.18f * k, 0.20f * k, 6, 0f);
        }
        return mesh;
    }

    /** A small three-sided shell fragment (absorption), centred on the origin. */
    public static VfxMesh crystalFragment() {
        VfxMesh mesh = new VfxMesh();
        shard(mesh, new org.joml.Vector3f(0, -0.05f, 0), 0f, 0f, 0.045f, 0.03f, 0.02f, 0.05f, 3, 0f);
        return mesh;
    }

    /**
     * One faceted shard: a bottom point, a prism body and a top point. Starts at {@code base}, grows along the
     * direction tilted {@code tiltDeg} from +Y toward azimuth {@code azimuthDeg}; {@code twist} rotates the facets.
     */
    private static void shard(VfxMesh mesh, org.joml.Vector3f base, float azimuthDeg, float tiltDeg, float radius,
                              float bottomLen, float bodyLen, float topLen, int sides, float twist) {
        float az = azimuthDeg * Mth.DEG_TO_RAD, tilt = tiltDeg * Mth.DEG_TO_RAD;
        org.joml.Vector3f axis = new org.joml.Vector3f(Mth.sin(az) * Mth.sin(tilt), Mth.cos(tilt), Mth.cos(az) * Mth.sin(tilt)).normalize();
        org.joml.Vector3f side = Math.abs(axis.y) > 0.9f ? new org.joml.Vector3f(1, 0, 0) : new org.joml.Vector3f(0, 1, 0);
        org.joml.Vector3f e1 = new org.joml.Vector3f(side).cross(axis).normalize();
        org.joml.Vector3f e2 = new org.joml.Vector3f(axis).cross(e1).normalize();
        org.joml.Vector3f bottom = new org.joml.Vector3f(base);
        org.joml.Vector3f c0 = new org.joml.Vector3f(axis).mul(bottomLen).add(base);
        org.joml.Vector3f c1 = new org.joml.Vector3f(axis).mul(bottomLen + bodyLen).add(base);
        org.joml.Vector3f top = new org.joml.Vector3f(axis).mul(bottomLen + bodyLen + topLen).add(base);
        float total = bottomLen + bodyLen + topLen;
        float u0 = 0f, u1 = bottomLen / total, u2 = (bottomLen + bodyLen) / total;
        org.joml.Vector3f[] ring0 = new org.joml.Vector3f[sides], ring1 = new org.joml.Vector3f[sides];
        for (int i = 0; i < sides; i++) {
            float a = Mth.TWO_PI * i / sides + twist;
            org.joml.Vector3f off = new org.joml.Vector3f(e1).mul(Mth.cos(a)).add(new org.joml.Vector3f(e2).mul(Mth.sin(a)));
            ring0[i] = new org.joml.Vector3f(off).mul(radius).add(c0);
            ring1[i] = new org.joml.Vector3f(off).mul(radius * 0.88f).add(c1);
        }
        for (int i = 0; i < sides; i++) {
            int j = (i + 1) % sides;
            facet(mesh, bottom, bottom, ring0[j], ring0[i], u0, u0, u1, u1);
            facet(mesh, ring0[i], ring0[j], ring1[j], ring1[i], u1, u1, u2, u2);
            facet(mesh, ring1[i], ring1[j], top, top, u2, u2, 1f, 1f);
        }
    }

    /** Flat-shaded quad (a, b, c, d); a triangle when two corners coincide. v runs 0 → 1 from the a/d side to the b/c side. */
    private static void facet(VfxMesh mesh, org.joml.Vector3f a, org.joml.Vector3f b, org.joml.Vector3f c, org.joml.Vector3f d,
                              float ua, float ub, float uc, float ud) {
        org.joml.Vector3f p = a.equals(b) ? c : b;
        org.joml.Vector3f n = new org.joml.Vector3f(p).sub(a).cross(new org.joml.Vector3f(d).sub(a));
        if (n.lengthSquared() < 1.0e-12f) n.set(new org.joml.Vector3f(c).sub(a).cross(new org.joml.Vector3f(d).sub(b)));
        n.normalize();
        mesh.vertex(a.x, a.y, a.z, ua, 0f, n.x, n.y, n.z, 1f);
        mesh.vertex(b.x, b.y, b.z, ub, 1f, n.x, n.y, n.z, 1f);
        mesh.vertex(c.x, c.y, c.z, uc, 1f, n.x, n.y, n.z, 1f);
        mesh.vertex(d.x, d.y, d.z, ud, 0f, n.x, n.y, n.z, 1f);
    }
}
