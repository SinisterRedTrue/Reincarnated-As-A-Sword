package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/** Server → nearby clients: sword {@code entityId} started {@code attack} facing yaw/pitch; empty = attack stopped. */
public record AttackStatePayload(int entityId, Optional<ResourceLocation> attack, float yaw, float pitch) implements CustomPacketPayload {
    public static final Type<AttackStatePayload> TYPE = new Type<>(IntelligentEvolution.id("attack_state"));
    public static final StreamCodec<ByteBuf, AttackStatePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AttackStatePayload::entityId,
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), AttackStatePayload::attack,
            ByteBufCodecs.FLOAT, AttackStatePayload::yaw,
            ByteBufCodecs.FLOAT, AttackStatePayload::pitch,
            AttackStatePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
