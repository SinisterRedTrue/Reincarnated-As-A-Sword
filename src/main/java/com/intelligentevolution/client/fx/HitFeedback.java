package com.intelligentevolution.client.fx;

import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.config.IEClientConfig;
import com.intelligentevolution.network.FxDebugPayload;
import com.intelligentevolution.network.HitConfirmedPayload;
import com.intelligentevolution.sword.SwordFormService;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Turns a confirmed hit into client feedback: hit-stop for attacker and target, a directional camera impulse when the
 * local player is involved (a weak one for major hits nearby), and an impact frame for major hits the local player is
 * part of or sees within 24 blocks.
 */
public final class HitFeedback {
    /** Camera impulse per tier (degrees) when the local player lands the hit. */
    private static final float[] CAMERA = {0f, 0.6f, 1.3f, 2.6f};
    /** FOV punch per tier (negative = zoom in). */
    private static final float[] FOV = {0f, 0f, -0.015f, -0.035f};
    public static final double IMPACT_VIEW_RANGE = 24.0, BYSTANDER_CAMERA_RANGE = 16.0;
    /** Mob shudder while frozen (blocks). */
    private static final float SHUDDER = 0.035f;

    private static final Map<Integer, Vec3> SHUDDER_DIR = new HashMap<>();
    private static final Set<Integer> PUSHED = new HashSet<>();

    /** Hits received since launch (capture checks). */
    public static int hitsReceived;

    public static void registerGameEvents(IEventBus gameBus) {
        HitStop.registerGameEvents(gameBus);
        CameraEffects.registerGameEvents(gameBus);
        ImpactFrame.registerGameEvents(gameBus);
        gameBus.addListener(EventPriority.LOWEST, HitFeedback::onRenderLivingPre);
        gameBus.addListener(EventPriority.LOWEST, HitFeedback::onRenderLivingPost);
    }

    public static void onHit(HitConfirmedPayload hit) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer local = mc.player;
        if (mc.level == null || local == null) return;
        hitsReceived++;
        int tier = Math.max(0, Math.min(hit.tier(), SwordCombat.TIER_MAJOR));

        HitStop.freeze(hit.attackerId(), tier);
        HitStop.freeze(hit.targetId(), tier);
        if (HitStop.ticksFor(tier) > 0f) SHUDDER_DIR.put(hit.targetId(), hit.dir());

        Camera camera = mc.gameRenderer.getMainCamera();
        boolean attacker = hit.attackerId() == local.getId(), target = hit.targetId() == local.getId();
        double distance = camera.getPosition().distanceTo(hit.pos());
        if (attacker) CameraEffects.directional(camera, hit.dir(), CAMERA[tier], FOV[tier]);
        else if (target) CameraEffects.directional(camera, hit.dir(), CAMERA[tier] * 0.8f, FOV[tier] * 0.5f);
        else if (tier >= SwordCombat.TIER_MAJOR && distance < BYSTANDER_CAMERA_RANGE) {
            CameraEffects.directional(camera, hit.dir(), CAMERA[tier] * 0.3f, 0f);
        }

        if (tier >= SwordCombat.TIER_MAJOR && IEClientConfig.IMPACT_FRAMES.get()
                && (attacker || target || (distance <= IMPACT_VIEW_RANGE && visible(mc, camera, hit.pos())))) {
            ImpactFrame.request(request(tier, hit.has(HitConfirmedPayload.CRIT) ? 1 : 0, hit.attackerId(), hit.targetId(),
                    hit.pos(), hit.dir()));
        }
    }

    /** {@code /ie impact} and {@code /ie camera}. */
    public static void onDebug(FxDebugPayload p) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer local = mc.player;
        if (local == null || mc.level == null) return;
        if (FxDebugPayload.IMPACT.equals(p.action())) {
            if (!IEClientConfig.IMPACT_FRAMES.get()) {
                local.displayClientMessage(Component.literal("Impact frames are off in the client config"), false);
                return;
            }
            LivingEntity target = mc.level.getEntitiesOfClass(LivingEntity.class, local.getBoundingBox().inflate(IMPACT_VIEW_RANGE),
                            e -> e != local && e.isAlive()).stream()
                    .min(Comparator.comparingDouble(e -> e.distanceToSqr(local))).orElse(null);
            Vec3 look = local.getLookAngle();
            Vec3 at = target != null ? target.getBoundingBox().getCenter() : local.getEyePosition().add(look.scale(3));
            Vec3 dir = new Vec3(look.x, 0, look.z).normalize();
            ImpactFrame.reset();
            ImpactFrame.request(request((int) p.b(), (int) p.a(), local.getId(), target == null ? -1 : target.getId(), at, dir));
        } else if (FxDebugPayload.CAMERA.equals(p.action())) {
            double r = Math.toRadians(p.b());
            float s = p.a();
            CameraEffects.impulse((float) Math.cos(r) * s, (float) -Math.sin(r) * s, (float) Math.cos(r) * s * 0.6f, 0f);
        }
    }

    private static ImpactArbiter.Request request(int tier, int variant, int attacker, int target, Vec3 pos, Vec3 dir) {
        return new ImpactArbiter.Request(tier, variant, attacker, target, pos.x, pos.y, pos.z, dir.x, dir.y, dir.z);
    }

    private static boolean visible(Minecraft mc, Camera camera, Vec3 pos) {
        Vec3 from = camera.getPosition();
        return mc.level.clip(new ClipContext(from, pos, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player))
                .getType() == HitResult.Type.MISS;
    }

    /** Frozen mobs shudder along the hit (their animation clocks are vanilla's and keep running). */
    private static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        LivingEntity e = event.getEntity();
        int id = e.getId();
        if (!HitStop.frozen(id)) {
            SHUDDER_DIR.remove(id);
            return;
        }
        if (e instanceof Player p && SwordFormService.isSword(p)) return; // swords freeze their own clock
        Vec3 dir = SHUDDER_DIR.getOrDefault(id, Vec3.ZERO);
        float sign = ((Util.getMillis() / 17) & 1) == 0 ? 1f : -1f;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(dir.x * SHUDDER * sign, 0, dir.z * SHUDDER * sign);
        PUSHED.add(id);
    }

    private static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        if (PUSHED.remove(event.getEntity().getId())) event.getPoseStack().popPose();
    }

    /** Clears all feedback state (world change, capture). */
    public static void clear() {
        HitStop.clear();
        CameraEffects.reset();
        ImpactFrame.reset();
        SHUDDER_DIR.clear();
    }

    private HitFeedback() {}
}
