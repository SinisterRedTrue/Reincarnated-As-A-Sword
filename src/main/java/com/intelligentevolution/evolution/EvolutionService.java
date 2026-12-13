package com.intelligentevolution.evolution;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.network.NotifyPayload;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.skill.AbilityService;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordForm;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.vfx.VfxEvents;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Server side of evolution and the skill tree. Every client request ends here and is re-validated against
 * {@link IEEvolution}'s rules; nothing the client sends is trusted beyond "which node" and "please evolve".
 */
public final class EvolutionService {
    /** Evolution burst colour per stage reached (index = stage). */
    private static final int[] STAGE_COLOR = {0, 0x9FD8FF, 0x6FE3FF, 0xC9A6FF};

    public static void registerGameEvents(IEventBus gameBus) {
        gameBus.addListener(EvolutionService::onLogin);
    }

    /** The public form's stage is a mirror of the private one; repair it if an older save or a command split them. */
    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.hasData(IEAttachments.SWORD_DATA)) {
            mirrorStage(player);
        }
    }

    public static void mirrorStage(ServerPlayer player) {
        int stage = SwordFormService.data(player).stage();
        SwordForm form = SwordFormService.form(player);
        if (form.stage() != stage) player.setData(IEAttachments.SWORD_FORM, form.withStage(stage));
    }

    /** Evolves the sword one stage if every condition is met. Returns true on success. */
    public static boolean evolve(ServerPlayer player) {
        return evolve(player, false);
    }

    /** {@code force} (dev command only) skips the conditions but still needs a next stage to exist. */
    public static boolean evolve(ServerPlayer player, boolean force) {
        SwordData data = SwordFormService.data(player);
        var access = player.registryAccess();
        EvolutionStageDefinition next = IEEvolution.next(access, data);
        if (next == null || (!force && !IEEvolution.canEvolve(access, data))) return false;

        data.setStage(next.stage());
        IEEvolution.applyStats(data, next.statBonus());
        data.setGrowthPoints(data.growthPoints() + next.points());
        data.refill();
        SwordFormService.syncData(player);
        mirrorStage(player);

        Component name = Component.translatable("stage.intelligent_evolution." + next.stage());
        NotifyPayload.send(player, Component.translatable("notify.intelligent_evolution.evolved", name));
        if (next.points() > 0) {
            NotifyPayload.send(player, Component.translatable("notify.intelligent_evolution.points_gained", next.points()));
        }
        if (player.level() instanceof ServerLevel level) {
            Vec3 core = AbilityService.swordCentre(player);
            int color = STAGE_COLOR[Math.min(next.stage(), STAGE_COLOR.length - 1)];
            VfxEvents.broadcast(level, VfxIds.EVOLUTION, core, new Vec3(0, 1, 0), 1f, color, player, next.stage(), 0f, 0f);
            com.intelligentevolution.combat.SwordCombat.confirmCue(player, player, core, new Vec3(0, 1, 0),
                    com.intelligentevolution.network.HitConfirmedPayload.EVOLUTION);
            level.playSound(null, core.x, core.y, core.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1f, 1.3f);
            level.playSound(null, core.x, core.y, core.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1f, 0.7f);
            level.playSound(null, core.x, core.y, core.z, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 0.8f);
        }
        IntelligentEvolution.LOGGER.info("{} evolved to stage {}", player.getGameProfile().getName(), next.stage());
        return true;
    }

    /** Buys passive node {@code id} with growth points if every condition is met. Returns true on success. */
    public static boolean unlock(ServerPlayer player, ResourceLocation id) {
        SwordData data = SwordFormService.data(player);
        Registry<SkillTreeNode> tree = IEEvolution.tree(player.registryAccess()).orElse(null);
        if (tree == null || !IEEvolution.unlockProblems(tree, id, data).isEmpty()) return false;
        SkillTreeNode node = tree.get(id);
        if (node == null || !data.trySpendPoints(node.cost())) return false;
        data.addNode(id);
        data.markSeen(List.of(id)); // the player just chose it; no "new" ring
        IEEvolution.applyStats(data, node.stats());
        SwordFormService.syncData(player);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 0.8f, 1.4f);
        return true;
    }

    /** Marks every currently active node as seen (the screen was closed), clearing their "new" rings. */
    public static void markSeen(ServerPlayer player) {
        SwordData data = SwordFormService.data(player);
        Registry<SkillTreeNode> tree = IEEvolution.tree(player.registryAccess()).orElse(null);
        if (tree == null) return;
        List<ResourceLocation> fresh = new ArrayList<>();
        for (ResourceLocation id : tree.keySet()) {
            if (!data.hasSeen(id) && IEEvolution.isActive(tree, id, data)) fresh.add(id);
        }
        if (fresh.isEmpty()) return;
        data.markSeen(fresh);
        SwordFormService.syncData(player);
    }

    private EvolutionService() {}
}
