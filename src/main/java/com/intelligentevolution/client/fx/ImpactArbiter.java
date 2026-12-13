package com.intelligentevolution.client.fx;

import com.intelligentevolution.vfx.ImpactLibrary;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * Decides which impact frame plays: one at a time, at least {@link #MIN_GAP_MS} between starts, and when several are
 * requested before the next frame the highest tier wins. Pure logic for GameTests.
 */
public final class ImpactArbiter {
    public static final long MIN_GAP_MS = 400;

    /** A requested impact frame. The style IDs are defined by the compositor. */
    public record Request(int tier, int variant, int attackerId, int targetId, double x, double y, double z,
                          double dirX, double dirY, double dirZ, ResourceLocation style) {
        public Request(int tier, int variant, int attackerId, int targetId, double x, double y, double z,
                       double dirX, double dirY, double dirZ) {
            this(tier, variant, attackerId, targetId, x, y, z, dirX, dirY, dirZ, ImpactLibrary.preset(variant));
        }
    }

    private @Nullable Request pending;
    private long lastStart = Long.MIN_VALUE / 2;

    /** Offers a request; keeps the higher-tier one if one is already waiting. */
    public void offer(Request request) {
        if (pending == null || request.tier() > pending.tier()) pending = request;
    }

    /** The request to start now, or null. Clears the waiting request either way (stale requests never play late). */
    public @Nullable Request poll(long nowMs, boolean frameActive) {
        Request r = pending;
        pending = null;
        if (r == null || frameActive || nowMs - lastStart < MIN_GAP_MS) return null;
        lastStart = nowMs;
        return r;
    }

    public void reset() {
        pending = null;
        lastStart = Long.MIN_VALUE / 2;
    }
}
