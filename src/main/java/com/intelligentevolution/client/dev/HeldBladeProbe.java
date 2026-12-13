package com.intelligentevolution.client.dev;

import com.intelligentevolution.client.ResonanceClient;
import com.intelligentevolution.client.render.BladeFrames;
import com.intelligentevolution.client.render.HeldSwordLayer;
import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.OrientedBox;
import com.intelligentevolution.resonance.HeldBladeMotion;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Dev capture only. Compares the baked GeckoLib blade with the pose that supplies server collision. */
final class HeldBladeProbe {
    private static @Nullable AbstractClientPlayer carrier;
    private static @Nullable Samples samples;

    static void register(IEventBus events) {
        events.addListener(HeldBladeProbe::onRender);
    }

    static void watch(@Nullable AbstractClientPlayer player) {
        carrier = player;
        samples = null;
    }

    static @Nullable Samples contact(HeldBladeMotion motion, int stage, long earliestStart) {
        return samples != null && samples.motion == motion && samples.stage == stage && samples.start >= earliestStart
                ? samples : null;
    }

    private static void onRender(RenderLevelStageEvent event) {
        if (carrier == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        AbstractClientPlayer sword = HeldSwordLayer.heldSword(carrier);
        var swing = ResonanceClient.heldSwing(carrier);
        if (sword == null || swing == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        if (HeldBladeMotion.contactBlend(swing.age(carrier, partial)) < 1f) return;
        BladeFrames.Frame rendered = BladeFrames.recentlyDrawn(sword);
        if (rendered == null) return;

        BladePose expected = swing.pose(carrier, partial);
        OrientedBox volume = expected.hitbox(Vec3.ZERO);
        int stage = SwordFormService.form(sword).stage();
        float width = BladePose.edgeWidth(stage);
        Vec3 tip = rendered.point(0f, BladePose.FX_TIP_Z);
        Vec3 left = rendered.point(width, BladePose.EDGE_MID_Z);
        Vec3 right = rendered.point(-width, BladePose.EDGE_MID_Z);
        if (samples == null || samples.start != swing.start()) {
            samples = new Samples(swing.motion(), stage, swing.start());
        }
        samples.frames++;
        samples.centreError = Math.max(samples.centreError, rendered.centre().distanceTo(expected.offset()));
        samples.tipError = Math.max(samples.tipError, tip.distanceTo(expected.point(Vec3.ZERO, BladePose.FX_TIP_Z)));
        samples.edgeError = Math.max(samples.edgeError, Math.max(
                left.distanceTo(expected.point(Vec3.ZERO, width, BladePose.EDGE_MID_Z)),
                right.distanceTo(expected.point(Vec3.ZERO, -width, BladePose.EDGE_MID_Z))));
        samples.contained &= contains(volume, tip) && contains(volume, left) && contains(volume, right);
    }

    private static boolean contains(OrientedBox box, Vec3 point) {
        Vec3 local = point.subtract(box.centre());
        return Math.abs(local.dot(box.axisX())) <= box.halfX()
                && Math.abs(local.dot(box.axisY())) <= box.halfY()
                && Math.abs(local.dot(box.axisZ())) <= box.halfZ();
    }

    static final class Samples {
        final HeldBladeMotion motion;
        final int stage;
        final long start;
        int frames;
        double centreError, tipError, edgeError;
        boolean contained = true;

        private Samples(HeldBladeMotion motion, int stage, long start) {
            this.motion = motion;
            this.stage = stage;
            this.start = start;
        }

        boolean aligned() {
            return frames >= 2 && contained && Math.max(centreError, Math.max(tipError, edgeError)) < 0.02;
        }

        String report() {
            return String.format(Locale.ROOT, "%d frames, start tick %d, max centre %.5f tip %.5f edge %.5f blocks, inside volume %s",
                    frames, start, centreError, tipError, edgeError, contained);
        }
    }

    private HeldBladeProbe() {}
}
