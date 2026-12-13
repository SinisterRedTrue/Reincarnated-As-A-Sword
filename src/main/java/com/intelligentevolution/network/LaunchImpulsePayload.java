package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/** Initial velocity for a consensual hand launch. Subsequent steering uses the player's flight input. */
public record LaunchImpulsePayload(Vec3 velocity) implements CustomPacketPayload {
    public static final Type<LaunchImpulsePayload> TYPE = new Type<>(IntelligentEvolution.id("launch_impulse"));
    public static final StreamCodec<FriendlyByteBuf, LaunchImpulsePayload> STREAM_CODEC = StreamCodec.ofMember(
            (p, b) -> b.writeVec3(p.velocity), b -> new LaunchImpulsePayload(b.readVec3()));

    @Override
    public Type<LaunchImpulsePayload> type() {
        return TYPE;
    }
}
