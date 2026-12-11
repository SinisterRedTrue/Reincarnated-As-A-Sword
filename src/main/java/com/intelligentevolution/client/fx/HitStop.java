package com.intelligentevolution.client.fx;

import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Client-only hit-stop. On a confirmed hit the attacker's and target's visual clocks (sword attack animation, trail,
 * the effects they own) pause for a few frames, then catch up; the server, the world and other entities keep running.
 * Vanilla mobs have no clock we can pause without a mixin, so a frozen mob shudders instead ({@link HitFeedback}).
 */
public final class HitStop {
    /** Freeze length per tier, in frames at 60 fps: light 2, heavy 4, major 6 (plan: 2–6 frames). */
    private static final int[] FRAMES = {0, 2, 4, 6};

    private static final Map<Integer, HitStopClock> CLOCKS = new HashMap<>();

    public static void registerGameEvents(IEventBus gameBus) {
        gameBus.addListener(HitStop::onClientTick);
    }

    /** Freeze length for a tier, in ticks. */
    public static float ticksFor(int tier) {
        return FRAMES[Math.max(0, Math.min(tier, FRAMES.length - 1))] * (20f / 60f);
    }

    public static void freeze(int entityId, int tier) {
        float ticks = ticksFor(tier);
        if (ticks > 0f && entityId >= 0) CLOCKS.computeIfAbsent(entityId, k -> new HitStopClock()).freeze(ticks);
    }

    /** Visual time for an entity clock reading {@code logicTick} this tick (unchanged if the entity is not stopped). */
    public static float visual(int entityId, float logicTick, float partial) {
        HitStopClock c = CLOCKS.get(entityId);
        return c == null ? logicTick + partial : c.visual(logicTick, partial);
    }

    /** Visual speed of an entity's clock this tick interval (1 = normal). */
    public static float scale(int entityId) {
        HitStopClock c = CLOCKS.get(entityId);
        return c == null ? 1f : c.scale();
    }

    public static float lag(int entityId) {
        HitStopClock c = CLOCKS.get(entityId);
        return c == null ? 0f : c.lag();
    }

    public static boolean frozen(int entityId) {
        HitStopClock c = CLOCKS.get(entityId);
        return c != null && c.frozen();
    }

    public static int active() {
        return CLOCKS.size();
    }

    public static void clear() {
        CLOCKS.clear();
    }

    /** Before anything else ticks: payloads for this tick are already handled, so new freezes start this interval. */
    private static void onClientTick(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            CLOCKS.clear();
            return;
        }
        if (mc.isPaused()) return;
        CLOCKS.values().removeIf(c -> {
            c.tick();
            return c.idle();
        });
    }

    private HitStop() {}
}
