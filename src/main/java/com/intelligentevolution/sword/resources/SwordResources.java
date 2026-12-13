package com.intelligentevolution.sword.resources;

import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.config.IEConfig;
import com.intelligentevolution.network.SwordResourcesPayload;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.intelligentevolution.sword.flight.FlightModel;
import net.minecraft.server.level.ServerPlayer;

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
        boolean exhausted;
        boolean sentExhausted;
        boolean sentUnlimited;
    }

    /** One server tick. Runs after {@link FlightGuard#check}, which measures the speed used here. */
    public static void tick(ServerPlayer player) {
        State state = player.getData(IEAttachments.SWORD_RESOURCES);
        if (!SwordFormService.isSword(player)) {
            state.exhausted = false;
            return;
        }
        SwordData data = SwordFormService.data(player);
        FlightGuard.State guard = player.getData(IEAttachments.FLIGHT_GUARD);

        double speed = guard.smoothedSpeed();
        double cruise = IEConfig.CRUISE_SPEED.get() * com.intelligentevolution.resonance.ResonanceService.movement(player);
        boolean dashing = SwordCombat.isDashing(player);
        boolean held = player.getVehicle() instanceof ServerPlayer carrier
                && com.intelligentevolution.resonance.ResonanceService.heldSword(carrier) == player;
        boolean resting = held || speed < ResourceRules.HOVER_SPEED && FlightModel.hasSupport(player);
        boolean bypass = bypassFlightLimit(player);
        state.boosting = !state.exhausted && !dashing && speed > cruise * ResourceRules.BOOST_DETECT_FACTOR;
        float regen = (float) com.intelligentevolution.resonance.ResonanceService.regen(player);
        float rate = resting ? data.stats().telekinesisRegenPerSecond() * regen : 0f;
        if (!resting && !dashing && !bypass) rate = -ResourceRules.drain(speed, guard.smoothedClimb(), state.boosting);
        ResourceRules.tick(data, rate, player.level().getGameTime() < state.manaPausedUntil, regen);
        if (state.infinite) data.refill();
        if (bypass || resting && data.telekinesis() >= Math.min(ResourceRules.BOOST_MIN_TO_START, data.stats().maxTelekinesis())) {
            state.exhausted = false;
        } else if (data.telekinesis() <= 0f && !state.exhausted) {
            state.exhausted = true;
            guard.startBoostGrace();
        }

        state.ticksSinceSend++;
        boolean changed = data.mana() != state.sentMana || data.telekinesis() != state.sentTelekinesis
                || state.exhausted != state.sentExhausted || bypass != state.sentUnlimited;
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
        if (on) player.getData(IEAttachments.SWORD_RESOURCES).exhausted = false;
        sendNow(player);
    }

    public static boolean isBoosting(ServerPlayer player) {
        return player.getData(IEAttachments.SWORD_RESOURCES).boosting;
    }

    public static boolean bypassFlightLimit(ServerPlayer player) {
        return player.gameMode.isCreative() || player.isSpectator() || player.getData(IEAttachments.SWORD_RESOURCES).infinite;
    }

    public static boolean exhausted(ServerPlayer player) {
        return !bypassFlightLimit(player) && player.getData(IEAttachments.SWORD_RESOURCES).exhausted;
    }

    private static void send(ServerPlayer player, SwordData data, State state) {
        state.ticksSinceSend = 0;
        state.sentMana = data.mana();
        state.sentTelekinesis = data.telekinesis();
        state.sentExhausted = exhausted(player);
        state.sentUnlimited = bypassFlightLimit(player);
        com.intelligentevolution.network.IENet.send(player,
                new SwordResourcesPayload(data.mana(), data.telekinesis(), state.sentExhausted, state.sentUnlimited));
    }

    private SwordResources() {}
}
