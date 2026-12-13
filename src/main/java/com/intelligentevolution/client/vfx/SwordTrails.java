package com.intelligentevolution.client.vfx;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.client.combat.ClientCombat;
import com.intelligentevolution.client.ResonanceClient;
import com.intelligentevolution.client.render.BladeFrames;
import com.intelligentevolution.client.render.HeldSwordLayer;
import com.intelligentevolution.client.vfx.emitter.RibbonEmitter;
import com.intelligentevolution.client.vfx.timeline.Curve;
import com.intelligentevolution.combat.AttackDefinition;
import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Slash trails for every attacking sword, driven by the same attack keyframes that place the blade and its hitbox.
 * Each frame the blade edge (a point a third of the way up the blade, and just past the tip) is sampled at quarter
 * tick steps from where the last frame left off, so the trail follows the true arc at any frame rate. The trail
 * shows from the start of the acceleration phase to halfway through follow-through, and glows brighter in the hit
 * window. When the swing ends the trail detaches and fades.
 */
public final class SwordTrails {
    public static final ResourceLocation ID = IntelligentEvolution.id("sword_trail");
    private static final float STEP = 0.25f;
    /** Model-space Z (pixels) of the trail's inner edge, and how far past the tip the outer edge reaches. */
    private static final float INNER_Z = BladePose.EDGE_MID_Z, OUTER_Z = BladePose.TIP_Z;
    static final int CORE = 0xCFF2FF, BODY = 0x9CCBFF;

    private static final class Trail {
        final VfxEffect fx;
        final RibbonEmitter ribbon;
        final AttackDefinition def;
        float lastT;
        Vec3 lastPos;

        Trail(VfxEffect fx, RibbonEmitter ribbon, AttackDefinition def, float t, Vec3 pos) {
            this.fx = fx;
            this.ribbon = ribbon;
            this.def = def;
            this.lastT = t;
            this.lastPos = pos;
        }
    }

    private static final Map<Integer, Trail> TRAILS = new HashMap<>();
    /** Number of trails started since launch (capture checks). */
    public static int started;

    static void update(float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        for (Player player : mc.level.players()) {
            if (player.getVehicle() instanceof AbstractClientPlayer carrier && HeldSwordLayer.heldSword(carrier) == player) {
                sampleHeld(player, carrier, partial);
                continue;
            }
            Trail trail = TRAILS.get(player.getId());
            ClientCombat.AttackView view = SwordFormService.isSword(player) ? ClientCombat.view(player, partial) : null;
            boolean show = view != null && inTrailWindow(view.def(), view.t());
            if (trail != null && (!show || trail.def != view.def() || view.t() < trail.lastT)) {
                release(player.getId());
                trail = null;
            }
            if (!show) continue;
            Vec3 pos = player.getPosition(partial);
            if (trail == null) {
                trail = create(player, view.def(), view.t(), pos);
                TRAILS.put(player.getId(), trail);
            }
            float t = view.t();
            float span = t - trail.lastT;
            int steps = Math.max(1, (int) Math.ceil(span / STEP));
            float clock = trail.fx.time(partial);
            float edge = Math.copySign(BladePose.edgeWidth(SwordFormService.form(player).stage()), BladePose.leadingEdge(view.def()));
            boolean thrust = IEAttacks.THRUST.equals(view.id()) || IEAttacks.LUNGE.equals(view.id());
            for (int k = 1; k <= steps; k++) {
                float f = (float) k / steps;
                float tt = trail.lastT + span * f;
                Vec3 pp = trail.lastPos.lerp(pos, f);
                BladePose pose = BladePose.of(view.def(), tt, view.yaw(), view.pitch());
                float glow = view.def().inHitWindow((int) Math.ceil(tt)) ? 1f : 0.55f;
                Vec3 inner = thrust ? pose.point(pp, -2.2f, OUTER_Z - 1f) : pose.point(pp, edge, INNER_Z);
                Vec3 outer = thrust ? pose.point(pp, 2.2f, OUTER_Z - 1f) : pose.point(pp, BladePose.FX_TIP_Z);
                trail.ribbon.push(inner, outer, clock - (1f - f) * span, glow);
            }
            trail.lastT = t;
            trail.lastPos = pos;
        }
        Iterator<Map.Entry<Integer, Trail>> it = TRAILS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Trail> e = it.next();
            if (mc.level.getEntity(e.getKey()) == null) {
                e.getValue().ribbon.detach();
                e.getValue().fx.stop();
                it.remove();
            }
        }
    }

    private static void sampleHeld(Player sword, AbstractClientPlayer carrier, float partial) {
        float age = ResonanceClient.heldSwingAge(carrier, partial);
        Trail trail = TRAILS.get(sword.getId());
        if (trail != null && (trail.def != null || age < trail.lastT || age > 10)) {
            release(sword.getId());
            trail = null;
        }
        if (age < 4f || age > 10f) return;
        BladeFrames.Frame frame = BladeFrames.get(sword, partial);
        if (trail == null) {
            trail = create(sword, null, age, frame.centre());
            TRAILS.put(sword.getId(), trail);
        }
        var swing = ResonanceClient.heldSwing(carrier);
        int side = swing == null ? 1
                : swing.motion().leadingEdge(carrier.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT);
        float edge = side * BladePose.edgeWidth(SwordFormService.form(sword).stage());
        Vec3 inner = side == 0 ? frame.point(-1.6f, BladePose.FX_TIP_Z) : frame.point(edge, BladePose.EDGE_MID_Z);
        Vec3 outer = frame.point(side == 0 ? 1.6f : 0f, BladePose.FX_TIP_Z);
        trail.ribbon.push(inner, outer, trail.fx.time(partial), age >= 6f ? 1f : 0.53f);
        trail.lastT = age;
    }

    static boolean inTrailWindow(AttackDefinition def, float t) {
        AttackDefinition.Phases ph = def.phases();
        float start = ph.anticipation() + ph.windup() - 0.5f;
        float end = ph.hitEnd() + ph.followThrough() * 0.5f;
        return t >= start && t <= end;
    }

    private static Trail create(Player player, AttackDefinition def, float t, Vec3 pos) {
        if (com.intelligentevolution.client.ability.AbilityClient.flameActive(player)) return createBurning(player, def, t, pos);
        VfxEffect fx = new VfxEffect(ID, 200, player.getId() * 31 + (int) player.level().getGameTime()).cull(3);
        fx.owner = player.getId();
        fx.following(partial -> player.getPosition(partial));
        // Swept blade plane (reads when seen from the side) + camera-facing strokes along the outer edge (read from
        // any angle, including the chase camera looking along a horizontal swing).
        RibbonEmitter ribbon = new RibbonEmitter(6f)
                .layer(new RibbonEmitter.Layer(VfxMaterial.WIND_BODY, 0f, 1f,
                        Curve.of(Curve.COLOR, VfxLibrary.rgba(BODY, 0.55f)).key(1f, VfxLibrary.rgba(BODY, 0f)),
                        Curve.f(1f).key(1f, 0.7f), 0.3f))
                .layer(new RibbonEmitter.Layer(VfxMaterial.WIND_BODY, 0.75f, 0.95f,
                        Curve.of(Curve.COLOR, VfxLibrary.rgba(BODY, 0.6f)).key(1f, VfxLibrary.rgba(BODY, 0f)),
                        Curve.f(1f).key(1f, 0.5f), 0.4f, 0.5f))
                .layer(new RibbonEmitter.Layer(VfxMaterial.ENERGY_CORE, 0.85f, 0.95f,
                        Curve.of(Curve.COLOR, VfxLibrary.rgba(CORE, 1f)).key(0.6f, VfxLibrary.rgba(CORE, 0.6f)).key(1f, VfxLibrary.rgba(CORE, 0f)),
                        Curve.f(1f).key(1f, 0.35f), 1.8f, 0.16f))
                .layer(new RibbonEmitter.Layer(VfxMaterial.DISTORTION, 0.6f, 0.95f,
                        Curve.of(Curve.COLOR, new Vector4f(1, 1, 1, 1)).key(1f, new Vector4f(1, 1, 1, 0)),
                        Curve.f(1f), 0.4f * VfxLibrary.distortion(), 0.6f));
        fx.add(ribbon);
        VfxManager.play(fx);
        started++;
        return new Trail(fx, ribbon, def, t, pos);
    }

    /**
     * Flame Blade swing: the trail burns for a second (the server's burning trail lasts as long): flame band along the
     * swept edge, a hot core stroke and heat distortion.
     */
    private static Trail createBurning(Player player, AttackDefinition def, float t, Vec3 pos) {
        int fire = 0xFF7A1F, hot = 0xFFE2A0;
        VfxEffect fx = new VfxEffect(ID, 200, player.getId() * 31 + (int) player.level().getGameTime()).cull(3);
        fx.owner = player.getId();
        fx.following(partial -> player.getPosition(partial));
        RibbonEmitter ribbon = new RibbonEmitter(20f)
                .layer(new RibbonEmitter.Layer(VfxMaterial.FLAME, 0.2f, 1f,
                        Curve.of(Curve.COLOR, VfxLibrary.rgba(fire, 1f)).key(0.5f, VfxLibrary.rgba(fire, 0.8f)).key(1f, VfxLibrary.rgba(fire, 0f)),
                        Curve.f(1f).key(1f, 0.6f), 1.3f))
                .layer(new RibbonEmitter.Layer(VfxMaterial.ENERGY_CORE, 0.85f, 0.95f,
                        Curve.of(Curve.COLOR, VfxLibrary.rgba(hot, 1f)).key(0.3f, VfxLibrary.rgba(fire, 0.7f)).key(1f, VfxLibrary.rgba(fire, 0f)),
                        Curve.f(1f).key(1f, 0.35f), 1.8f, 0.14f))
                .layer(new RibbonEmitter.Layer(VfxMaterial.DISTORTION, 0.3f, 1f,
                        Curve.of(Curve.COLOR, new Vector4f(1, 1, 1, 1)).key(1f, new Vector4f(1, 1, 1, 0)),
                        Curve.f(1f), 0.5f * VfxLibrary.distortion(), 0.6f));
        fx.add(ribbon);
        VfxManager.play(fx);
        started++;
        return new Trail(fx, ribbon, def, t, pos);
    }

    private static void release(int entityId) {
        Trail trail = TRAILS.remove(entityId);
        if (trail != null) {
            trail.ribbon.detach();
            trail.fx.stop();
        }
    }

    public static int active() {
        return TRAILS.size();
    }

    static void clear() {
        TRAILS.clear();
    }

    private SwordTrails() {}
}
