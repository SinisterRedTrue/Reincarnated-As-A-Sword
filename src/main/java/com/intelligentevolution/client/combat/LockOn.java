package com.intelligentevolution.client.combat;

import com.intelligentevolution.sword.SwordFormService;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Lock-on (default key R): picks the living entity closest to the crosshair within range, softly turns the view to
 * keep it framed, and makes attacks aim at it. Breaks on death, distance or lost sight.
 */
public final class LockOn {
    public static final KeyMapping KEY = new KeyMapping("key.intelligent_evolution.lock_on", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, InputConstants.KEY_R, "key.categories.intelligent_evolution");

    private static final double PICK_RANGE = 20, KEEP_RANGE = 28;
    private static final double PICK_CONE_DEG = 35;
    private static final int LOST_SIGHT_TICKS = 40;
    /** How fast the view turns toward the target (per second). */
    private static final float TURN_RATE = 7f;

    private static @Nullable LivingEntity target;
    private static int lostSight;
    private static long lastFrameNanos;

    public static void registerModEvents(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent e) -> e.register(KEY));
    }

    public static void registerGameEvents(IEventBus gameBus) {
        gameBus.addListener(LockOn::onClientTick);
        gameBus.addListener(LockOn::onFrame);
        gameBus.addListener(LockOn::onRenderLevel);
    }

    public static @Nullable LivingEntity target() {
        return target;
    }

    public static void toggle() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (target != null || player == null) {
            target = null;
            return;
        }
        target = pick(player);
        lostSight = 0;
    }

    private static @Nullable LivingEntity pick(LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(PICK_RANGE),
                e -> e != player && e.isAlive() && !e.isSpectator() && !e.isInvisible() && !(e instanceof ArmorStand))) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist > PICK_RANGE || dist < 1.0e-3) continue;
            double angle = Math.toDegrees(Math.acos(Mth.clamp(to.normalize().dot(look), -1, 1)));
            if (angle > PICK_CONE_DEG || !player.hasLineOfSight(e)) continue;
            double score = angle + dist * 1.5;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        boolean sword = player != null && SwordFormService.isSword(player);
        while (KEY.consumeClick()) if (sword) toggle();
        if (target == null) return;
        if (!sword || !target.isAlive() || target.isRemoved() || target.level() != player.level()
                || target.distanceTo(player) > KEEP_RANGE) {
            target = null;
            return;
        }
        lostSight = player.hasLineOfSight(target) ? 0 : lostSight + 1;
        if (lostSight > LOST_SIGHT_TICKS) target = null;
    }

    /** Soft camera follow, per frame. Uses Entity.turn like the mouse does, so interpolation stays smooth. */
    private static void onFrame(RenderFrameEvent.Pre event) {
        long now = Util.getNanos();
        float dt = Math.min((now - lastFrameNanos) / 1.0e9f, 0.1f);
        lastFrameNanos = now;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (target == null || player == null || mc.screen != null || mc.isPaused()) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 aimPoint = target.getPosition(partial).add(0, target.getBbHeight() * 0.6, 0);
        Vec3 d = aimPoint.subtract(player.getEyePosition(partial));
        double horizontal = Math.sqrt(d.x * d.x + d.z * d.z);
        float wantYaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float wantPitch = (float) -(Mth.atan2(d.y, horizontal) * Mth.RAD_TO_DEG);
        float k = 1f - (float) Math.exp(-TURN_RATE * dt);
        float dyaw = Mth.wrapDegrees(wantYaw - player.getYRot()) * k;
        float dpitch = (wantPitch - player.getXRot()) * k;
        player.turn(dyaw / 0.15, dpitch / 0.15);
    }

    /** Where attacks aim: at the locked target if any, else along the look. */
    public static float[] aim(LocalPlayer player) {
        if (target != null) return ClientCombat.aimAt(player, target.getBoundingBox().getCenter());
        return new float[]{player.getYRot(), player.getXRot()};
    }

    /** A slowly turning gold diamond around the target, facing the camera. */
    private static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || target == null) return;
        Minecraft mc = Minecraft.getInstance();
        Camera camera = event.getCamera();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 c = target.getPosition(partial).add(0, target.getBbHeight() * 0.6, 0).subtract(camera.getPosition());
        float size = Math.max(0.45f, target.getBbWidth() * 0.9f);
        Vector3f left = new Vector3f(camera.getLeftVector()), up = new Vector3f(camera.getUpVector());
        float spin = (mc.level.getGameTime() + partial) * 0.06f;
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        Matrix4f m = pose.last().pose();
        Vec3[] pts = new Vec3[4];
        for (int i = 0; i < 4; i++) {
            float a = spin + i * Mth.HALF_PI;
            float x = Mth.cos(a) * size, y = Mth.sin(a) * size;
            pts[i] = new Vec3(c.x + left.x * x + up.x * y, c.y + left.y * x + up.y * y, c.z + left.z * x + up.z * y);
        }
        for (int i = 0; i < 4; i++) line(lines, pose, pts[i], pts[(i + 1) % 4], 0.95f, 0.78f, 0.35f, 1f);
        buffers.endBatch(RenderType.lines());
    }

    static void line(VertexConsumer lines, PoseStack pose, Vec3 a, Vec3 b, float r, float g, float bl, float alpha) {
        Vec3 n = b.subtract(a).normalize();
        PoseStack.Pose p = pose.last();
        lines.addVertex(p, (float) a.x, (float) a.y, (float) a.z).setColor(r, g, bl, alpha).setNormal(p, (float) n.x, (float) n.y, (float) n.z);
        lines.addVertex(p, (float) b.x, (float) b.y, (float) b.z).setColor(r, g, bl, alpha).setNormal(p, (float) n.x, (float) n.y, (float) n.z);
    }

    private LockOn() {}
}
