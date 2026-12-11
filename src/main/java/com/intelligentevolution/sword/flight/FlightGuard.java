package com.intelligentevolution.sword.flight;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.config.IEConfig;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Server check that sword-form players do not fly faster than the config allows. Movement is client-driven
 * (like vanilla flight), so the server measures distance per tick against a {@link SpeedBudget} and sends the
 * player back to their last accepted position if it runs dry.
 * <p>
 * Vanilla's own "moved too quickly" check (10 blocks per packet) still applies on top of this.
 */
public final class FlightGuard {
    /**
     * A single-tick jump larger than this is treated as a server-side teleport by some other mod rather than flight,
     * and only re-baselines. Clients cannot produce it through flight: vanilla rejects more than 10 blocks per packet.
     */
    static final double TELEPORT_DISTANCE = 32.0;

    /** Ticks of boost allowance kept after telekinesis runs out, covering the client's round trip. */
    public static final int BOOST_GRACE_TICKS = 30;
    /** Ticks a dash's speed stays allowed after its scheduled end: the client starts it one round trip late. */
    public static final int DASH_SLACK_TICKS = 20;
    /** Smoothing of the measured speed (per tick); evens out packets bunching up. */
    private static final double SPEED_SMOOTHING = 0.35;

    /** Runtime per-player state (unsaved attachment, see {@link IEAttachments#FLIGHT_GUARD}). */
    public static final class State {
        @Nullable Vec3 lastAccepted;
        final SpeedBudget budget = new SpeedBudget();
        int corrections;
        double smoothedSpeed;
        int boostGrace;
        double dashAllowance;
        int dashTicks;

        void rebaseline() {
            lastAccepted = null;
            budget.reset();
            smoothedSpeed = 0;
        }

        /** Speed in blocks per tick, smoothed over a few ticks. */
        public double smoothedSpeed() {
            return smoothedSpeed;
        }

        public void startBoostGrace() {
            boostGrace = BOOST_GRACE_TICKS;
        }

        /** A dash attack (lunge, Thunder Acceleration) may move at {@code speed} blocks/tick for {@code ticks} ticks. */
        public void allowDash(double speed, int ticks) {
            dashAllowance = speed;
            dashTicks = ticks;
        }

        public boolean dashing() {
            return dashTicks > 0;
        }
    }

    /** The per-tick {@link #check} is driven by {@code SwordServerTick}; this registers the teleport hooks. */
    public static void register(IEventBus bus) {
        bus.addListener(FlightGuard::onTeleport);
        bus.addListener(FlightGuard::onChangedDimension);
    }

    /**
     * Max blocks per tick the server accepts right now, times the latency tolerance: boost speed while the player
     * has telekinesis (or just ran out, see {@link #BOOST_GRACE_TICKS}), otherwise cruise speed.
     */
    public static double allowedPerTick(ServerPlayer player, State state) {
        boolean mayBoost = SwordFormService.data(player).telekinesis() > 0f || state.boostGrace > 0;
        double cap = mayBoost ? IEConfig.BOOST_SPEED.get() : IEConfig.CRUISE_SPEED.get();
        if (state.dashTicks > 0) cap = Math.max(cap, state.dashAllowance);
        return cap * IEConfig.SPEED_TOLERANCE.get();
    }

    /** One tick of the check. Called every server tick; public so GameTests can drive it. */
    public static void check(ServerPlayer player) {
        State state = player.getData(IEAttachments.FLIGHT_GUARD);
        if (!SwordFormService.isSword(player) || player.isSpectator() || player.isPassenger() || player.isChangingDimension()) {
            state.rebaseline();
            return;
        }
        Vec3 pos = player.position();
        if (state.lastAccepted == null) {
            state.lastAccepted = pos;
            return;
        }
        double moved = pos.distanceTo(state.lastAccepted);
        if (moved > TELEPORT_DISTANCE) {
            state.rebaseline();
            state.lastAccepted = pos;
            return;
        }
        state.smoothedSpeed += (moved - state.smoothedSpeed) * SPEED_SMOOTHING;
        if (state.boostGrace > 0) state.boostGrace--;
        if (state.dashTicks > 0) state.dashTicks--;
        if (state.budget.consume(moved, allowedPerTick(player, state))) {
            state.lastAccepted = pos;
            return;
        }
        state.corrections++;
        Vec3 back = state.lastAccepted;
        IntelligentEvolution.LOGGER.warn("{} flew too fast as a sword ({} blocks in one tick); moved back",
                player.getGameProfile().getName(), String.format("%.2f", moved));
        player.connection.teleport(back.x, back.y, back.z, player.getYRot(), player.getXRot());
        state.budget.reset();
    }

    public static int corrections(ServerPlayer player) {
        return player.getData(IEAttachments.FLIGHT_GUARD).corrections;
    }

    /** For code that moves a sword player on purpose without firing a teleport event. */
    public static void allowTeleport(ServerPlayer player) {
        player.getData(IEAttachments.FLIGHT_GUARD).rebaseline();
    }

    private static void onTeleport(EntityTeleportEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) allowTeleport(player);
    }

    private static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) allowTeleport(player);
    }

    private FlightGuard() {}
}
