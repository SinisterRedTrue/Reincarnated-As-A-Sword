package com.intelligentevolution.client.vfx.geom;

import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Branching lightning by recursive midpoint displacement. */
public final class LightningBolt {
    /** One straight piece; {@code width} is relative (1 = main channel). */
    public record Segment(Vec3 a, Vec3 b, float width) {}

    /**
     * @param generations  subdivision passes (each doubles the segment count of every channel)
     * @param displacement maximum sideways offset of the first midpoint, in blocks; halves every pass
     * @param branchChance chance per new midpoint to fork a side channel
     */
    public static List<Segment> generate(Vec3 from, Vec3 to, RandomSource random, int generations, double displacement,
                                         float branchChance) {
        List<Segment> segs = new ArrayList<>();
        segs.add(new Segment(from, to, 1f));
        double disp = displacement;
        for (int g = 0; g < generations; g++) {
            List<Segment> next = new ArrayList<>(segs.size() * 2 + 4);
            for (Segment s : segs) {
                Vec3 dir = s.b.subtract(s.a);
                Vec3 mid = s.a.add(dir.scale(0.5)).add(perpendicular(dir, random).scale((random.nextDouble() * 2 - 1) * disp * s.width));
                next.add(new Segment(s.a, mid, s.width));
                next.add(new Segment(mid, s.b, s.width));
                if (s.width > 0.3f && random.nextFloat() < branchChance) {
                    Vec3 branchDir = s.b.subtract(mid).add(perpendicular(dir, random).scale(dir.length() * 0.6)).scale(0.7);
                    next.add(new Segment(mid, mid.add(branchDir), s.width * 0.55f));
                }
            }
            segs = next;
            disp *= 0.5;
        }
        return segs;
    }

    private static Vec3 perpendicular(Vec3 dir, RandomSource random) {
        Vec3 r = new Vec3(random.nextDouble() - 0.5, random.nextDouble() - 0.5, random.nextDouble() - 0.5);
        Vec3 n = dir.normalize();
        Vec3 p = r.subtract(n.scale(r.dot(n)));
        double len = p.length();
        return len < 1.0e-6 ? new Vec3(1, 0, 0) : p.scale(1.0 / len);
    }

    private LightningBolt() {}
}
