package com.intelligentevolution.vfx;

import com.intelligentevolution.network.IENet;
import com.intelligentevolution.network.VfxEventPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Server side: gameplay asks for an effect by id and parameters; clients that can see the spot draw it (within
 * {@link #RANGE} and the server view distance, and inside the chunks that client has loaded).
 */
public final class VfxEvents {
    public static final double RANGE = 96.0;

    public static void broadcast(ServerLevel level, ResourceLocation id, Vec3 pos, Vec3 dir, float scale, int color,
                                 @Nullable Entity owner) {
        broadcast(level, id, pos, dir, scale, color, owner, 0f, 0f, 0f);
    }

    /** With effect-specific numbers {@code a, b, c} (see {@link VfxEventPayload}). */
    public static void broadcast(ServerLevel level, ResourceLocation id, Vec3 pos, Vec3 dir, float scale, int color,
                                 @Nullable Entity owner, float a, float b, float c) {
        VfxEventPayload payload = new VfxEventPayload(id, pos, dir, scale, color, owner == null ? -1 : owner.getId(),
                level.random.nextInt(), a, b, c);
        // The owner always gets their own effects (they follow the owner); everyone else only if they can see the spot.
        IENet.sendNear(level, pos, Math.min(RANGE, IENet.viewRange(level)), payload, owner instanceof ServerPlayer sp ? sp : null);
    }

    private VfxEvents() {}
}
