package com.intelligentevolution.client.combat;

import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.OrientedBox;
import com.intelligentevolution.sword.SwordFormService;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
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
            ClientCombat.AttackView view = ClientCombat.view(player, partial);
            if (view == null) continue;
            OrientedBox box = BladePose.of(view.def(), view.t(), view.yaw(), view.pitch()).hitbox(player.getPosition(partial));
            boolean live = view.def().inHitWindow((int) Math.ceil(view.t()));
            float r = live ? 1f : 0.7f, g = live ? 0.2f : 0.7f, b = live ? 0.2f : 0.7f;
            Vec3[] c = box.corners();
            for (int i = 0; i < 8; i++) c[i] = c[i].subtract(cam);
            // corner index bits: x=4, y=2, z=1
            int[][] edges = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
            for (int[] e : edges) LockOn.line(lines, pose, c[e[0]], c[e[1]], r, g, b, 1f);
        }
        buffers.endBatch(RenderType.lines());
    }

    private CombatDebugRenderer() {}
}
