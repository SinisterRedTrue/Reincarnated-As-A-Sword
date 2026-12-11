package com.intelligentevolution.sword;

import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.crystal.CrystalService;
import com.intelligentevolution.skill.AbilityService;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Anything position-bound a sword is doing stops when the player is moved by something other than flight: a
 * teleport (commands, ender pearl, chorus fruit, other mods that fire the event), a dimension change or logout.
 * Otherwise a dash or swing would sweep from the old position to the new one, a burning trail would keep burning
 * at the old coordinates in the new dimension, and an absorption would hang.
 * <p>
 * Death and revert need nothing here: the per-tick code already stops when the player is dead or not a sword.
 */
public final class SwordInterrupts {
    public static void register(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, SwordInterrupts::onTeleport);
        bus.addListener(SwordInterrupts::onChangedDimension);
        bus.addListener(SwordInterrupts::onLogout);
    }

    /** Stops attacks, ability casts, the burning trail and crystal absorption for {@code player}. */
    public static void interrupt(ServerPlayer player) {
        SwordCombat.interrupt(player);
        AbilityService.interrupt(player);
        CrystalService.interrupt(player);
    }

    private static void onTeleport(EntityTeleportEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof ServerPlayer player) interrupt(player);
    }

    private static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) interrupt(player);
    }

    private static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) interrupt(player);
    }

    private SwordInterrupts() {}
}
