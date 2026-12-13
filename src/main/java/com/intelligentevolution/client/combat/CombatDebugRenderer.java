package com.intelligentevolution.client.combat;

import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.OrientedBox;
import com.intelligentevolution.client.ResonanceClient;
import com.intelligentevolution.client.render.BladeFrames;
import com.intelligentevolution.client.render.HeldSwordLayer;
import com.intelligentevolution.resonance.HeldBladeMotion;
import com.intelligentevolution.sword.SwordFormService;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * {@code /ie debug hitboxes on}: draws the blade hitbox of every attacking sword, computed with the same code the
 * server uses. Grey outside the hit window, red inside it.
 */
public final class CombatDebugRenderer {
    public static boolean enabled;
    private static final int[][] EDGES = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}};

    public static void registerGameEvents(IEventBus gameBus) {
        gameBus.addListener(CombatDebugRenderer::onRenderLevel);
    }

    private static void onRenderLevel(RenderLevelStageEvent event) {
        if (!enabled || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        PoseStack pose = event.getPoseStack();
        for (Player player : mc.level.players()) {
            if (!SwordFormService.isSword(player)) continue;
            if (player.getVehicle() instanceof AbstractClientPlayer carrier && HeldSwordLayer.heldSword(carrier) == player) {
                var swing = ResonanceClient.heldSwing(carrier);
                if (swing == null) continue;
                float age = swing.age(carrier, partial);
                if (HeldBladeMotion.contactBlend(age) <= 0f) continue;
                boolean left = carrier.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
                Vec3 feet = carrier.getPosition(partial);
                BladePose blade = swing.pose(carrier, partial);
                Vec3 velocity = swing.motion().tipVelocity(feet, swing.eyeHeight(), swing.yaw(), swing.pitch(), left, age);
                draw(lines, pose, cam, blade.hitbox(Vec3.ZERO), BladeFrames.get(player, partial), velocity,
                        SwordFormService.form(player).stage(), swing.motion().leadingEdge(left), HeldBladeMotion.contactBlend(age) == 1f);
                continue;
            }
            ClientCombat.AttackView view = ClientCombat.view(player, partial);
            if (view == null) continue;
            Vec3 feet = player.getPosition(partial);
            BladePose blade = BladePose.of(view.def(), view.t(), view.yaw(), view.pitch());
            Vec3 velocity = BladePose.tipVelocity(view.def(), view.t(), view.yaw(), view.pitch());
            draw(lines, pose, cam, blade.hitbox(feet), new BladeFrames.Frame(feet.add(blade.offset()), blade.orientation()), velocity,
                    SwordFormService.form(player).stage(), (int) Math.signum(BladePose.leadingEdge(view.def())),
                    view.def().inHitWindow((int) Math.ceil(view.t())));
        }
        buffers.endBatch(RenderType.lines());
    }

    private static void draw(VertexConsumer lines, PoseStack pose, Vec3 cam, OrientedBox box, BladeFrames.Frame frame,
                             Vec3 velocity, int stage, int edge, boolean live) {
        Vec3[] corners = box.corners();
        for (int i = 0; i < 8; i++) corners[i] = corners[i].subtract(cam);
        float gb = live ? 0.2f : 0.7f;
        for (int[] span : EDGES) LockOn.line(lines, pose, corners[span[0]], corners[span[1]], 1f, gb, gb, 0.82f);
        Vec3 centre = frame.centre().subtract(cam);
        Vec3 tip = frame.point(0, BladePose.FX_TIP_Z).subtract(cam);
        float width = BladePose.edgeWidth(stage);
        Vec3 left = frame.point(width, BladePose.EDGE_MID_Z).subtract(cam);
        Vec3 right = frame.point(-width, BladePose.EDGE_MID_Z).subtract(cam);
        LockOn.line(lines, pose, centre, tip, 0.2f, 0.62f, 1f, 1f);
        LockOn.line(lines, pose, left, tip, 0.18f, 1f, 0.74f, edge >= 0 ? 1f : 0.48f);
        LockOn.line(lines, pose, right, tip, 0.98f, 0.35f, 0.75f, edge <= 0 ? 1f : 0.48f);
        var normal = frame.rotation().transform(new org.joml.Vector3f(0, 0.34f, 0));
        LockOn.line(lines, pose, centre, centre.add(normal.x, normal.y, normal.z), 0.64f, 0.68f, 0.99f, 1f);
        if (velocity.lengthSqr() > 0.002) {
            Vec3 from = edge > 0 ? left : edge < 0 ? right : tip;
            LockOn.line(lines, pose, from, from.add(velocity.normalize().scale(0.55)), 1f, 0.88f, 0.23f, 1f);
        }
    }

    private CombatDebugRenderer() {}
}
