package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.combat.AttackKind;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → server: attack intent with the direction to attack in (look, or toward the locked-on target). */
public record AttackInputPayload(AttackKind kind, float yaw, float pitch) implements CustomPacketPayload {
    public static final Type<AttackInputPayload> TYPE = new Type<>(IntelligentEvolution.id("attack_input"));
    public static final StreamCodec<ByteBuf, AttackInputPayload> STREAM_CODEC = StreamCodec.composite(
            AttackKind.STREAM_CODEC, AttackInputPayload::kind,
            ByteBufCodecs.FLOAT, AttackInputPayload::yaw,
            ByteBufCodecs.FLOAT, AttackInputPayload::pitch,
            AttackInputPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
