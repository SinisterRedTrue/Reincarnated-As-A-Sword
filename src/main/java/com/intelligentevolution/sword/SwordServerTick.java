package com.intelligentevolution.sword;

import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.intelligentevolution.sword.resources.SwordResources;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Fixed order for the per-player server systems that depend on each other: speed check, attacks, then resources. */
public final class SwordServerTick {
    public static void register(IEventBus bus) {
        bus.addListener(SwordServerTick::onPlayerTick);
    }

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        com.intelligentevolution.resonance.ResonanceService.tick(player);
        FlightGuard.check(player);
        SwordCombat.tick(player);
        com.intelligentevolution.skill.AbilityService.tick(player);
        SwordResources.tick(player);
    }

    private SwordServerTick() {}
}
