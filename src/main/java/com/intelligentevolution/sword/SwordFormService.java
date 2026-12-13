package com.intelligentevolution.sword;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.network.NotifyPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * The single entry point for changing a player's sword state on the server.
 * Gameplay effects of the form (rendering, hitbox, flight, input rules) are added in Phase 2 and hook in here.
 * <p>
 * Sync rules: {@code setData} syncs automatically. {@link SwordData} is mutable, so after changing it in place call
 * {@link #syncData(ServerPlayer)}.
 */
public final class SwordFormService {

    public static SwordForm form(Player player) {
        return player.getData(IEAttachments.SWORD_FORM);
    }

    public static SwordData data(Player player) {
        return player.getData(IEAttachments.SWORD_DATA);
    }

    /**
     * Cheap check safe for hot paths (ticks, render, size events). Does not create the attachment, so it never
     * triggers a sync packet for players who were never reincarnated.
     */
    public static boolean isSword(Player player) {
        return player.hasData(IEAttachments.SWORD_FORM) && player.getData(IEAttachments.SWORD_FORM).active();
    }

    /** Turns the player into a sword. Returns false if they already are one. */
    public static boolean reincarnate(ServerPlayer player) {
        SwordForm form = form(player);
        if (form.active()) return false;
        com.intelligentevolution.resonance.ResonanceService.clearSession(player);
        data(player).refill();
        syncData(player);
        player.setData(IEAttachments.SWORD_FORM, form.withActive(true));
        NotifyPayload.send(player, Component.translatable("notify.intelligent_evolution.reincarnated"));
        IntelligentEvolution.LOGGER.info("{} reincarnated as a sword", player.getGameProfile().getName());
        return true;
    }

    /** Returns the player to human form, keeping all sword progression. Returns false if they were not a sword. */
    public static boolean revert(ServerPlayer player) {
        SwordForm form = form(player);
        if (!form.active()) return false;
        com.intelligentevolution.resonance.ResonanceService.clearSession(player);
        player.setData(IEAttachments.SWORD_FORM, form.withActive(false));
        IntelligentEvolution.LOGGER.info("{} reverted to human form", player.getGameProfile().getName());
        return true;
    }

    /** Wipes all sword progression and form state back to a fresh human. */
    public static void reset(ServerPlayer player) {
        com.intelligentevolution.resonance.ResonanceService.clearSession(player);
        player.setData(IEAttachments.SWORD_DATA, new SwordData());
        player.setData(IEAttachments.SWORD_FORM, SwordForm.HUMAN);
    }

    /** Pushes the owner-only progression after in-place changes. */
    public static void syncData(ServerPlayer player) {
        com.intelligentevolution.network.IENet.recordSync(player, "sword_data", SwordData.STREAM_CODEC, data(player));
        player.syncData(IEAttachments.SWORD_DATA);
    }

    private SwordFormService() {}
}
