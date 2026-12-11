package com.intelligentevolution.sword.resources;

import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.config.IEConfig;
import com.intelligentevolution.network.SwordResourcesPayload;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.flight.FlightGuard;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Server-side resource ticking and lightweight syncing. Mana and telekinesis change every tick, so instead of
 * re-sending the whole {@link SwordData} (it carries skills, cooldowns, absorbed counts...) the owner gets a tiny
 * {@link SwordResourcesPayload} at most every {@link #SEND_INTERVAL} ticks, and only when a value changed.
 */
public final class SwordResources {
    public static final int SEND_INTERVAL = 2;

    /** Runtime per-player state (unsaved attachment {@link IEAttachments#SWORD_RESOURCES}). */
    public static final class State {
        float sentMana = Float.NaN;
        float sentTelekinesis = Float.NaN;
        int ticksSinceSend;
        long manaPausedUntil;
        boolean boosting;
        boolean infinite;
    }

    /** One server tick. Runs after {@link FlightGuard#check}, which measures the speed used here. */
    public static void tick(ServerPlayer player) {
        if (!SwordFormService.isSword(player)) return;
        SwordData data = SwordFormService.data(player);
        State state = player.getData(IEAttachments.SWORD_RESOURCES);
        FlightGuard.State guard = player.getData(IEAttachments.FLIGHT_GUARD);

        double speed = guard.smoothedSpeed();
        // Anything clearly faster than cruise is boosting and pays for it. (Start/stop rules live on the client.)
        // A dash attack already paid for its movement up front.
        state.boosting = speed > IEConfig.CRUISE_SPEED.get() * ResourceRules.BOOST_DETECT_FACTOR && !SwordCombat.isDashing(player);
        float before = data.telekinesis();
        ResourceRules.tick(data, speed, state.boosting, player.level().getGameTime() < state.manaPausedUntil);
        if (state.infinite) data.refill(); // dev: /ie resource infinite true
        if (before > 0f && data.telekinesis() <= 0f) {
            guard.startBoostGrace(); // the client learns about the empty tank one round trip later
        }

        state.ticksSinceSend++;
        boolean changed = data.mana() != state.sentMana || data.telekinesis() != state.sentTelekinesis;
        if (changed && state.ticksSinceSend >= SEND_INTERVAL) send(player, data, state);
    }

    /** Sends the current values now (after commands or anything else that sets them directly). */
    public static void sendNow(ServerPlayer player) {
        send(player, SwordFormService.data(player), player.getData(IEAttachments.SWORD_RESOURCES));
    }

    /** Called when a skill is cast (Phase 9). */
    public static void pauseManaRegen(ServerPlayer player) {
        player.getData(IEAttachments.SWORD_RESOURCES).manaPausedUntil =
                player.level().getGameTime() + ResourceRules.MANA_PAUSE_AFTER_CAST;
    }

    /** Dev toggle: keep mana and telekinesis full. Runtime only (cleared on relog/respawn). */
    public static void setInfinite(ServerPlayer player, boolean on) {
        player.getData(IEAttachments.SWORD_RESOURCES).infinite = on;
    }

    public static boolean isBoosting(ServerPlayer player) {
        return player.getData(IEAttachments.SWORD_RESOURCES).boosting;
    }

    private static void send(ServerPlayer player, SwordData data, State state) {
        state.ticksSinceSend = 0;
        state.sentMana = data.mana();
        state.sentTelekinesis = data.telekinesis();
        if (player.connection != null && player.connection.hasChannel(SwordResourcesPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new SwordResourcesPayload(data.mana(), data.telekinesis()));
        }
    }

    private SwordResources() {}
}
