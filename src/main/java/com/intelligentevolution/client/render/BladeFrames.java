package com.intelligentevolution.client.render;

import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.sword.SwordFormRules;
import net.minecraft.Util;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * Where each sword was actually drawn this frame: its centre and rotation as {@link SwordFormRenderer} placed it
 * (hover, travel, banking and attack poses included). Effects that hug the blade (Flame Blade, Thunder Acceleration's
 * charge arcs and afterimages) read it so they follow the visible blade, not a guess. Model convention as in
 * {@link BladePose}: blade toward local -Z, flat faces ±Y, +X to the right.
 */
public final class BladeFrames {
    public record Frame(Vec3 centre, Quaternionf rotation, float widthScale, float lengthScale) {
        public Frame(Vec3 centre, Quaternionf rotation) {
            this(centre, rotation, BladePose.MODEL_SCALE, BladePose.MODEL_SCALE);
        }

        /** World position of a model point (pixels, model space: {@code modelZ} along the blade, {@code modelX} across). */
        public Vec3 point(float modelX, float modelZ) {
            Vector3f v = rotation.transform(new Vector3f(modelX * widthScale / 16f, 0,
                    (modelZ - BladePose.CENTRE_Z) * lengthScale / 16f));
            return centre.add(v.x, v.y, v.z);
        }
    }

    private record Stamped(Frame frame, long millis) {}

    private static final Map<Integer, Stamped> FRAMES = new HashMap<>();
    /** A frame older than this is stale (sword off screen or not drawn): fall back to the hover pose. */
    private static final long STALE_MS = 150;

    static void put(Player player, Vec3 centre, Quaternionf rotation) {
        put(player, new Frame(centre, new Quaternionf(rotation)));
    }

    static void put(Player player, Frame frame) {
        FRAMES.put(player.getId(), new Stamped(frame, Util.getMillis()));
    }

    public static @org.jetbrains.annotations.Nullable Frame recentlyDrawn(Player player) {
        Stamped s = FRAMES.get(player.getId());
        return s != null && Util.getMillis() - s.millis() < STALE_MS ? s.frame() : null;
    }

    /** This frame's blade for {@code player}, or the plain hover pose if the sword was not drawn recently. */
    public static Frame get(Player player, float partial) {
        Frame frame = recentlyDrawn(player);
        if (frame != null) return frame;
        Quaternionf hover = new Quaternionf()
                .rotateY((180f - player.getViewYRot(partial)) * net.minecraft.util.Mth.DEG_TO_RAD)
                .rotateX(-70f * net.minecraft.util.Mth.DEG_TO_RAD);
        return new Frame(player.getPosition(partial).add(0, SwordFormRules.HEIGHT * 0.5, 0), hover);
    }

    public static void clear() {
        FRAMES.clear();
    }

    private BladeFrames() {}
}
